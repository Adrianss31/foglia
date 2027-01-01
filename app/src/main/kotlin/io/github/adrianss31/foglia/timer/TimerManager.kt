package io.github.adrianss31.foglia.timer

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.FogliaRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.ceil

object TimerManager {

    private var initialized = false
    private lateinit var repo: FogliaRepository

    private val _timers = MutableStateFlow<List<ActiveTimer>>(emptyList())
    val timers: StateFlow<List<ActiveTimer>> = _timers.asStateFlow()

    private val _expiredEvents = MutableSharedFlow<ActiveTimer>(extraBufferCapacity = 8)
    val expiredEvents: SharedFlow<ActiveTimer> = _expiredEvents.asSharedFlow()

    @Volatile
    var lastInitResetDueToCorruption: Boolean = false
        private set

    @Volatile
    var lastInitRecoveredFromBackup: Boolean = false
        private set

    @Synchronized
    fun ensureInitialized(context: Context): List<ActiveTimer> {
        if (initialized) return emptyList()
        val appCtx = context.applicationContext
        repo = FogliaRepository(appCtx)
        val now = System.currentTimeMillis()
        val loadResult = repo.loadTimersWithStatusSync()
        lastInitResetDueToCorruption = loadResult.resetDueToCorruption
        lastInitRecoveredFromBackup = loadResult.recoveredFromBackup
        val (restored, expiredOffline) = reconcileTimersOnBoot(loadResult.value, now)
        _timers.value = restored
        if (!loadResult.resetDueToCorruption) {
            repo.saveTimersSync(restored)
        }
        initialized = true
        if (expiredOffline.isNotEmpty()) {
            expiredOffline.forEach { t ->
                _expiredEvents.tryEmit(t)
                TimerService.postExpiredNotification(appCtx, t, expiredWhileOffline = true)
            }
        }
        if (restored.any { it.running && !it.finished }) {
            syncService(appCtx)
        }
        return expiredOffline
    }

    fun restoreAfterBoot(context: Context) {
        ensureInitialized(context)
    }

    internal fun findDuplicateActiveStepTimer(
        timers: List<ActiveTimer>,
        recipeId: String?,
        stepIndex: Int?,
        totalSec: Int,
        stepTimerIndex: Int? = null
    ): ActiveTimer? {
        if (recipeId == null || stepIndex == null) return null
        return timers.firstOrNull { t ->
            if (t.finished || t.recipeId != recipeId || t.stepIndex != stepIndex) return@firstOrNull false
            if (stepTimerIndex != null) {
                t.stepTimerIndex == stepTimerIndex || (t.stepTimerIndex == null && t.totalSec == totalSec)
            } else {
                t.totalSec == totalSec
            }
        }
    }

    fun startTimer(
        context: Context,
        seconds: Int,
        label: String,
        recipeId: String? = null,
        stepIndex: Int? = null,
        stepTimerIndex: Int? = null
    ): Boolean {
        ensureInitialized(context)
        val safeSec = seconds.coerceAtLeast(1)
        if (findDuplicateActiveStepTimer(_timers.value, recipeId, stepIndex, safeSec, stepTimerIndex) != null) {
            return false
        }
        val now = System.currentTimeMillis()
        val id = "t_${now}_${(100..999).random()}"
        val timer = ActiveTimer(
            id = id,
            label = label,
            totalSec = safeSec,
            remainingSec = safeSec,
            running = true,
            finished = false,
            endAtEpochMs = now + safeSec * 1000L,
            recipeId = recipeId,
            stepIndex = stepIndex,
            stepTimerIndex = stepTimerIndex,
            promptDismissed = false,
            originalSec = safeSec
        )
        _timers.update { listOf(timer) + it }
        persist()
        syncService(context.applicationContext)
        return true
    }

    fun toggleTimer(context: Context, id: String) {
        ensureInitialized(context)
        val now = System.currentTimeMillis()
        _timers.update { list ->
            list.map { t ->
                if (t.id == id && !t.finished) {
                    if (t.running) {
                        val rem = computeRemainingSec(t, now)
                        t.copy(running = false, remainingSec = rem, endAtEpochMs = null)
                    } else {
                        val rem = t.remainingSec.coerceAtLeast(1)
                        t.copy(running = true, remainingSec = rem, endAtEpochMs = now + rem * 1000L)
                    }
                } else t
            }
        }
        persist()
        syncService(context.applicationContext)
    }

    internal fun applyAddMinute(t: ActiveTimer, now: Long): ActiveTimer {
        return when {
            t.finished -> {
                // Explicit 1-minute snooze on an expired timer
                val nextRem = 60
                t.copy(
                    remainingSec = nextRem,
                    totalSec = maxOf(t.totalSec, nextRem),
                    running = true,
                    finished = false,
                    endAtEpochMs = now + nextRem * 1000L,
                    promptDismissed = false
                )
            }
            t.running -> {
                val nextRem = computeRemainingSec(t, now) + 60
                t.copy(
                    remainingSec = nextRem,
                    totalSec = maxOf(t.totalSec, nextRem),
                    endAtEpochMs = now + nextRem * 1000L
                )
            }
            else -> {
                // Preserve paused state: add 60 seconds without auto-resuming
                val nextRem = t.remainingSec + 60
                t.copy(
                    remainingSec = nextRem,
                    totalSec = maxOf(t.totalSec, nextRem),
                    running = false,
                    endAtEpochMs = null
                )
            }
        }
    }

