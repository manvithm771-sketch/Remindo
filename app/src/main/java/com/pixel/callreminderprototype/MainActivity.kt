package com.pixel.callreminderprototype

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/**
 * APP PURPOSE — REMINDER CALLS ONLY.
 *
 * This app asks Android Telecom to display a local reminder-call interface
 * and speaks the reminder after the user answers.
 *
 * It DOES NOT place real SIM/mobile-network telephone calls, dial phone
 * numbers, or access contacts, call logs, SMS, location, camera, microphone,
 * photos, or files. It does not send personal data to a server.
 *
 * The manifest intentionally contains no <uses-permission> declarations.
 * Do not add permissions unless a future, explicitly requested feature
 * genuinely requires one and its purpose is documented.
 */
class MainActivity : Activity() {
    private lateinit var telecom: TelecomManager
    private lateinit var accountHandle: PhoneAccountHandle
    private lateinit var status: TextView
    private lateinit var languageSpinner: Spinner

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
            setPadding(28, 36, 28, 36)
        }

        val heading = TextView(this).apply {
            text = "Native Reminder Call Test"
            textSize = 24f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }

        val languageLabel = TextView(this).apply {
            text = "Speech language / ಮಾತಿನ ಭಾಷೆ"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 8)
        }
        languageSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("ಕನ್ನಡ (Kannada)", "English")
            )
            // Kannada is the default language. Users can select English manually.
            setSelection(0)
        }

        val registerButton = Button(this).apply {
            text = "1. Register reminder call account"
            setOnClickListener { registerAccount() }
        }
        val testButton = Button(this).apply {
            text = "2. Send test incoming call"
            setOnClickListener { sendTestCall() }
        }
        val refreshButton = Button(this).apply {
            text = "Refresh account status"
            setOnClickListener { refreshStatus() }
        }

        val languageNote = TextView(this).apply {
            text = "Kannada is selected by default. Choose English if you prefer."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 8)
        }

        val purposeNote = TextView(this).apply {
            text = "REMINDER CALLS ONLY\nThis app displays a reminder-call interface through Android Telecom. It does not place real phone calls or access contacts, SMS, location, camera, microphone, or files."
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }

        layout.addView(heading)
        layout.addView(status)
        layout.addView(languageLabel)
        layout.addView(languageSpinner)
        layout.addView(registerButton)
        layout.addView(testButton)
        layout.addView(refreshButton)
        layout.addView(languageNote)
        layout.addView(purposeNote)
        setContentView(layout)
    }

    private fun registerAccount() {
        try {
            registerReminderPhoneAccount()
            Toast.makeText(this, "Calling account registered.", Toast.LENGTH_LONG).show()
            refreshStatus()
        } catch (error: Exception) {
            status.text = "Registration error: ${error.javaClass.simpleName}: ${error.message}"
        }
    }

    private fun registerReminderPhoneAccount() {
        // Register only the managed Telecom provider needed to present reminders.
        val account = PhoneAccount.builder(accountHandle, "Call Reminder Test")
            .setAddress(Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null))
            .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
            .build()
        telecom.registerPhoneAccount(account)
    }

    private fun sendTestCall() {
        try {
            var registered = telecom.getPhoneAccount(accountHandle)

            // First-time users are registered automatically before opening system settings.
            if (registered == null) {
                registerReminderPhoneAccount()
                registered = telecom.getPhoneAccount(accountHandle)
            }

            if (registered == null || !registered.isEnabled) {
                status.text = "Enable 'Call Reminder Test' in Calling Accounts, then return and tap the test button again."
                openCallingAccountsSettings()
                return
            }

            val selectedLanguage = if (languageSpinner.selectedItemPosition == 0) "kn" else "en"
            val extras = Bundle().apply {
                putParcelable(
                    TelecomManager.EXTRA_INCOMING_CALL_ADDRESS,
                    Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null)
                )
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, "Electricity Bill")
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, selectedLanguage)
            }

            // This asks Android Telecom for a local synthetic reminder-call connection.
            // It does not place a real SIM/mobile-network telephone call.
            telecom.addNewIncomingCall(accountHandle, extras)
            status.text = "Incoming-call request sent. Speech language: ${if (selectedLanguage == "kn") "Kannada" else "English"}."
        } catch (error: Exception) {
            status.text = "Call request error: ${error.javaClass.simpleName}: ${error.message}"
        }
    }

    private fun openCallingAccountsSettings() {
        try {
            startActivity(Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS))
        } catch (error: Exception) {
            status.text = "Could not open Calling Accounts settings automatically. Open Phone app settings and find Calling Accounts. Details: ${error.message}"
            Toast.makeText(this, "Please open Phone settings > Calling Accounts.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::telecom.isInitialized && ::accountHandle.isInitialized) {
            refreshStatus()
        }
    }

    private fun refreshStatus() {
        val account = telecom.getPhoneAccount(accountHandle)
        status.text = when {
            account == null -> "Account status: Not registered"
            account.isEnabled -> "Account status: Registered and enabled"
            else -> "Account status: Registered, but NOT enabled"
        }
    }
}
