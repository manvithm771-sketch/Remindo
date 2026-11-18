package com.pixel.callreminderprototype

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/**
 * APP PURPOSE — LOCAL REMINDER CALLS AND USER-REQUESTED WEATHER BRIEFINGS.
 * Weather data is fetched from Open-Meteo over the internet for a city
 * manually entered by the user. No GPS/location permission is used.
 */
class MainActivity : Activity() {
    private lateinit var telecom: TelecomManager
    private lateinit var accountHandle: PhoneAccountHandle
    private lateinit var status: TextView
    private lateinit var languageSpinner: Spinner
    private lateinit var cityInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        telecom = getSystemService(TelecomManager::class.java)
        accountHandle = PhoneAccountHandle(
            ComponentName(this, ReminderConnectionService::class.java),
            "call_reminder_managed_account"
        )
        buildScreen()
        refreshStatus()
    }

    private fun buildScreen() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
        }

        val heading = TextView(this).apply {
            text = "Call Reminder"
            textSize = 26f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
        }

        val languageLabel = TextView(this).apply {
            text = "Speech language / ಮಾತಿನ ಭಾಷೆ"
            textSize = 18f
            gravity = Gravity.CENTER
        }
        languageSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("ಕನ್ನಡ (Kannada)", "English")
            )
            setSelection(0)
        }

        val registerButton = Button(this).apply {
            text = "1. Register reminder call account"
            setOnClickListener { registerAccount() }
        }
        val testButton = Button(this).apply {
            text = "2. Send test reminder call"
            setOnClickListener { sendTestCall() }
        }
        val refreshButton = Button(this).apply {
            text = "Refresh account instructions"
            setOnClickListener { refreshStatus() }
        }

        val weatherHeading = TextView(this).apply {
            text = "DAILY WEATHER CALL"
            textSize = 19f
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 8)
        }
        cityInput = EditText(this).apply {
            hint = "Enter city (example: Bengaluru)"
            textSize = 16f
            setSingleLine(true)
            setText(getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
                .getString(WeatherAlarmReceiver.KEY_CITY, ""))
        }
        val saveWeatherButton = Button(this).apply {
            text = "Save city and schedule 8:00 AM weather call"
            setOnClickListener { saveWeatherSchedule() }
        }
        val testWeatherButton = Button(this).apply {
            text = "Test weather call now"
            setOnClickListener { testWeatherCall() }
        }

        val note = TextView(this).apply {
            text = "Weather is spoken only during the incoming call. Choose a city manually; GPS is not used. Internet is required."
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }

        layout.addView(heading)
        layout.addView(status)
        layout.addView(languageLabel)
        layout.addView(languageSpinner)
        layout.addView(registerButton)
        layout.addView(testButton)
        layout.addView(refreshButton)
        layout.addView(weatherHeading)
        layout.addView(cityInput)
        layout.addView(saveWeatherButton)
        layout.addView(testWeatherButton)
        layout.addView(note)
        setContentView(layout)
    }

    private fun registerAccount() {
        try {
            registerReminderPhoneAccount()
            status.text = "Reminder account registered. Enable 'Call Reminder - Reminder Alerts' in Calling Accounts, then return here."
            Toast.makeText(this, "Enable the reminder account in Calling Accounts.", Toast.LENGTH_LONG).show()
            openCallingAccountsSettings()
        } catch (error: Exception) {
            status.text = "Registration error: ${error.javaClass.simpleName}: ${error.message}"
        }
    }

    private fun registerReminderPhoneAccount() {
        val account = PhoneAccount.builder(accountHandle, "Call Reminder - Reminder Alerts")
            .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
            .build()
        telecom.registerPhoneAccount(account)
    }

    private fun selectedLanguage(): String =
        if (languageSpinner.selectedItemPosition == 0) "kn" else "en"

    private fun sendTestCall() {
        requestReminderCall("Electricity Bill", selectedLanguage(), null)
    }

    private fun testWeatherCall() {
        val city = cityInput.text.toString().trim()
        if (city.isBlank()) {
            Toast.makeText(this, "Enter a city first.", Toast.LENGTH_SHORT).show()
            return
        }
        getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE).edit()
            .putString(WeatherAlarmReceiver.KEY_CITY, city)
            .putString(WeatherAlarmReceiver.KEY_LANGUAGE, selectedLanguage())
            .apply()
        WeatherAlarmReceiver.fetchAndCall(this, city, selectedLanguage())
        status.text = "Getting the latest weather for $city. The call will arrive when the report is ready."
    }

    private fun saveWeatherSchedule() {
        val city = cityInput.text.toString().trim()
        if (city.isBlank()) {
            Toast.makeText(this, "Enter a city first.", Toast.LENGTH_SHORT).show()
            return
        }
        getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE).edit()
            .putString(WeatherAlarmReceiver.KEY_CITY, city)
            .putString(WeatherAlarmReceiver.KEY_LANGUAGE, selectedLanguage())
            .putBoolean(WeatherAlarmReceiver.KEY_ENABLED, true)
            .apply()
        WeatherAlarmReceiver.scheduleNext(this)
        status.text = "Weather call scheduled for 8:00 AM every day for $city."
        Toast.makeText(this, "Daily 8:00 AM weather call scheduled.", Toast.LENGTH_LONG).show()
    }

    internal fun requestReminderCall(title: String, language: String, spokenMessage: String?) {
        try {
            val extras = Bundle().apply {
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, title)
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, language)
                if (!spokenMessage.isNullOrBlank()) {
                    putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, spokenMessage)
                }
            }
            telecom.addNewIncomingCall(accountHandle, extras)
        } catch (error: Exception) {
            status.text = "Reminder request error: ${error.javaClass.simpleName}: ${error.message}"
        }
    }

    private fun openCallingAccountsSettings() {
        try {
            startActivity(Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS))
        } catch (error: Exception) {
            status.text = "Could not open Calling Accounts settings. Open Phone settings and find Calling Accounts. Details: ${error.message}"
        }
    }

    override fun onResume() {
        super.onResume()
        if (::telecom.isInitialized && ::accountHandle.isInitialized) refreshStatus()
    }

    private fun refreshStatus() {
        status.text = "Register the reminder-call account and enable it in Calling Accounts. Select a city below to schedule its 8:00 AM weather briefing."
    }
}
