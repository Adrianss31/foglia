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

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        repo = FogliaRepository(appCtx)
        val now = System.currentTimeMillis()
        val restored = repo.loadTimersSync().map { t -> reconcileTimer(t, now) }
        _timers.value = restored
        repo.saveTimersSync(restored)
        initialized = true
        if (restored.any { it.running && !it.finished }) {
            syncService(appCtx)
        }
    }

    fun startTimer(
        context: Context,
        seconds: Int,
        label: String,
        recipeId: String? = null,
        stepIndex: Int? = null
    ) {
        ensureInitialized(context)
        val safeSec = seconds.coerceAtLeast(1)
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
            promptDismissed = false
        )
        _timers.update { listOf(timer) + it }
        persist()
        syncService(context.applicationContext)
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

    fun addMinute(context: Context, id: String) {
        ensureInitialized(context)
        val now = System.currentTimeMillis()
        _timers.update { list ->
            list.map { t ->
                if (t.id == id) {
                    val baseRem = if (t.running && !t.finished) computeRemainingSec(t, now) else t.remainingSec
                    val nextRem = baseRem + 60
                    t.copy(
                        remainingSec = nextRem,
                        totalSec = maxOf(t.totalSec, nextRem),
                        running = true,
                        finished = false,
                        endAtEpochMs = now + nextRem * 1000L,
                        promptDismissed = false
                    )
                } else t
            }
        }
        persist()
        syncService(context.applicationContext)
    }

    fun removeTimer(context: Context, id: String) {
        ensureInitialized(context)
        _timers.update { list -> list.filterNot { it.id == id } }
        persist()
        syncService(context.applicationContext)
    }

    fun dismissPrompt(context: Context, id: String) {
        ensureInitialized(context)
        _timers.update { list ->
            list.map { if (it.id == id) it.copy(promptDismissed = true) else it }
        }
        persist()
    }

    fun tick(context: Context): List<ActiveTimer> {
        ensureInitialized(context)
        val now = System.currentTimeMillis()
        val newlyFinished = mutableListOf<ActiveTimer>()
        var changed = false

        _timers.update { list ->
            list.map { t ->
                if (t.running && !t.finished) {
                    val rem = computeRemainingSec(t, now)
                    if (rem <= 0) {
                        changed = true
                        val done = t.copy(remainingSec = 0, running = false, finished = true, endAtEpochMs = null)
                        newlyFinished += done
                        done
                    } else if (rem != t.remainingSec) {
                        changed = true
                        t.copy(remainingSec = rem)
                    } else {
                        t
                    }
                } else {
                    t
                }
            }
        }

        if (changed) {
            persist()
        }
        newlyFinished.forEach { _expiredEvents.tryEmit(it) }
        return newlyFinished
    }

    private fun reconcileTimer(t: ActiveTimer, now: Long): ActiveTimer {
        if (!t.running || t.finished) return t
        val rem = computeRemainingSec(t, now)
        return if (rem <= 0) {
            t.copy(remainingSec = 0, running = false, finished = true, endAtEpochMs = null)
        } else {
            t.copy(remainingSec = rem)
        }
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
        val hasRunning = _timers.value.any { it.running && !it.finished }
        runCatching {
            if (hasRunning) {
                ContextCompat.startForegroundService(appCtx, intent)
            } else {
                appCtx.startService(intent)
            }
        }
    }
}
