package com.pixel.callreminderprototype

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar

/**
 * Fetches a forecast for the city explicitly entered by the user.
 * No device location is read. The report is delivered only through the
 * app's existing Android Telecom reminder-call connection.
 */
class WeatherAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val PREFS = "call_reminder_weather"
        const val KEY_CITY = "weather_city"
        const val KEY_LANGUAGE = "weather_language"
        const val KEY_ENABLED = "weather_enabled"
        private const val ACTION_WEATHER = "com.pixel.callreminderprototype.WEATHER_CALL"
        private const val TAG = "WeatherBriefing"

        fun cancelScheduled(context: Context) {
            val intent = Intent(context, WeatherAlarmReceiver::class.java).setAction(ACTION_WEATHER)
            val pending = PendingIntent.getBroadcast(
                context, 8021, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            context.getSystemService(AlarmManager::class.java)?.cancel(pending)
            pending.cancel()
        }

        fun scheduleNext(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_ENABLED, false)) return

            val now = Calendar.getInstance()
            val next = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 8)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
            }
            val intent = Intent(context, WeatherAlarmReceiver::class.java).setAction(ACTION_WEATHER)
            val pending = PendingIntent.getBroadcast(
                context, 8021, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            context.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
        }

        fun fetchAndCall(context: Context, city: String, language: String, pendingResult: PendingResult? = null) {
            Thread {
                var historyId = ""
                try {
                    val report = buildReport(city)
                    historyId = CallHistoryStore.recordCall(
                        context = context,
                        title = "Weather",
                        message = report,
                        source = "weather",
                        status = "ringing"
                    )
                    val handle = PhoneAccountHandle(
                        ComponentName(context, ReminderConnectionService::class.java),
                        "call_reminder_managed_account"
                    )
                    val extras = android.os.Bundle().apply {
                        putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, "Weather")
                        putString(ReminderConnectionService.EXTRA_CALLER_NAME, "Weather")
                        putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, "en")
                        putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, report)
                        putString(ReminderConnectionService.EXTRA_HISTORY_ID, historyId)
                    }
                    ReminderNotification.show(
                        context,
                        "Weather update",
                        "Your weather update is ready. Answer the reminder call to hear it.",
                        "weather:$historyId"
                    )
                    context.getSystemService(TelecomManager::class.java)
                        .addNewIncomingCall(handle, extras)
                    Log.i(TAG, "Weather reminder call requested for $city")
                } catch (error: Exception) {
                    if (historyId.isNotBlank()) {
                        CallHistoryStore.updateStatus(context, historyId, "declined")
                    }
                    Log.e(TAG, "Could not fetch or deliver weather for $city", error)
                } finally {
                    pendingResult?.finish()
                }
            }.start()
        }

        private fun getJson(address: String): JSONObject {
            val connection = URL(address).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("Accept", "application/json")
                if (connection.responseCode !in 200..299) {
                    throw IllegalStateException("Weather server returned HTTP ${connection.responseCode}")
                }
                return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        }

        private fun buildReport(city: String): String {
            val encodedCity = URLEncoder.encode(city, "UTF-8")
            val geo = getJson(
                "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=en&format=json"
            )
            val results = geo.optJSONArray("results")
                ?: throw IllegalArgumentException("City not found. Check the spelling.")
            if (results.length() == 0) throw IllegalArgumentException("City not found. Check the spelling.")
            val place = results.getJSONObject(0)
            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")
            val resolvedCity = place.optString("name", city)

            val forecast = getJson(
                "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
                    "&timezone=auto&forecast_days=1"
            )
            val current = forecast.getJSONObject("current")
            val daily = forecast.getJSONObject("daily")
            val high = daily.getJSONArray("temperature_2m_max").optDouble(0)
            val low = daily.getJSONArray("temperature_2m_min").optDouble(0)
            val rain = daily.getJSONArray("precipitation_probability_max").optInt(0)
            val sunrise = format12Hour(daily.getJSONArray("sunrise").optString(0))
            val sunset = format12Hour(daily.getJSONArray("sunset").optString(0))
            val temp = current.getDouble("temperature_2m").toInt()
            val condition = conditionText(current.getInt("weather_code"))
            val todayHigh = high.toInt()
            val todayLow = low.toInt()

            val rainAdvice = if (rain >= 60) {
                "Rain is likely today. Carry an umbrella if you're going outside."
            } else {
                "No significant rain is expected today. You can go outside freely without an umbrella."
            }
            val temperatureAdvice = when {
                todayHigh < 23 ->
                    "Today’s weather is cool, wear the light jokect when you go outside and avoid the cold water."
                todayHigh in 24..30 ->
                    "Today’s temperature is between 24 and 30 degrees Celsius. When you go outside take a lite sunscreen and today at least you drink 2 L of water."
                todayHigh in 32..35 ->
                    "Today’s temperature is between 32 and 35 degrees Celsius. When you go outside do not forget teh sunscreen. Today at least you drink 3 L of water."
                else -> ""
            }
            val advicePart = if (temperatureAdvice.isNotBlank()) " $temperatureAdvice" else ""

            return "Here's your weather update for today. Today in $resolvedCity, the current temperature is $temp degrees Celsius. The highest temperature today will be around $todayHigh degrees, and the lowest will be $todayLow degrees. $rainAdvice$advicePart The sun will rise at $sunrise and set at $sunset. That's your weather update, boss. Have a wonderful day!"
        }

        data class HourlyWeatherSlot(
            val timeLabel: String,
            val kind: String, // "weather", "sunrise", "sunset"
            val weatherCode: Int,
            val temperatureC: Int?,
            val isNight: Boolean
        )

        data class DetailedWeather(
            val city: String,
            val country: String,
            val temperatureC: Int,
            val feelsLikeC: Int,
            val condition: String,
            val highC: Int,
            val lowC: Int,
            val humidityPercent: Int,
            val windKmh: Int,
            val rainChancePercent: Int,
            val sunrise: String,
            val sunset: String,
            val hourlySummary: String,
            val hourlySlots: List<HourlyWeatherSlot>
        )

        private fun format12Hour(isoLocal: String): String {
            val timePart = isoLocal.substringAfter("T", "")
            val parts = timePart.split(":")
            val h24 = parts.getOrNull(0)?.toIntOrNull() ?: return timePart
            val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val period = if (h24 >= 12) "PM" else "AM"
            val h12 = if (h24 % 12 == 0) 12 else h24 % 12
            return String.format("%d:%02d %s", h12, m, period)
        }

        private fun toLocalMinutesKey(isoLocal: String): Long {
            val datePart = isoLocal.substringBefore("T", "")
            val timePart = isoLocal.substringAfter("T", "")
            if (datePart.isBlank() || timePart.isBlank()) return 0L
            val dParts = datePart.split("-")
            val tParts = timePart.split(":")
            val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                set(
                    dParts.getOrNull(0)?.toIntOrNull() ?: 2026,
                    (dParts.getOrNull(1)?.toIntOrNull() ?: 1) - 1,
                    dParts.getOrNull(2)?.toIntOrNull() ?: 1,
                    tParts.getOrNull(0)?.toIntOrNull() ?: 0,
                    tParts.getOrNull(1)?.toIntOrNull() ?: 0,
                    0
                )
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis / 60000L
        }

        private fun buildHourlySummary(codes: List<Int>, lowC: Int): String {
            val upcoming = codes.take(6)
            val lead = when {
                upcoming.any { it >= 95 } -> "Thunderstorms likely early."
                upcoming.any { it in 51..67 || it in 80..82 } -> "Rain showers likely early."
                upcoming.any { it in 71..77 } -> "Snowfall expected early."
                upcoming.any { it == 45 || it == 48 } -> "Foggy conditions expected."
                upcoming.any { it == 3 } -> "Mostly cloudy skies."
                upcoming.any { it == 1 || it == 2 } -> "Partly cloudy skies."
                else -> "Clear skies expected."
            }
            return "$lead Low ${lowC}C."
        }

        fun fetchDetailedWeather(city: String): DetailedWeather {
            val trimmed = city.trim().ifBlank { "Bengaluru" }
            val encodedCity = URLEncoder.encode(trimmed, "UTF-8")
            val geo = getJson(
                "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=en&format=json"
            )
            val results = geo.optJSONArray("results")
                ?: throw IllegalArgumentException("City not found. Check the spelling.")
            if (results.length() == 0) throw IllegalArgumentException("City not found. Check the spelling.")
            val place = results.getJSONObject(0)
            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")
            val resolvedCity = place.optString("name", trimmed)
            val country = place.optString("country", "")

            val forecast = getJson(
                "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
                    "&hourly=temperature_2m,weather_code" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
                    "&timezone=auto&forecast_days=2"
            )
            val current = forecast.getJSONObject("current")
            val daily = forecast.getJSONObject("daily")
            val high = kotlin.math.round(daily.getJSONArray("temperature_2m_max").optDouble(0)).toInt()
            val low = kotlin.math.round(daily.getJSONArray("temperature_2m_min").optDouble(0)).toInt()
            val rain = daily.getJSONArray("precipitation_probability_max").optInt(0)
            val sunrise = daily.getJSONArray("sunrise").optString(0).takeLast(5).ifBlank { "--:--" }
            val sunset = daily.getJSONArray("sunset").optString(0).takeLast(5).ifBlank { "--:--" }
            val temp = kotlin.math.round(current.getDouble("temperature_2m")).toInt()
            val feels = kotlin.math.round(current.getDouble("apparent_temperature")).toInt()
            val humidity = current.getInt("relative_humidity_2m")
            val wind = kotlin.math.round(current.getDouble("wind_speed_10m")).toInt()
            val currentCode = current.getInt("weather_code")
            val rawCond = conditionText(currentCode)
            val titleCond = rawCond.split(" ").joinToString(" ") { w ->
                w.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
            }

            val currentIso = current.optString("time", "")
            val nowMin = if (currentIso.isNotBlank()) toLocalMinutesKey(currentIso) else 0L
            val hourlyObj = forecast.optJSONObject("hourly")
            val hTimes = hourlyObj?.optJSONArray("time")
            val hTemps = hourlyObj?.optJSONArray("temperature_2m")
            val hCodes = hourlyObj?.optJSONArray("weather_code")

            val rawSlots = mutableListOf<Pair<Long, HourlyWeatherSlot>>()
            val pickedCodes = mutableListOf<Int>()

            if (hTimes != null) {
                for (i in 0 until hTimes.length()) {
                    val tStr = hTimes.optString(i)
                    val tMin = toLocalMinutesKey(tStr)
                    if (nowMin > 0L && tMin < nowMin - 30L) continue
                    if (pickedCodes.size >= 24) break
                    val code = hCodes?.optInt(i, currentCode) ?: currentCode
                    val hourNum = tStr.substringAfter("T", "12").substringBefore(":").toIntOrNull() ?: 12
                    val hTemp = kotlin.math.round(hTemps?.optDouble(i, temp.toDouble()) ?: temp.toDouble()).toInt()
                    pickedCodes.add(code)
                    rawSlots.add(
                        tMin to HourlyWeatherSlot(
                            timeLabel = format12Hour(tStr),
                            kind = "weather",
                            weatherCode = code,
                            temperatureC = hTemp,
                            isNight = hourNum < 6 || hourNum >= 19
                        )
                    )
                }
            }

            if (rawSlots.isNotEmpty()) {
                val minW = rawSlots.first().first
                val maxW = rawSlots.last().first
                val srArr = daily.optJSONArray("sunrise")
                val ssArr = daily.optJSONArray("sunset")
                if (srArr != null) {
                    for (i in 0 until srArr.length()) {
                        val sr = srArr.optString(i)
                        val m = toLocalMinutesKey(sr)
                        if (m in minW..maxW) {
                            rawSlots.add(m to HourlyWeatherSlot(format12Hour(sr), "sunrise", 0, null, false))
                        }
                    }
                }
                if (ssArr != null) {
                    for (i in 0 until ssArr.length()) {
                        val ss = ssArr.optString(i)
                        val m = toLocalMinutesKey(ss)
                        if (m in minW..maxW) {
                            rawSlots.add(m to HourlyWeatherSlot(format12Hour(ss), "sunset", 0, null, false))
                        }
                    }
                }
            }

            rawSlots.sortBy { it.first }
            val hourlySlots = rawSlots.map { it.second }
            val summary = buildHourlySummary(if (pickedCodes.isNotEmpty()) pickedCodes else listOf(currentCode), low)

            return DetailedWeather(
                city = resolvedCity,
                country = country,
                temperatureC = temp,
                feelsLikeC = feels,
                condition = titleCond,
                highC = high,
                lowC = low,
                humidityPercent = humidity,
                windKmh = wind,
                rainChancePercent = rain,
                sunrise = sunrise,
                sunset = sunset,
                hourlySummary = summary,
                hourlySlots = hourlySlots
            )
        }

        private fun conditionText(code: Int): String = when (code) {
            0 -> "clear skies"
            1 -> "mainly clear"
            2 -> "partly cloudy"
            3 -> "overcast"
            45, 48 -> "foggy"
            in 51..67 -> "drizzle or rain"
            in 71..77 -> "snowfall"
            in 80..82 -> "rain showers"
            in 95..99 -> "thunderstorms"
            else -> "variable conditions"
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            scheduleNext(context)
            return
        }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return
        val city = prefs.getString(KEY_CITY, null) ?: return
        val language = "en"

        // Schedule tomorrow first, so a network failure does not stop future reports.
        scheduleNext(context)
        val pendingResult = goAsync()
        fetchAndCall(context, city, language, pendingResult)
    }
}
