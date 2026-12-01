package com.pixel.callreminderprototype

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Stores the four user-configured daily automations.
 *
 * Weather, Tablets, Auto and Hydration all repeat every day at their saved
 * local device time until the user deletes them. The legacy days field is
 * intentionally ignored so older weekday-only records become daily too.
 */
data class AutomationItem(
    val id: String,
    val type: String,
    val title: String,
    val city: String,
    val hour: Int,
    val minute: Int,
    val language: String,
    val enabled: Boolean = true,
    val category: String = "auto",
    val subtitle: String = "",
    val mealTiming: String = "",
    val days: List<Int> = emptyList()
)

object AutomationStore {
    private const val PREFS = "pixel_daily_automations"
    private const val KEY_ITEMS = "items"
    private const val DATA_FILE = "automations"
    private const val RECENT_MINUTE_GRACE_MS = 2 * 60 * 1000L
    private const val IMMEDIATE_ALARM_DELAY_MS = 1500L

    const val TYPE_REMINDER = "REMINDER"
    const val TYPE_WEATHER = "WEATHER"

    fun all(context: Context): MutableList<AutomationItem> {
        if (!DurableJsonStore.exists(context, DATA_FILE)) {
            val legacy = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ITEMS, "[]") ?: "[]"
            if (legacy != "[]") DurableJsonStore.write(context, DATA_FILE, legacy)
        }
        val raw = DurableJsonStore.read(context, DATA_FILE, "[]")
        val result = mutableListOf<AutomationItem>()
        try {
            val array = JSONArray(raw)
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                result.add(
                    AutomationItem(
                        id = item.optString("id"),
                        type = item.optString("type", TYPE_REMINDER),
                        title = item.optString("title"),
                        city = item.optString("city"),
                        hour = item.optInt("hour", 8).coerceIn(0, 23),
                        minute = item.optInt("minute", 0).coerceIn(0, 59),
                        language = item.optString("language", "en"),
                        enabled = item.optBoolean("enabled", true),
                        category = item.optString("category", "auto"),
                        subtitle = item.optString("subtitle", ""),
                        mealTiming = item.optString("mealTiming", ""),
                        // All four automation templates are daily. Ignore
                        // any weekday restrictions saved by older versions.
                        days = emptyList()
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun save(context: Context, item: AutomationItem) {
        require(item.type == TYPE_REMINDER || item.type == TYPE_WEATHER) {
            "Unsupported automation type"
        }
        require(item.hour in 0..23 && item.minute in 0..59) {
            "Invalid daily automation time"
        }
        require(item.type != TYPE_WEATHER || item.city.isNotBlank()) {
            "A city is required for a weather automation"
        }
        require(item.type != TYPE_REMINDER || item.title.isNotBlank()) {
            "A reminder title is required"
        }

        val dailyItem = item.copy(days = emptyList())
        val items = all(context)
        val index = items.indexOfFirst { it.id == dailyItem.id }
        if (index >= 0) items[index] = dailyItem else items.add(dailyItem)
        persist(context, items)
        if (dailyItem.enabled) schedule(context, dailyItem, allowRecentCatchUp = true) else cancel(context, dailyItem.id)
    }

    fun delete(context: Context, id: String) {
        persist(context, all(context).filterNot { it.id == id })
        cancel(context, id)
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val items = all(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return
        val updated = items[index].copy(enabled = enabled, days = emptyList())
        items[index] = updated
        persist(context, items)
        if (enabled) schedule(context, updated, allowRecentCatchUp = true) else cancel(context, id)
    }

    fun scheduleAll(context: Context) {
        all(context).forEach { item ->
            if (item.enabled) schedule(context, item, allowRecentCatchUp = true) else cancel(context, item.id)
        }
    }

    fun schedule(
        context: Context,
        item: AutomationItem,
        allowRecentCatchUp: Boolean = false
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, AutomationAlarmReceiver::class.java).apply {
            action = "com.pixel.callreminderprototype.AUTOMATION_${item.id}"
            putExtra(AutomationAlarmReceiver.EXTRA_ID, item.id)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            item.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nowMillis = System.currentTimeMillis()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, item.hour)
            set(Calendar.MINUTE, item.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) {
                val missedBy = nowMillis - timeInMillis
                if (allowRecentCatchUp && missedBy <= RECENT_MINUTE_GRACE_MS) {
                    // A reminder saved during its selected minute (or just after
                    // it) should run promptly instead of silently moving to tomorrow.
                    timeInMillis = nowMillis + IMMEDIATE_ALARM_DELAY_MS
                } else {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }
        // Schedule one occurrence. The receiver schedules the next day's
        // occurrence before delivering this one, keeping the reminder alive.
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    next.timeInMillis,
                    pending
                )
            } else {
                // Keep a fallback alarm while the user has not granted exact-alarm access.
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    next.timeInMillis,
                    pending
                )
                android.util.Log.w("DailyAutomation", "Exact alarm access unavailable; scheduled an inexact fallback")
            }
            android.util.Log.i("DailyAutomation", "Scheduled ${item.category} id=${item.id} at ${next.time}")
        } catch (error: SecurityException) {
            android.util.Log.e("DailyAutomation", "Alarm scheduling failed for ${item.id}", error)
        }
    }

    fun formatDaysLabel(days: List<Int>): String = "Every day"

    fun cancel(context: Context, id: String) {
        val intent = Intent(context, AutomationAlarmReceiver::class.java)
            .setAction("com.pixel.callreminderprototype.AUTOMATION_$id")
        val pending = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java)?.cancel(pending)
        pending.cancel()
    }

    private fun persist(context: Context, items: List<AutomationItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("type", item.type)
                    put("title", item.title)
                    put("city", item.city)
                    put("hour", item.hour)
                    put("minute", item.minute)
                    put("language", item.language)
                    put("enabled", item.enabled)
                    put("category", item.category)
                    put("subtitle", item.subtitle)
                    if (item.mealTiming.isNotBlank()) {
                        put("mealTiming", item.mealTiming)
                    }
                }
            )
        }
        DurableJsonStore.write(context, DATA_FILE, array.toString())
    }
}
