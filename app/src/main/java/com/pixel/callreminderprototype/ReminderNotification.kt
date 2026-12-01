package com.pixel.callreminderprototype

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

/**
 * Posts a high-priority reminder notification immediately before the
 * corresponding local Telecom reminder call is requested.
 */
object ReminderNotification {
    private const val TAG = "ReminderNotification"
    private const val CHANNEL_ID = "remindo_reminder_alerts"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reminder alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications shown when a Remindo reminder is due"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, title: String, message: String, key: String) {
        createChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Notification permission is not granted; cannot show reminder notification")
            return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            key.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(title.ifBlank { "Remindo reminder" })
            .setContentText(message.ifBlank { "Your reminder is due now." })
            .setStyle(Notification.BigTextStyle().bigText(message.ifBlank { "Your reminder is due now." }))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setWhen(System.currentTimeMillis())
            .build()

        val notificationId = key.hashCode().let { if (it == 0) 1 else it }
        context.getSystemService(NotificationManager::class.java)?.notify(notificationId, notification)
        Log.i(TAG, "Reminder notification posted: title=$title key=$key")
    }
}
