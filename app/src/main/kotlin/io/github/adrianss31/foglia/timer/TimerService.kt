package io.github.adrianss31.foglia.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.adrianss31.foglia.MainActivity
import io.github.adrianss31.foglia.R
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.FogliaRepository
import io.github.adrianss31.foglia.data.formatClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null
    private var repeatAlertJob: Job? = null
    private val unacknowledgedExpiredIds = mutableSetOf<String>()
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        TimerManager.ensureInitialized(this)
        ensureChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TimerManager.ensureInitialized(this)
        val timerId = intent?.getStringExtra(EXTRA_TIMER_ID)
        when (intent?.action) {
            ACTION_TOGGLE -> if (timerId != null) TimerManager.toggleTimer(this, timerId)
            ACTION_ADD_MINUTE -> {
                if (timerId != null) {
                    TimerManager.addMinute(this, timerId)
                    acknowledgeAlert(timerId)
                }
            }
            ACTION_REMOVE -> {
                if (timerId != null) {
                    TimerManager.removeTimer(this, timerId)
                    acknowledgeAlert(timerId)
                }
            }
            ACTION_DISMISS_ALERT -> {
                if (timerId != null) {
                    TimerManager.dismissPrompt(this, timerId, notifyService = false)
                    acknowledgeAlert(timerId)
                } else {
                    acknowledgeAllAlerts()
                }
            }
        }

        val activeList = TimerManager.timers.value
        val hasRunning = activeList.any { it.running && !it.finished }
        val hasUnfinished = activeList.any { !it.finished }

        if (hasRunning) {
            promoteOrUpdateOngoing(activeList)
            ensureTickerRunning()
            return START_STICKY
        } else if (hasUnfinished) {
            // Keep foreground notification visible in paused state with "Riprendi" action, without ticking
            tickerJob?.cancel()
            tickerJob = null
            promoteOrUpdateOngoing(activeList)
            return START_NOT_STICKY
        } else if (unacknowledgedExpiredIds.isNotEmpty() && repeatAlertJob?.isActive == true) {
            tickerJob?.cancel()
            tickerJob = null
            if (isForeground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isForeground = false
            }
            return START_NOT_STICKY
        } else {
            tickerJob?.cancel()
            tickerJob = null
            repeatAlertJob?.cancel()
            repeatAlertJob = null
            if (isForeground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isForeground = false
            }
            stopSelf()
            return START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        repeatAlertJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun acknowledgeAlert(timerId: String) {
        synchronized(unacknowledgedExpiredIds) {
            unacknowledgedExpiredIds.remove(timerId)
            if (unacknowledgedExpiredIds.isEmpty()) {
                repeatAlertJob?.cancel()
                repeatAlertJob = null
            }
        }
        cancelAlertNotification(timerId)
    }

    private fun acknowledgeAllAlerts() {
        val ids = synchronized(unacknowledgedExpiredIds) {
            val copy = unacknowledgedExpiredIds.toList()
            unacknowledgedExpiredIds.clear()
            repeatAlertJob?.cancel()
            repeatAlertJob = null
            copy
        }
        ids.forEach { cancelAlertNotification(it) }
    }

    private fun ensureRepeatAlertRunning() {
        val repeatEnabled = runCatching { FogliaRepository(applicationContext).loadPrefsSync().repeatExpiredTimerAlert }
            .getOrDefault(true)
        if (!repeatEnabled) return
        if (repeatAlertJob?.isActive == true) return

        repeatAlertJob = serviceScope.launch {
            repeat(MAX_REPEAT_ALERTS) {
                delay(REPEAT_ALERT_INTERVAL_MS)
                val stillPending = synchronized(unacknowledgedExpiredIds) {
                    val activeIds = TimerManager.timers.value
                        .filter { it.finished && !it.promptDismissed }
                        .mapTo(HashSet()) { it.id }
                    unacknowledgedExpiredIds.retainAll(activeIds)
                    unacknowledgedExpiredIds.isNotEmpty()
                }
                val stillEnabled = runCatching {
                    FogliaRepository(applicationContext).loadPrefsSync().repeatExpiredTimerAlert
                }.getOrDefault(true)

                if (!stillPending || !stillEnabled) {
                    synchronized(unacknowledgedExpiredIds) { unacknowledgedExpiredIds.clear() }
                    return@launch
                }
                playExpirationAlert()
            }
            synchronized(unacknowledgedExpiredIds) { unacknowledgedExpiredIds.clear() }
            if (TimerManager.timers.value.none { it.running && !it.finished }) {
                stopSelf()
            }
        }
    }

    private fun ensureTickerRunning() {
        if (tickerJob?.isActive == true) return
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val finished = TimerManager.tick(this@TimerService)
                if (finished.isNotEmpty()) {
                    playExpirationAlert()
                    finished.forEach { postExpiredNotification(it) }
                    synchronized(unacknowledgedExpiredIds) {
                        finished.forEach { unacknowledgedExpiredIds += it.id }
                    }
                    ensureRepeatAlertRunning()
                }
                val current = TimerManager.timers.value
                if (current.any { it.running && !it.finished }) {
                    promoteOrUpdateOngoing(current)
                } else {
                    if (isForeground) {
                        ServiceCompat.stopForeground(this@TimerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        isForeground = false
                    }
                    if (repeatAlertJob?.isActive != true) {
                        stopSelf()
                    }
                    break
                }
            }
        }
    }

    private fun promoteOrUpdateOngoing(timers: List<ActiveTimer>) {
        val notification = buildOngoingNotification(timers)
        if (!isForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    ONGOING_NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(ONGOING_NOTIF_ID, notification)
            }
            isForeground = true
        } else {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(ONGOING_NOTIF_ID, notification)
        }
    }

    private fun buildOngoingNotification(timers: List<ActiveTimer>): Notification {
        val unfinished = timers.filter { !it.finished }
        val primary = selectPrimaryOngoingTimer(timers) ?: timers.first()
        val extraCount = (unfinished.size - 1).coerceAtLeast(0)

        val title = if (extraCount > 0) {
            "${formatClock(primary.remainingSec)} · ${primary.label} (+$extraCount)"
        } else {
            "${formatClock(primary.remainingSec)} · ${primary.label}"
        }
        val text = if (primary.running) "Timer attivo in cucina" else "Timer in pausa"

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_TIMER
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                primary.recipeId?.let { putExtra(MainActivity.EXTRA_RECIPE_ID, it) }
                primary.stepIndex?.let { putExtra(MainActivity.EXTRA_STEP_INDEX, it) }
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = PendingIntent.getService(
            this,
            primary.id.hashCode(),
            Intent(this, TimerService::class.java).apply {
                action = ACTION_TOGGLE
                putExtra(EXTRA_TIMER_ID, primary.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val removeIntent = PendingIntent.getService(
            this,
            primary.id.hashCode() + 1,
            Intent(this, TimerService::class.java).apply {
                action = ACTION_REMOVE
                putExtra(EXTRA_TIMER_ID, primary.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openIntent)
            .addAction(0, if (primary.running) "Pausa" else "Riprendi", toggleIntent)
            .addAction(0, "Chiudi", removeIntent)
            .build()
    }

    private fun postExpiredNotification(timer: ActiveTimer) {
        postExpiredNotification(this, timer, expiredWhileOffline = false)
    }

    private fun cancelAlertNotification(timerId: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(alertNotifId(timerId))
    }

    private fun playExpirationAlert() {
        serviceScope.launch {
            runCatching {
                val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
                try {
                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 650)
                    delay(750L)
                } finally {
                    tone.release()
                }
            }
            runCatching {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(longArrayOf(0, 250, 150, 250), -1)
                }
            }
        }
    }

    companion object {
        const val CHANNEL_ONGOING = "foglia_timers_ongoing"
        const val CHANNEL_ALERT = "foglia_timers_alert"
        const val ONGOING_NOTIF_ID = 1001

        const val ACTION_SYNC = "io.github.adrianss31.foglia.timer.SYNC"
        const val ACTION_TOGGLE = "io.github.adrianss31.foglia.timer.TOGGLE"
        const val ACTION_ADD_MINUTE = "io.github.adrianss31.foglia.timer.ADD_MINUTE"
        const val ACTION_REMOVE = "io.github.adrianss31.foglia.timer.REMOVE"
        const val ACTION_DISMISS_ALERT = "io.github.adrianss31.foglia.timer.DISMISS_ALERT"
        const val EXTRA_TIMER_ID = "timer_id"
        private const val REPEAT_ALERT_INTERVAL_MS = 25_000L
        private const val MAX_REPEAT_ALERTS = 12

        fun alertNotifId(timerId: String): Int = 2000 + (timerId.hashCode() and 0x7FFF)

        internal fun selectPrimaryOngoingTimer(timers: List<ActiveTimer>): ActiveTimer? {
            val activeRunning = timers.filter { it.running && !it.finished }
            val unfinished = timers.filter { !it.finished }
            return activeRunning.minByOrNull { it.remainingSec }
                ?: unfinished.minByOrNull { it.remainingSec }
                ?: timers.firstOrNull()
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val ongoing = NotificationChannel(
                CHANNEL_ONGOING,
                "Timer in corso",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mostra il conto alla rovescia dei timer di cucina attivi"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ongoing)

            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val alert = NotificationChannel(
                CHANNEL_ALERT,
                "Scadenza timer",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Avviso sonoro quando un timer di cucina scade"
                enableVibration(true)
                setSound(
                    alarmUri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
            nm.createNotificationChannel(alert)
        }

        fun postExpiredNotification(context: Context, timer: ActiveTimer, expiredWhileOffline: Boolean = false) {
            ensureChannels(context)
            val openIntent = PendingIntent.getActivity(
                context,
                timer.id.hashCode() + 2,
                Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_OPEN_TIMER
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    timer.recipeId?.let { putExtra(MainActivity.EXTRA_RECIPE_ID, it) }
                    timer.stepIndex?.let { putExtra(MainActivity.EXTRA_STEP_INDEX, it) }
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val removeIntent = PendingIntent.getService(
                context,
                timer.id.hashCode() + 3,
                Intent(context, TimerService::class.java).apply {
                    action = ACTION_REMOVE
                    putExtra(EXTRA_TIMER_ID, timer.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val dismissIntent = PendingIntent.getService(
                context,
                timer.id.hashCode() + 4,
                Intent(context, TimerService::class.java).apply {
                    action = ACTION_DISMISS_ALERT
                    putExtra(EXTRA_TIMER_ID, timer.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val addMinuteIntent = PendingIntent.getService(
                context,
                timer.id.hashCode() + 5,
                Intent(context, TimerService::class.java).apply {
                    action = ACTION_ADD_MINUTE
                    putExtra(EXTRA_TIMER_ID, timer.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (expiredWhileOffline) "Timer scaduto (a dispositivo spento)" else "Timer scaduto!"
            val text = if (expiredWhileOffline) {
                "${timer.label} · scaduto durante lo spegnimento"
            } else {
                timer.label
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ALERT)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setDeleteIntent(dismissIntent)
                .addAction(0, "+1 min", addMinuteIntent)
                .addAction(0, "OK", dismissIntent)
                .addAction(0, "Chiudi timer", removeIntent)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(alertNotifId(timer.id), notification)
        }
    }
}
