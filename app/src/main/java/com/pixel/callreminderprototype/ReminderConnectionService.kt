package com.pixel.callreminderprototype

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class ReminderConnectionService : ConnectionService() {
    companion object {
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        private const val TAG = "ReminderTelecomTest"
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ): Connection {
        val title = request.extras?.getString(EXTRA_REMINDER_TITLE) ?: "Reminder"
        Log.i(TAG, "Telecom requested incoming connection: $title")

        return object : Connection() {
            private val mainHandler = Handler(Looper.getMainLooper())
            private var textToSpeech: TextToSpeech? = null
            private var ttsReady = false
            private var oneSecondAfterAnswer = false
            private var connectionEnded = false

            init {
                setAddress(
                    Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null),
                    TelecomManager.PRESENTATION_ALLOWED
                )
                setCallerDisplayName(title, TelecomManager.PRESENTATION_ALLOWED)
                setRinging()

                // Prepare the speech engine while the incoming-call screen is ringing.
                // This avoids adding the TTS startup time after the user answers.
                textToSpeech = TextToSpeech(this@ReminderConnectionService) { result ->
                    if (connectionEnded) return@TextToSpeech

                    if (result == TextToSpeech.SUCCESS) {
                        val languageResult = textToSpeech?.setLanguage(Locale("en", "IN"))
                        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            Log.e(TAG, "English (India) voice is not available on this device")
                        } else {
                            ttsReady = true
                            Log.i(TAG, "TextToSpeech is ready")
                            speakIfReady()
                        }
                    } else {
                        Log.e(TAG, "TextToSpeech initialization failed: $result")
                    }
                }
            }

            override fun onAnswer() {
                Log.i(TAG, "User answered reminder call; speech scheduled in 1 second")
                setActive()
                mainHandler.postDelayed({
                    oneSecondAfterAnswer = true
                    speakIfReady()
                }, 1_000L)
            }

            private fun speakIfReady() {
                if (connectionEnded || !oneSecondAfterAnswer || !ttsReady) return

                val today = LocalDate.now()
                val day = today.dayOfMonth
                val ordinalDay = when {
                    day % 100 in 11..13 -> "${day}th"
                    day % 10 == 1 -> "${day}st"
                    day % 10 == 2 -> "${day}nd"
                    day % 10 == 3 -> "${day}rd"
                    else -> "${day}th"
                }
                val weekday = today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                val spokenText = "Hello Boss, today is $ordinalDay $weekday. Time to pay $title."

                val result = textToSpeech?.speak(
                    spokenText,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "call-reminder-announcement"
                )
                Log.i(TAG, "Reminder announcement started: $spokenText; result=$result")
            }

            private fun releaseSpeech() {
                connectionEnded = true
                mainHandler.removeCallbacksAndMessages(null)
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
                ttsReady = false
            }

            override fun onReject() {
                Log.i(TAG, "User declined reminder call; no retry will be scheduled")
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
                destroy()
            }

            override fun onDisconnect() {
                Log.i(TAG, "User manually ended reminder call")
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                destroy()
            }

            override fun onAbort() {
                Log.i(TAG, "Reminder call aborted")
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.CANCELED))
                destroy()
            }
        }
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ) {
        Log.e(TAG, "Android Telecom rejected the incoming-call request")
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
    }
}
