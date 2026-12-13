package com.friendchat.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ChatMonitorService : Service() {

    @Volatile
    private var isRunning = false
    private var workerThread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()

        if (!isRunning) {
            isRunning = true
            workerThread = Thread {
                while (isRunning) {
                    try {
                        checkNewMessages()
                    } catch (_: Exception) {
                    }
                    try {
                        Thread.sleep(8_000L)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }.apply { start() }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val restartIntent = Intent(applicationContext, BootReceiver::class.java).apply {
            action = "com.friendchat.app.RESTART_SERVICE"
        }
        val pendingIntent = PendingIntent.getBroadcast(
            applicationContext,
            2027,
            restartIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = SystemClock.elapsedRealtime() + 2000L
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        isRunning = false
        workerThread?.interrupt()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val serviceChannelId = "friend_chat_service"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                serviceChannelId,
                "ব্যাকগ্রাউন্ড মেসেজ সার্ভিস",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "অ্যাপ বন্ধ থাকলেও নতুন মেসেজ পাওয়ার জন্য চালু থাকে"
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, serviceChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Friend Chat চালু আছে")
            .setContentText("নতুন মেসেজের জন্য অপেক্ষা করছে")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(100, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
        } else {
            startForeground(100, notification)
        }
    }

    private fun checkNewMessages() {
        val prefs = getSharedPreferences("chat_notify_prefs", Context.MODE_PRIVATE)
        var lastSeenTime = prefs.getLong("last_msg_time", 0L)
        val myPhone = prefs.getString("my_phone", "") ?: ""

        if (lastSeenTime == 0L) {
            lastSeenTime = System.currentTimeMillis()
            prefs.edit().putLong("last_msg_time", lastSeenTime).apply()
        }

        val baseUrl = "https://my-chat-c6ec1-default-rtdb.asia-southeast1.firebasedatabase.app/chats.json"
        var body = fetchJson("$baseUrl?orderBy=%22time%22&limitToLast=10")
        if (body == null) {
            body = fetchJson("$baseUrl?orderBy=%22\$key%22&limitToLast=15")
        }

        if (body.isNullOrBlank() || body == "null") return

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
                showChatNotification(notifyTitle, notifyText)
            }
        }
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

    private fun showChatNotification(title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
        }

        val channelId = "friend_chat_alerts_v2"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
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
