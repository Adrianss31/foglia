package io.github.adrianss31.foglia.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TimerBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            TimerManager.restoreAfterBoot(context.applicationContext)
        }
    }
}
