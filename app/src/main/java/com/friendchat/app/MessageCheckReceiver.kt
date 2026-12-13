package com.friendchat.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MessageCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FriendChat::MsgCheckWakeLock")
        wakeLock.acquire(15_000L)

        Thread {
            try {
                val prefs = context.getSharedPreferences("chat_notify_prefs", Context.MODE_PRIVATE)
                val lastSeenTime = prefs.getLong("last_msg_time", 0L)
                val myPhone = prefs.getString("my_phone", "") ?: ""

                val baseUrl = "https://my-chat-c6ec1-default-rtdb.asia-southeast1.firebasedatabase.app/chats.json"
                var body = fetchJson("$baseUrl?orderBy=%22time%22&limitToLast=10")

                // Firebase Rules-এ .indexOn: ["time"] না থাকলে $key দিয়ে ফলব্যাক করবে
                if (body == null) {
                    body = fetchJson("$baseUrl?orderBy=%22\$key%22&limitToLast=15")
                }

                if (!body.isNullOrBlank() && body != "null") {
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

                        val isFromOther = myPhone.isEmpty() || senderPhone != myPhone
                        if (msgTime > lastSeenTime && isFromOther) {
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
            } catch (_: Exception) {
            } finally {
                // পরবর্তী ৬০ সেকেন্ড পর চেক করার জন্য অ্যালার্ম পুনরায় শিডিউল করা হচ্ছে
                MainActivity.scheduleMessageCheckAlarm(context.applicationContext)
                if (wakeLock.isHeld) {
                    try {
                        wakeLock.release()
                    } catch (_: Exception) {
                    }
                }
                pendingResult.finish()
            }
        }.start()
    }

    private fun fetchJson(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun showChatNotification(context: Context, title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
        }

        val channelId = "friend_chat_alerts_v2"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .build()

            val channel = NotificationChannel(
                channelId,
                "নতুন চ্যাট মেসেজ",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "অ্যাপ বন্ধ থাকলেও নতুন মেসেজের নোটিফিকেশন ও সাউন্ড"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
                setSound(soundUri, audioAttributes)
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
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setSound(soundUri)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify((System.currentTimeMillis() % 100000).toInt(), notification)
    }
}
