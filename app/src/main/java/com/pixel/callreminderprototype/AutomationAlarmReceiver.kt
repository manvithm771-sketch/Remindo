package com.pixel.callreminderprototype

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import java.util.Calendar

/**
 * Runs one daily automation at its configured local time.
 * The next day's occurrence is scheduled before the action is executed.
 */
class AutomationAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_ID = "automation_id"
        private const val TAG = "DailyAutomation"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AutomationStore.scheduleAll(context)
            return
        }

        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val item = AutomationStore.all(context).firstOrNull { it.id == id } ?: return
        if (!item.enabled) return

        // Schedule next occurrence first so one failed action does not
        // silently stop the user's recurring automation.
        AutomationStore.schedule(context, item)

        if (item.days.isNotEmpty() && item.days.size < 7) {
            val todayIdx = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1
            if (!item.days.contains(todayIdx)) return
        }

        when (item.type) {
            AutomationStore.TYPE_REMINDER -> deliverReminder(context, item)
            AutomationStore.TYPE_WEATHER -> {
                val pendingResult = goAsync()
                WeatherAlarmReceiver.fetchAndCall(
                    context,
                    item.city,
                    item.language,
                    pendingResult
                )
            }
            else -> Log.w(TAG, "Unknown automation type: ${item.type}")
        }
    }

    private fun deliverReminder(context: Context, item: AutomationItem) {
        val spoken = listOf(item.title, item.mealTiming, item.subtitle)
            .filter { it.isNotBlank() }
            .joinToString(". ")
            .ifBlank { item.title }
        val historyId = CallHistoryStore.recordCall(
            context = context,
            title = item.title,
            message = spoken,
            source = "automation",
            status = "ringing"
        )
        try {
            val handle = PhoneAccountHandle(
                ComponentName(context, ReminderConnectionService::class.java),
                "call_reminder_managed_account"
            )
            val extras = android.os.Bundle().apply {
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, item.title)
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, "en")
                putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, spoken)
                putString(ReminderConnectionService.EXTRA_HISTORY_ID, historyId)
            }
            context.getSystemService(TelecomManager::class.java)
                .addNewIncomingCall(handle, extras)
            Log.i(TAG, "Daily reminder call requested: ${item.title}")
        } catch (error: Exception) {
            CallHistoryStore.updateStatus(context, historyId, "declined")
            Log.e(TAG, "Could not request daily reminder call", error)
        }
    }
}
