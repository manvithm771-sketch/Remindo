package com.pixel.callreminderprototype

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderStore.scheduleAll(context)
            return
        }
        val id = intent.getStringExtra("id") ?: return
        val title = intent.getStringExtra("title") ?: "Reminder"
        val language = "en"
        val repeat = intent.getStringExtra("repeat") ?: "None"
        val description = intent.getStringExtra("description").orEmpty().trim()
        val reminderText = description.ifBlank { title }
        val spokenMessage = "$reminderText. Don't push it to tomorrow; you can do it today."
        val historyId = CallHistoryStore.recordCall(
            context = context,
            title = title,
            message = spokenMessage,
            source = "reminder",
            status = "ringing"
        )
        try {
            val handle = PhoneAccountHandle(
                ComponentName(context, ReminderConnectionService::class.java),
                "call_reminder_managed_account"
            )
            val extras = android.os.Bundle().apply {
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, title)
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, language)
                putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, spokenMessage)
                putString(ReminderConnectionService.EXTRA_HISTORY_ID, historyId)
                // Only one-time reminders are deleted when their call is
                // answered or declined. Daily/weekly reminders remain active.
                if (repeat == "None") {
                    putString(ReminderConnectionService.EXTRA_REMINDER_ID, id)
                }
            }
            ReminderNotification.show(
                context,
                title,
                reminderText,
                "reminder:$id"
            )
            context.getSystemService(TelecomManager::class.java)
                .addNewIncomingCall(handle, extras)

            // Recurring reminders keep their existing schedule. One-time
            // reminders are deliberately retained until the user answers
            // or declines the reminder call.
            if (repeat == "Daily" || repeat == "Weekly") {
                ReminderStore.all(context).firstOrNull { it.id == id }?.let {
                    ReminderStore.schedule(context, it)
                }
            }
        } catch (error: Exception) {
            CallHistoryStore.updateStatus(context, historyId, "declined")
            Log.e("ReminderAlarm", "Could not request reminder call", error)
            // Keep the reminder if Android could not present the call.
        }
    }
}
