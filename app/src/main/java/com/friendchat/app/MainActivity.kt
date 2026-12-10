package com.friendchat.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.addJavascriptInterface(ChatNotifyBridge(this), "AndroidNotify")

        scheduleMessageCheckAlarm(this)
        webView.loadUrl("file:///android_asset/index.html")
    }

    inner class ChatNotifyBridge(private val context: Context) {
        @JavascriptInterface
        fun saveUserPhone(phone: String) {
            val prefs = context.getSharedPreferences("chat_notify_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("my_phone", phone)
                .putLong("last_msg_time", System.currentTimeMillis())
                .apply()
        }
    }

    companion object {
        fun scheduleMessageCheckAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, MessageCheckReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                2026,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val intervalMillis = 60_000L
            val triggerAtMillis = System.currentTimeMillis() + intervalMillis

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setRepeating(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    intervalMillis,
                    pendingIntent
                )
            }
        }
    }
}
