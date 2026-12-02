package com.pixel.callreminderprototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TodoItem(
    val id: String,
    val title: String,
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val dueAt: Long? = null
)

object TodoStore {
    private const val PREFS = "pixel_call_todos"
    private const val KEY_ITEMS = "items"
    private const val DATA_FILE = "todos"

    fun all(context: Context): MutableList<TodoItem> {
        // One-time migration from the previous SharedPreferences store.
        if (!DurableJsonStore.exists(context, DATA_FILE)) {
            val legacyPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val legacy = legacyPrefs.getString(KEY_ITEMS, "[]") ?: "[]"
            DurableJsonStore.write(context, DATA_FILE, legacy)
            check(DurableJsonStore.read(context, DATA_FILE, "[]") == legacy) {
                "To-do migration verification failed"
            }
            check(legacyPrefs.edit().remove(KEY_ITEMS).commit()) { "Could not clear legacy to-do preferences" }
        }
        val raw = DurableJsonStore.read(context, DATA_FILE, "[]")
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_ITEMS).commit()) {
            "Could not clear legacy to-do preferences"
        }
        val result = mutableListOf<TodoItem>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val created = o.optLong("createdAt", System.currentTimeMillis())
                result.add(
                    TodoItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        completed = o.optBoolean("completed", false),
                        createdAt = created,
                        dueAt = if (o.has("dueAt") && !o.isNull("dueAt")) o.optLong("dueAt") else null
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun saveAll(context: Context, items: List<TodoItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("completed", item.completed)
                put("createdAt", item.createdAt)
                if (item.dueAt != null) put("dueAt", item.dueAt)
            })
        }
        DurableJsonStore.write(context, DATA_FILE, array.toString())
    }

    fun add(context: Context, title: String, dueAt: Long? = null) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        val items = all(context)
        val now = System.currentTimeMillis()
        items.add(
            0,
            TodoItem(
                id = UUID.randomUUID().toString(),
                title = trimmed,
                completed = false,
                createdAt = now,
                dueAt = dueAt
            )
        )
        saveAll(context, items)
    }

    fun toggle(context: Context, id: String) {
        val items = all(context).map {
            if (it.id == id) it.copy(completed = !it.completed) else it
        }
        saveAll(context, items)
    }

    fun updateTitle(context: Context, id: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        val items = all(context).map {
            if (it.id == id) it.copy(title = trimmed) else it
        }
        saveAll(context, items)
    }

    fun delete(context: Context, id: String) {
        saveAll(context, all(context).filterNot { it.id == id })
    }

    fun clearCompleted(context: Context) {
        saveAll(context, all(context).filterNot { it.completed })
    }

    fun markCompleted(context: Context, id: String) {
        val items = all(context).map {
            if (it.id == id) it.copy(completed = true) else it
        }
        saveAll(context, items)
    }

    fun markMissed(context: Context, id: String) {
        val missedTime = System.currentTimeMillis() - 36 * 3600 * 1000L
        val items = all(context).map {
            if (it.id == id) {
                it.copy(
                    completed = false,
                    createdAt = missedTime,
                    dueAt = if (it.dueAt != null) missedTime else null
                )
            } else {
                it
            }
        }
        saveAll(context, items)
    }
}
