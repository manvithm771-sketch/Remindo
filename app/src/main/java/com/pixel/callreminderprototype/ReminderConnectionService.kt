package com.pixel.callreminderprototype

import android.net.Uri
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
        const val EXTRA_SPEECH_LANGUAGE = "extra_speech_language"
        private const val TAG = "ReminderTelecomTest"
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ): Connection {
        val title = request.extras?.getString(EXTRA_REMINDER_TITLE) ?: "Reminder"
        val language = request.extras?.getString(EXTRA_SPEECH_LANGUAGE) ?: "en"
        Log.i(TAG, "Incoming reminder: $title; speech language=$language")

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

                // Initialize the selected language voice before the user answers.
                textToSpeech = TextToSpeech(this@ReminderConnectionService) { result ->
                    if (connectionEnded) return@TextToSpeech

                    if (result == TextToSpeech.SUCCESS) {
                        val locale = if (language == "kn") Locale("kn", "IN") else Locale("en", "IN")
                        val languageResult = textToSpeech?.setLanguage(locale)
                        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            Log.e(TAG, "Selected TTS language is unavailable: $locale")
                            return@TextToSpeech
                        }

                        // Use a natural speaking pace and normal pitch.
                        textToSpeech?.setSpeechRate(0.95f)
                        textToSpeech?.setPitch(1.0f)

                        // Consider both offline and online voices. Some engines provide
                        // higher-quality network voices, which the old offline-only filter missed.
                        val matchingVoice = textToSpeech?.voices
                            ?.filter { it.locale.language == locale.language }
                            ?.maxWithOrNull(
                                compareBy<android.speech.tts.Voice> { it.quality }
                                    .thenBy { it.locale.country == locale.country }
                                    .thenBy { it.isNetworkConnectionRequired }
                            )
                        if (matchingVoice != null) {
                            textToSpeech?.voice = matchingVoice
                            Log.i(
                                TAG,
                                "Selected TTS voice: ${matchingVoice.name}; quality=${matchingVoice.quality}; " +
                                    "networkRequired=${matchingVoice.isNetworkConnectionRequired}"
                            )
                        } else {
                            Log.w(TAG, "No matching voice listed; using engine default for $locale")
                        }

                        ttsReady = true
                        speakIfReady()
                    } else {
                        Log.e(TAG, "TextToSpeech initialization failed: $result")
                    }
                }
            }

            override fun onAnswer() {
                Log.i(TAG, "Answered; announcement scheduled after 1 second")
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
                val spokenText = if (language == "kn") {
                    "Hello basu, ಇವತ್ತು ${day}ನೇ ತಾರೀಕ್ ಕಣೋ, ಎಲೆಕ್ಟ್ರಿಸಿಟಿ ಬಿಲ್ ಕಟ್ಬೇಕು."
                } else {
                    val ordinalDay = when {
                        day % 100 in 11..13 -> "${day}th"
                        day % 10 == 1 -> "${day}st"
                        day % 10 == 2 -> "${day}nd"
                        day % 10 == 3 -> "${day}rd"
                        else -> "${day}th"
                    }
                    val weekday = today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                    "Hello Boss, today is $ordinalDay $weekday. Time to pay $title."
                }

                val result = textToSpeech?.speak(
                    spokenText,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "call-reminder-announcement"
                )
                Log.i(TAG, "Started $language announcement; result=$result")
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
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
                destroy()
            }

            override fun onDisconnect() {
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                destroy()
            }

            override fun onAbort() {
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
        Log.e(TAG, "Android Telecom rejected incoming-call request")
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
    }
}