    private fun sendDismissAlertToService(context: Context, id: String) {
        val intent = Intent(context.applicationContext, TimerService::class.java).apply {
            action = TimerService.ACTION_DISMISS_ALERT
            putExtra(TimerService.EXTRA_TIMER_ID, id)
        }
        runCatching { context.applicationContext.startService(intent) }
    }

    internal fun applyRestartTimer(t: ActiveTimer, now: Long): ActiveTimer {
        val baseDuration = (t.originalSec ?: t.totalSec).coerceAtLeast(1)
        return t.copy(
            totalSec = baseDuration,
            remainingSec = baseDuration,
            running = true,
            finished = false,
            endAtEpochMs = now + baseDuration * 1000L,
            promptDismissed = false,
            originalSec = baseDuration
        )
    }

    fun restartTimer(context: Context, id: String) {
        ensureInitialized(context)
        val wasFinished = _timers.value.any { it.id == id && it.finished }
        val now = System.currentTimeMillis()
        _timers.update { list ->
            list.map { t -> if (t.id == id) applyRestartTimer(t, now) else t }
        }
        persist()
        syncService(context.applicationContext)
        if (wasFinished) {
            sendDismissAlertToService(context, id)
        }
    }

    fun addMinute(context: Context, id: String) {
        ensureInitialized(context)
        val wasFinished = _timers.value.any { it.id == id && it.finished }
        val now = System.currentTimeMillis()
        _timers.update { list ->
            list.map { t -> if (t.id == id) applyAddMinute(t, now) else t }
        }
        persist()
        syncService(context.applicationContext)
        if (wasFinished) {
            sendDismissAlertToService(context, id)
        }
    }

    fun removeTimer(context: Context, id: String) {
        ensureInitialized(context)
        val wasFinished = _timers.value.any { it.id == id && it.finished }
        _timers.update { list -> list.filterNot { it.id == id } }
        persist()
        syncService(context.applicationContext)
        if (wasFinished) {
            sendDismissAlertToService(context, id)
        }
    }

    fun dismissPrompt(context: Context, id: String, notifyService: Boolean = true) {
        ensureInitialized(context)
        _timers.update { list ->
            list.map { if (it.id == id) it.copy(promptDismissed = true) else it }
        }
        persist()
        if (notifyService) {
            sendDismissAlertToService(context, id)
        }
    }

    fun dismissAllAlerts(context: Context) {
        val intent = Intent(context.applicationContext, TimerService::class.java).apply {
            action = TimerService.ACTION_DISMISS_ALERT
        }
        runCatching { context.applicationContext.startService(intent) }
    }

    internal data class TickOutcome(
        val updatedTimers: List<ActiveTimer>,
        val newlyFinished: List<ActiveTimer>,
        val shouldPersist: Boolean
    )

    internal fun computeTick(timers: List<ActiveTimer>, now: Long): TickOutcome {
        val newlyFinished = mutableListOf<ActiveTimer>()
        val updated = timers.map { t ->
            if (t.running && !t.finished) {
                val rem = computeRemainingSec(t, now)
                if (rem <= 0) {
                    val done = t.copy(remainingSec = 0, running = false, finished = true, endAtEpochMs = null)
                    newlyFinished += done
                    done
                } else if (rem != t.remainingSec) {
                    t.copy(remainingSec = rem)
                } else {
                    t
                }
            } else {
                t
            }
        }
        // Only persist on state transition (expiration), never on routine 1-second countdown ticks
        return TickOutcome(
            updatedTimers = updated,
            newlyFinished = newlyFinished,
            shouldPersist = newlyFinished.isNotEmpty()
        )
    }

    fun tick(context: Context): List<ActiveTimer> {
        ensureInitialized(context)
        val outcome = computeTick(_timers.value, System.currentTimeMillis())
        _timers.value = outcome.updatedTimers

        if (outcome.shouldPersist) {
            persist()
        }
        outcome.newlyFinished.forEach { _expiredEvents.tryEmit(it) }
        return outcome.newlyFinished
    }

    internal fun reconcileTimersOnBoot(
        timers: List<ActiveTimer>,
        now: Long
    ): Pair<List<ActiveTimer>, List<ActiveTimer>> {
        val expiredOffline = mutableListOf<ActiveTimer>()
        val updated = timers.map { t ->
            if (!t.running || t.finished) {
                t
            } else {
                val rem = computeRemainingSec(t, now)
                if (rem <= 0) {
                    val done = t.copy(remainingSec = 0, running = false, finished = true, endAtEpochMs = null)
                    expiredOffline += done
                    done
                } else {
                    t.copy(remainingSec = rem)
                }
            }
        }
        return updated to expiredOffline
    }

    private fun computeRemainingSec(t: ActiveTimer, now: Long): Int {
        val end = t.endAtEpochMs ?: return t.remainingSec
        val diffMs = end - now
        if (diffMs <= 0L) return 0
        return ceil(diffMs / 1000.0).toInt()
    }

    private fun persist() {
        if (::repo.isInitialized) {
            repo.saveTimersSync(_timers.value)
        }
    }

    private fun syncService(appCtx: Context) {
        val intent = Intent(appCtx, TimerService::class.java).apply {
            action = TimerService.ACTION_SYNC
        }
        val hasUnfinished = _timers.value.any { !it.finished }
        runCatching {
            if (hasUnfinished) {
                ContextCompat.startForegroundService(appCtx, intent)
            } else {
                appCtx.startService(intent)
            }
        }
    }
}
