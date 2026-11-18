package com.pixel.callreminderprototype

import android.app.Activity
import android.content.ComponentName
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
                listOf("English", "ಕನ್ನಡ (Kannada)")
            )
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

        val note = TextView(this).apply {
            text = "Choose English or Kannada. The selected language will be spoken after answering."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        layout.addView(heading)
        layout.addView(status)
        layout.addView(languageLabel)
        layout.addView(languageSpinner)
        layout.addView(registerButton)
        layout.addView(testButton)
        layout.addView(refreshButton)
        layout.addView(note)
        setContentView(layout)
    }

    private fun registerAccount() {
        try {
            val account = PhoneAccount.builder(accountHandle, "Call Reminder Test")
                .setAddress(Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null))
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            telecom.registerPhoneAccount(account)
            Toast.makeText(this, "Calling account registered. Check whether it is enabled.", Toast.LENGTH_LONG).show()
            refreshStatus()
        } catch (error: Exception) {
            status.text = "Registration error: ${error.javaClass.simpleName}: ${error.message}"
        }
    }

    private fun sendTestCall() {
        try {
            val registered = telecom.getPhoneAccount(accountHandle)
            if (registered == null) {
                status.text = "Register the account first."
                return
            }
            if (!registered.isEnabled) {
                status.text = "The account is registered but not enabled. Enable 'Call Reminder Test' in phone settings."
                Toast.makeText(this, "Enable the registered calling account in system settings first.", Toast.LENGTH_LONG).show()
                return
            }

            val selectedLanguage = if (languageSpinner.selectedItemPosition == 1) "kn" else "en"
            val extras = Bundle().apply {
                putParcelable(
                    TelecomManager.EXTRA_INCOMING_CALL_ADDRESS,
                    Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null)
                )
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, "Electricity Bill")
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, selectedLanguage)
            }
            telecom.addNewIncomingCall(accountHandle, extras)
            status.text = "Incoming-call request sent. Speech language: ${if (selectedLanguage == "kn") "Kannada" else "English"}."
        } catch (error: Exception) {
            status.text = "Call request error: ${error.javaClass.simpleName}: ${error.message}"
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
