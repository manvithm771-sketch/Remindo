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
        try {
            val handle = PhoneAccountHandle(
                ComponentName(context, ReminderConnectionService::class.java),
                "call_reminder_managed_account"
            )
            val extras = android.os.Bundle().apply {
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, title)
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, language)
                putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, spokenMessage)
                putLong(ReminderConnectionService.EXTRA_OCCURRENCE_TIME, intent.getLongExtra("occurrenceTimeMillis", System.currentTimeMillis()))
                // Keep every reminder in the calendar; the Telecom connection records completion.
                putString(ReminderConnectionService.EXTRA_REMINDER_ID, id)
            }
            ReminderNotification.show(
                context,
                title,
                reminderText,
                "reminder:$id"
            )
            // Warm Android TTS before Telecom presents the incoming reminder call.
            // The connection service reuses this same engine after the user answers.
            ReminderTtsPreloader.prepare(context)
            context.getSystemService(TelecomManager::class.java)
                .addNewIncomingCall(handle, extras)

            // Hide a one-time reminder from the Normal Reminder page as soon
            // as Android accepts the incoming call. Keep its stored record
            // for the Remindo Calendar and completion tracking.
            if (repeat != "Daily" && repeat != "Weekly") {
                ReminderStore.hideFromHome(context, id)
            }

            // Recurring reminders keep their existing schedule. One-time
            // reminders are deliberately retained until the user answers
            // or declines the reminder call.
            if (repeat == "Daily" || repeat == "Weekly") {
                ReminderStore.all(context).firstOrNull { it.id == id }?.let {
                    ReminderStore.schedule(context, it)
                }
            }
        } catch (error: Exception) {
            Log.e("ReminderAlarm", "Could not request reminder call", error)
            // Keep the reminder if Android could not present the call.
        }
    }
}
