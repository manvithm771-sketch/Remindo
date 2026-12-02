package com.pixel.callreminderprototype

import android.content.Context
import org.json.JSONObject

/**
 * Encrypted persistence and one-time migration for small native app settings.
 * Legacy SharedPreferences are cleared only after the encrypted copy is readable.
 */
object LocalSettingsStore {
    private const val WEATHER_DOCUMENT = "weather-settings"
    private const val VOICE_DOCUMENT = "voice-settings"

    fun weather(context: Context): JSONObject {
        if (!DurableJsonStore.exists(context, WEATHER_DOCUMENT)) {
            val legacy = context.getSharedPreferences(WeatherAlarmReceiver.PREFS, Context.MODE_PRIVATE)
            val migrated = JSONObject()
                .put("city", legacy.getString(WeatherAlarmReceiver.KEY_CITY, "") ?: "")
                .put("language", legacy.getString(WeatherAlarmReceiver.KEY_LANGUAGE, "en") ?: "en")
                .put("enabled", legacy.getBoolean(WeatherAlarmReceiver.KEY_ENABLED, false))
            DurableJsonStore.write(context, WEATHER_DOCUMENT, migrated.toString())
            // Verify the encrypted file before removing the old plaintext preferences.
            JSONObject(DurableJsonStore.read(context, WEATHER_DOCUMENT, "{}"))
            check(legacy.edit().clear().commit()) { "Could not clear legacy weather preferences" }
        }
        val settings = JSONObject(DurableJsonStore.read(context, WEATHER_DOCUMENT, "{}"))
        check(context.getSharedPreferences(WeatherAlarmReceiver.PREFS, Context.MODE_PRIVATE).edit().clear().commit()) {
            "Could not clear legacy weather preferences"
        }
        return settings
    }

    fun saveWeather(context: Context, value: JSONObject) {
        DurableJsonStore.write(context, WEATHER_DOCUMENT, value.toString())
        JSONObject(DurableJsonStore.read(context, WEATHER_DOCUMENT, "{}"))
    }

    fun voice(context: Context): JSONObject {
        if (!DurableJsonStore.exists(context, VOICE_DOCUMENT)) {
            val legacy = context.getSharedPreferences("call_reminder_settings", Context.MODE_PRIVATE)
            val migrated = JSONObject()
                .put("voiceName", legacy.getString("english_voice_name", null))
                .put("voiceLabel", legacy.getString("english_voice_label", "Automatic device voice")
                    ?: "Automatic device voice")
            DurableJsonStore.write(context, VOICE_DOCUMENT, migrated.toString())
            JSONObject(DurableJsonStore.read(context, VOICE_DOCUMENT, "{}"))
            check(legacy.edit().remove("english_voice_name").remove("english_voice_label").commit()) {
                "Could not clear legacy voice preferences"
            }
        }
        val settings = JSONObject(DurableJsonStore.read(context, VOICE_DOCUMENT, "{}"))
        check(context.getSharedPreferences("call_reminder_settings", Context.MODE_PRIVATE).edit()
            .remove("english_voice_name").remove("english_voice_label").commit()) {
            "Could not clear legacy voice preferences"
        }
        return settings
    }

    fun saveVoice(context: Context, value: JSONObject) {
        DurableJsonStore.write(context, VOICE_DOCUMENT, value.toString())
        JSONObject(DurableJsonStore.read(context, VOICE_DOCUMENT, "{}"))
    }
}
