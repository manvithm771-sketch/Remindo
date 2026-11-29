package com.pixel.callreminderprototype

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Stores user-created daily automations.
 *
 * Supported actions:
 * - REMINDER: show the app's native reminder-call UI and speak a reminder.
 * - WEATHER: fetch the selected city's weather and speak it through that call.
 *
 * All schedules use the device's local time zone.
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
                val parsedDays = mutableListOf<Int>()
                val daysArray = item.optJSONArray("days")
                if (daysArray != null) {
                    for (i in 0 until daysArray.length()) {
                        val d = daysArray.optInt(i, -1)
                        if (d in 0..6 && !parsedDays.contains(d)) {
                            parsedDays.add(d)
                        }
                    }
                }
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
                        days = parsedDays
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

        val items = all(context)
        val index = items.indexOfFirst { it.id == item.id }
        if (index >= 0) items[index] = item else items.add(item)
        persist(context, items)
        if (item.enabled) schedule(context, item) else cancel(context, item.id)
    }

    fun delete(context: Context, id: String) {
        persist(context, all(context).filterNot { it.id == id })
        cancel(context, id)
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val items = all(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return
        val updated = items[index].copy(enabled = enabled)
        items[index] = updated
        persist(context, items)
        if (enabled) schedule(context, updated) else cancel(context, id)
    }

    fun scheduleAll(context: Context) {
        all(context).forEach { item ->
            if (item.enabled) schedule(context, item) else cancel(context, item.id)
        }
    }

    fun schedule(context: Context, item: AutomationItem) {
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

        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, item.hour)
            set(Calendar.MINUTE, item.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
            if (item.days.isNotEmpty() && item.days.size < 7) {
                var guard = 0
                while (!item.days.contains(get(Calendar.DAY_OF_WEEK) - 1) && guard < 7) {
                    add(Calendar.DAY_OF_YEAR, 1)
                    guard++
                }
            }
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.timeInMillis,
            pending
        )
    }

    fun formatDaysLabel(days: List<Int>): String {
        val unique = days.filter { it in 0..6 }.distinct()
        if (unique.isEmpty() || unique.size >= 7) return "Every day"
        val dayOrder = listOf(1, 2, 3, 4, 5, 6, 0)
        val ordered = dayOrder.filter { unique.contains(it) }
        if (ordered == listOf(1, 2, 3, 4, 5)) return "Weekdays"
        if (ordered == listOf(6, 0)) return "Weekends"
        val shortNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        return ordered.joinToString(", ") { shortNames[it] }
    }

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
                    if (item.days.isNotEmpty()) {
                        put("days", JSONArray(item.days))
                    }
                }
            )
        }
        DurableJsonStore.write(context, DATA_FILE, array.toString())
    }
}
