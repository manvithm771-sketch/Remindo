package com.pixel.callreminderprototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CallHistoryItem(
    val id: String,
    val title: String,
    val message: String,
    val source: String,
    val status: String,
    val calledAt: Long,
    val durationSeconds: Int? = null
)

object CallHistoryStore {
    private const val PREFS = "pixel_call_history"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 200

    fun all(context: Context): MutableList<CallHistoryItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]") ?: "[]"
        val result = mutableListOf<CallHistoryItem>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val dur = if (o.has("durationSeconds") && !o.isNull("durationSeconds")) {
                    o.optInt("durationSeconds", 0)
                } else null
                result.add(
                    CallHistoryItem(
                        id = o.optString("id"),
                        title = o.optString("title", "Reminder"),
                        message = o.optString("message", ""),
                        source = o.optString("source", "reminder"),
                        status = o.optString("status", "ringing"),
                        calledAt = o.optLong("calledAt", System.currentTimeMillis()),
                        durationSeconds = dur
                    )
                )
            }
        } catch (_: Exception) {
        }
        result.sortByDescending { it.calledAt }
        return result
    }

    fun saveAll(context: Context, items: List<CallHistoryItem>) {
        val array = JSONArray()
        items.take(MAX_ITEMS).forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("message", item.message)
                put("source", item.source)
                put("status", item.status)
                put("calledAt", item.calledAt)
                if (item.durationSeconds != null) {
                    put("durationSeconds", item.durationSeconds)
                }
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ITEMS, array.toString()).apply()
    }

    fun recordCall(
        context: Context,
        title: String,
        message: String,
        source: String,
        status: String = "ringing"
    ): String {
        val id = UUID.randomUUID().toString()
        val items = all(context)
        items.add(
            0,
            CallHistoryItem(
                id = id,
                title = title.ifBlank { "Reminder" },
                message = message.trim(),
                source = source,
                status = status,
                calledAt = System.currentTimeMillis(),
                durationSeconds = null
            )
        )
        saveAll(context, items)
        return id
    }

    fun updateStatus(
        context: Context,
        id: String,
        status: String,
        durationSeconds: Int? = null
    ) {
        if (id.isBlank()) return
        val items = all(context).map { item ->
            if (item.id == id) {
                item.copy(
                    status = status,
                    durationSeconds = durationSeconds ?: item.durationSeconds
                )
            } else {
                item
            }
        }
        saveAll(context, items)
    }

    fun delete(context: Context, id: String) {
        saveAll(context, all(context).filterNot { it.id == id })
    }

    fun clear(context: Context) {
        saveAll(context, emptyList())
    }
}
