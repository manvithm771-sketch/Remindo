package com.pixel.callreminderprototype

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class ReminderItem(
    val id: String,
    val title: String,
    val timeMillis: Long,
    val language: String,
    val repeat: String,
    val enabled: Boolean = true,
    val description: String = "",
    val completedOccurrenceAt: Long? = null,
    val hiddenFromHome: Boolean = false
)

object ReminderStore {
    private const val PREFS = "pixel_call_reminders"
    private const val KEY_ITEMS = "items"
    private const val DATA_FILE = "reminders"

    fun all(context: Context): MutableList<ReminderItem> {
        if (!DurableJsonStore.exists(context, DATA_FILE)) {
            val legacy = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ITEMS, "[]") ?: "[]"
            if (legacy != "[]") DurableJsonStore.write(context, DATA_FILE, legacy)
        }
        val raw = DurableJsonStore.read(context, DATA_FILE, "[]")
        val result = mutableListOf<ReminderItem>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                result.add(ReminderItem(
                    o.optString("id"),
                    o.optString("title"),
                    o.optLong("timeMillis"),
                    o.optString("language", "en"),
                    o.optString("repeat", "None"),
                    o.optBoolean("enabled", true),
                    o.optString("description", ""),
                    if (o.has("completedOccurrenceAt") && !o.isNull("completedOccurrenceAt")) o.optLong("completedOccurrenceAt") else null,
                    o.optBoolean("hiddenFromHome", false)
                ))
            }
        } catch (_: Exception) { }
        return result
    }

    fun saveAll(context: Context, items: List<ReminderItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("timeMillis", item.timeMillis)
                put("language", item.language)
                put("repeat", item.repeat)
                put("enabled", item.enabled)
                put("description", item.description)
                if (item.completedOccurrenceAt != null) put("completedOccurrenceAt", item.completedOccurrenceAt)
                put("hiddenFromHome", item.hiddenFromHome)
            })
        }
        DurableJsonStore.write(context, DATA_FILE, array.toString())
    }

    fun save(context: Context, item: ReminderItem) {
        val items = all(context)
        val index = items.indexOfFirst { it.id == item.id }
        if (index >= 0) items[index] = item else items.add(item)
        saveAll(context, items)
        if (item.enabled) schedule(context, item) else cancel(context, item.id)
    }

    fun markOccurrenceCompleted(context: Context, id: String, occurrenceTimeMillis: Long) {
        val items = all(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return
        items[index] = items[index].copy(completedOccurrenceAt = occurrenceTimeMillis)
        saveAll(context, items)
        android.util.Log.i("ReminderStore", "Marked reminder occurrence completed id=$id")
    }

    fun hideFromHome(context: Context, id: String) {
        val items = all(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return
        items[index] = items[index].copy(hiddenFromHome = true)
        saveAll(context, items)
    }

    fun delete(context: Context, id: String) {
        saveAll(context, all(context).filterNot { it.id == id })
        cancel(context, id)
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val items = all(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return
        val updated = items[index].copy(enabled = enabled)
        items[index] = updated
        saveAll(context, items)
        if (enabled) schedule(context, updated) else cancel(context, id)
    }

    fun scheduleAll(context: Context) {
        all(context).filter { it.enabled }.forEach {
            schedule(context, it)
        }
    }

    fun schedule(context: Context, item: ReminderItem) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val calendar = Calendar.getInstance().apply { timeInMillis = item.timeMillis }
        val now = System.currentTimeMillis()
        while (calendar.timeInMillis <= now) {
            when (item.repeat) {
                "Daily" -> calendar.add(Calendar.DAY_OF_YEAR, 1)
                "Weekly" -> calendar.add(Calendar.WEEK_OF_YEAR, 1)
                else -> return
            }
        }
        val occurrenceTimeMillis = calendar.timeInMillis
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = "com.pixel.callreminderprototype.REMINDER_${item.id}"
            putExtra("id", item.id)
            putExtra("title", item.title)
            putExtra("language", item.language)
            putExtra("repeat", item.repeat)
            putExtra("description", item.description)
            putExtra("occurrenceTimeMillis", occurrenceTimeMillis)
        }
        val pending = PendingIntent.getBroadcast(
            context, item.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                alarm.canScheduleExactAlarms()
            ) {
                alarm.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    occurrenceTimeMillis,
                    pending
                )
            } else {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, occurrenceTimeMillis, pending)
                android.util.Log.w("ReminderStore", "Exact alarm access unavailable; scheduled an inexact fallback")
            }
            android.util.Log.i("ReminderStore", "Scheduled reminder id=${item.id} at ${calendar.time}")
        } catch (error: SecurityException) {
            android.util.Log.e("ReminderStore", "Alarm scheduling failed for ${item.id}", error)
        }
    }

    fun cancel(context: Context, id: String) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction("com.pixel.callreminderprototype.REMINDER_$id")
        val pending = PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java)?.cancel(pending)
        pending.cancel()
    }
}
