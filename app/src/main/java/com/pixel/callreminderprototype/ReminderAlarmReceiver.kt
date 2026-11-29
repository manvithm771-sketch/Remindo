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
        val description = intent.getStringExtra("description").orEmpty()
        val historyId = CallHistoryStore.recordCall(
            context = context,
            title = title,
            message = description,
            source = "reminder",
            status = "ringing"
        )
        var callRequested = false
        try {
            val handle = PhoneAccountHandle(
                ComponentName(context, ReminderConnectionService::class.java),
                "call_reminder_managed_account"
            )
            val extras = android.os.Bundle().apply {
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, title)
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, language)
                putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, description)
                putString(ReminderConnectionService.EXTRA_HISTORY_ID, historyId)
            }
            context.getSystemService(TelecomManager::class.java)
                .addNewIncomingCall(handle, extras)
            callRequested = true
        } catch (error: Exception) {
            CallHistoryStore.updateStatus(context, historyId, "declined")
            Log.e("ReminderAlarm", "Could not request reminder call", error)
        }

        if (repeat == "Daily" || repeat == "Weekly") {
            val item = ReminderStore.all(context).firstOrNull { it.id == id }
            if (item != null) ReminderStore.schedule(context, item)
        } else if (callRequested) {
            // A one-time reminder is removed only after Android accepts
            // the request to show its reminder-call interface.
            ReminderStore.delete(context, id)
        }
    }
}
