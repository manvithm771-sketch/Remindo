package com.pixel.callreminderprototype

import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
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
            private var textToSpeech: TextToSpeech? = null
            private var connectionEnded = false

            init {
                setAddress(
                    Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null),
                    TelecomManager.PRESENTATION_ALLOWED
                )
                setCallerDisplayName(title, TelecomManager.PRESENTATION_ALLOWED)
                setRinging()
            }

            override fun onAnswer() {
                Log.i(TAG, "User answered reminder call")
                setActive()
                startReminderSpeech()
            }

            private fun startReminderSpeech() {
                if (connectionEnded) return

                textToSpeech?.shutdown()
                textToSpeech = TextToSpeech(this@ReminderConnectionService) { result ->
                    if (connectionEnded) {
                        textToSpeech?.shutdown()
                        textToSpeech = null
                        return@TextToSpeech
                    }

                    if (result == TextToSpeech.SUCCESS) {
                        val languageResult = textToSpeech?.setLanguage(Locale.getDefault())
                        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            Log.e(TAG, "Device TTS does not support the current language")
                            return@TextToSpeech
                        }

                        val spokenText = "Reminder: $title"
                        val speakResult = textToSpeech?.speak(
                            spokenText,
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "call-reminder-announcement"
                        )
                        Log.i(TAG, "Started reminder speech; result=$speakResult")
                    } else {
                        Log.e(TAG, "TextToSpeech initialization failed: $result")
                    }
                }
            }

            private fun releaseSpeech() {
                connectionEnded = true
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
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
