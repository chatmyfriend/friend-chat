package com.friendchat.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MessageCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        Thread {
            try {
                val prefs = context.getSharedPreferences("chat_notify_prefs", Context.MODE_PRIVATE)
                val lastSeenTime = prefs.getLong("last_msg_time", 0L)
                val myPhone = prefs.getString("my_phone", "") ?: ""

                val dbUrl = "https://my-chat-c6ec1-default-rtdb.asia-southeast1.firebasedatabase.app/chats.json?orderBy=\"time\"&limitToLast=10"
                val conn = (URL(dbUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                }

                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    if (body.isNotBlank() && body != "null") {
                        val root = JSONObject(body)
                        var newestTime = lastSeenTime
                        var notifyTitle = ""
                        var notifyText = ""

                        val keys = root.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val item = root.optJSONObject(key) ?: continue
                            val msgTime = item.optLong("time", 0L)
                            val senderPhone = item.optString("phone", "")
                            val sender = item.optString("sender", "Friend")
                            val type = item.optString("type", "text")
                            val text = if (type == "audio") "🎤 ভয়েস মেসেজ" else item.optString("text", "")

                            if (msgTime > lastSeenTime && senderPhone != myPhone) {
                                if (msgTime >= newestTime) {
                                    newestTime = msgTime
                                    notifyTitle = sender
                                    notifyText = text
                                }
                            } else if (msgTime > newestTime) {
                                newestTime = msgTime
                            }
                        }

                        if (newestTime > lastSeenTime) {
                            prefs.edit().putLong("last_msg_time", newestTime).apply()
                            if (notifyText.isNotEmpty()) {
                                showChatNotification(context, notifyTitle, notifyText)
                            }
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    private fun showChatNotification(context: Context, title: String, message: String) {
        val channelId = "friend_chat_alerts"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "নতুন চ্যাট মেসেজ",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "অ্যাপ বন্ধ থাকলেও নতুন মেসেজের নোটিফিকেশন ও সাউন্ড"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(soundUri)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }
}
