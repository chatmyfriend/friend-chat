package com.friendchat.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == "com.friendchat.app.RESTART_SERVICE") {
            try {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, ChatMonitorService::class.java)
                )
            } catch (_: Exception) {
            }
            MainActivity.scheduleMessageCheckAlarm(context.applicationContext)
        }
    }
}
