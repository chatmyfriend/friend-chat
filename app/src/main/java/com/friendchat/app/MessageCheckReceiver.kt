package com.friendchat.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class MessageCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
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
