package io.github.adrianss31.foglia.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import io.github.adrianss31.foglia.MainActivity
import io.github.adrianss31.foglia.R

/**
 * Manages the ongoing Cook Mode notification shown when the user backgrounds Foglia
 * while cooking. Uses its own channel and notification ID so it coexists cleanly with
 * TimerService ongoing (1001) and expired (2000+) notifications.
 */
object CookSessionNotification {
    const val CHANNEL_COOK_SESSION = "foglia_cook_session"
    const val COOK_SESSION_NOTIF_ID = 1002

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_COOK_SESSION,
            "Ricetta in corso",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mostra il passo corrente quando esci dall'app in Cook Mode"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    fun showOrUpdate(
        context: Context,
        recipeId: String,
        recipeTitle: String,
        stepIndex: Int,
        totalSteps: Int,
        stepText: String
    ) {
        runCatching {
            ensureChannel(context)
            val openIntent = PendingIntent.getActivity(
                context,
                COOK_SESSION_NOTIF_ID,
                Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_OPEN_COOK_SESSION
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_RECIPE_ID, recipeId)
                    putExtra(MainActivity.EXTRA_STEP_INDEX, stepIndex)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val stepHeader = "Passo ${stepIndex + 1} di ${totalSteps.coerceAtLeast(1)}"
            val cleanText = stepText.trim().replace(Regex("""\s+"""), " ")

            val notification = NotificationCompat.Builder(context, CHANNEL_COOK_SESSION)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("$recipeTitle · $stepHeader")
                .setContentText(cleanText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(cleanText))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(openIntent)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(COOK_SESSION_NOTIF_ID, notification)
        }
    }

    fun cancel(context: Context) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(COOK_SESSION_NOTIF_ID)
        }
    }
}
