package com.pixel.callreminderprototype

import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import java.util.Locale

private fun isLikelyMaleVoice(voice: android.speech.tts.Voice): Boolean {
    val name = voice.name.lowercase(Locale.ROOT)
    return listOf("male", "masculine", "man", "david", "mark", "james", "daniel", "guy", "alex", "tom", "matthew")
        .any { token -> name.contains(token) }
}

/**
 * Handles only a locally generated reminder-call connection.
 * It does not dial a telephone number or connect to a mobile network.
 */
class ReminderConnectionService : ConnectionService() {
    companion object {
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        const val EXTRA_SPEECH_LANGUAGE = "extra_speech_language"
        const val EXTRA_SPOKEN_MESSAGE = "extra_spoken_message"
        const val EXTRA_HISTORY_ID = "extra_history_id"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        private const val TAG = "ReminderTelecomTest"
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ): Connection {
        val title = request.extras?.getString(EXTRA_REMINDER_TITLE) ?: "Reminder"
        val language = "en"
        val customSpokenMessage = request.extras?.getString(EXTRA_SPOKEN_MESSAGE)
        val historyId = request.extras?.getString(EXTRA_HISTORY_ID).orEmpty()
        val oneTimeReminderId = request.extras?.getString(EXTRA_REMINDER_ID).orEmpty()
        Log.i(TAG, "Local reminder alert created; title=$title; speech language=$language")

        return object : Connection() {
            private val mainHandler = Handler(Looper.getMainLooper())
            private var textToSpeech: TextToSpeech? = null
            private var ttsReady = false
            private var oneSecondAfterAnswer = false
            private var connectionEnded = false
            private var answeredAtMs = 0L
            private var reminderDeleted = false
            private val audioManager = getSystemService(AudioManager::class.java)
            private var previousCallVolume: Int? = null

            init {
                // Deliberately do not set a telephone-number address.
                // The system call UI receives only the reminder display name.
                setCallerDisplayName(title, TelecomManager.PRESENTATION_ALLOWED)
                setRinging()

                // Use only an installed offline voice; no network voice is selected.
                textToSpeech = TextToSpeech(this@ReminderConnectionService) { result ->
                    if (connectionEnded) return@TextToSpeech

                    if (result == TextToSpeech.SUCCESS) {
                        val locale = if (language == "kn") Locale("kn", "IN") else Locale("en", "IN")
                        val languageResult = textToSpeech?.setLanguage(locale)
                        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            Log.e(TAG, "Selected offline TTS language is unavailable: $locale")
                            return@TextToSpeech
                        }

                        textToSpeech?.setSpeechRate(0.92f)
                        // A slightly lower pitch helps avoid the default high-pitched device voice.
                        textToSpeech?.setPitch(0.86f)
                        textToSpeech?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )

                        val settings = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
                        val savedVoiceName = settings.getString("english_voice_name", null)
                        val availableOfflineVoices = textToSpeech?.voices
                            ?.filter {
                                it.locale.language == locale.language &&
                                    !it.isNetworkConnectionRequired
                            }.orEmpty()
                        val likelyMaleVoices = availableOfflineVoices.filter(::isLikelyMaleVoice)
                        val selectedVoice = if (locale.language == "en" && !savedVoiceName.isNullOrBlank()) {
                            availableOfflineVoices.firstOrNull {
                                it.name == savedVoiceName && (likelyMaleVoices.isEmpty() || isLikelyMaleVoice(it))
                            }
                        } else null
                        val offlineVoice = selectedVoice ?: (likelyMaleVoices.ifEmpty { availableOfflineVoices }).maxWithOrNull(
                            compareBy<android.speech.tts.Voice> { it.quality }
                                .thenBy { it.locale.country == locale.country }
                        )

                        if (offlineVoice != null) {
                            textToSpeech?.voice = offlineVoice
                            Log.i(
                                TAG,
                                "Selected offline TTS voice: ${offlineVoice.name}; quality=${offlineVoice.quality}"
                            )
                        } else {
                            Log.w(TAG, "No matching offline voice listed for $locale; using engine default")
                        }

                        ttsReady = true
                        speakIfReady()
                    } else {
                        Log.e(TAG, "TextToSpeech initialization failed: $result")
                    }
                }
            }

            override fun onAnswer() {
                Log.i(TAG, "Reminder answered; announcement scheduled after 1 second")
                answeredAtMs = System.currentTimeMillis()
                CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "answered")
                setActive()
                mainHandler.postDelayed({
                    oneSecondAfterAnswer = true
                    speakIfReady()
                }, 1_000L)
            }

            private fun speakIfReady() {
                if (connectionEnded || !oneSecondAfterAnswer || !ttsReady) return

                val currentTime = java.time.LocalTime.now()
                val greeting = when {
                    currentTime >= java.time.LocalTime.of(5, 0) &&
                        currentTime < java.time.LocalTime.of(11, 0) -> "Good morning."
                    currentTime >= java.time.LocalTime.of(12, 0) &&
                        currentTime < java.time.LocalTime.of(16, 0) -> "Good afternoon."
                    currentTime >= java.time.LocalTime.of(16, 0) &&
                        currentTime < java.time.LocalTime.of(20, 0) -> "Good evening."
                    else -> ""
                }
                val spokenBody = customSpokenMessage?.takeIf { it.isNotBlank() } ?: title
                val spokenText = listOf("Hello boss.", greeting, spokenBody)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")

                raiseCallVolumeForAnnouncement()
                val speechParams = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                    putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_VOICE_CALL)
                }
                val result = textToSpeech?.speak(
                    spokenText,
                    TextToSpeech.QUEUE_FLUSH,
                    speechParams,
                    "call-reminder-announcement"
                )
                Log.i(TAG, "Started local $language announcement; result=$result")
            }

            private fun deleteOneTimeReminderAfterHandling() {
                if (reminderDeleted || oneTimeReminderId.isBlank()) return
                reminderDeleted = true
                ReminderStore.delete(this@ReminderConnectionService, oneTimeReminderId)
                Log.i(TAG, "One-time reminder deleted after call was handled: $oneTimeReminderId")
            }

            private fun raiseCallVolumeForAnnouncement() {
                try {
                    if (previousCallVolume == null) {
                        previousCallVolume = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
                    }
                    val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, maximum, 0)
                    Log.i(TAG, "Temporarily raised in-call volume to maximum for reminder speech")
                } catch (error: Exception) {
                    Log.w(TAG, "Could not raise in-call volume; using current phone volume", error)
                }
            }

            private fun restoreCallVolume() {
                val previous = previousCallVolume ?: return
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, previous, 0)
                } catch (error: Exception) {
                    Log.w(TAG, "Could not restore previous in-call volume", error)
                } finally {
                    previousCallVolume = null
                }
            }

            private fun releaseSpeech() {
                connectionEnded = true
                restoreCallVolume()
                mainHandler.removeCallbacksAndMessages(null)
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
                ttsReady = false
            }

            override fun onReject() {
                if (answeredAtMs == 0L) {
                    CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "declined")
                    deleteOneTimeReminderAfterHandling()
                }
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
                destroy()
            }

            override fun onDisconnect() {
                if (answeredAtMs > 0L) {
                    val durationSec = ((System.currentTimeMillis() - answeredAtMs) / 1000L)
                        .toInt()
                        .coerceAtLeast(1)
                    CallHistoryStore.updateStatus(
                        this@ReminderConnectionService,
                        historyId,
                        "answered",
                        durationSec
                    )
                    deleteOneTimeReminderAfterHandling()
                }
                releaseSpeech()
                setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                destroy()
            }

            override fun onAbort() {
                if (answeredAtMs == 0L) {
                    CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "declined")
                } else {
                    val durationSec = ((System.currentTimeMillis() - answeredAtMs) / 1000L)
                        .toInt()
                        .coerceAtLeast(1)
                    CallHistoryStore.updateStatus(
                        this@ReminderConnectionService,
                        historyId,
                        "answered",
                        durationSec
                    )
                    deleteOneTimeReminderAfterHandling()
                }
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
        Log.e(TAG, "Android Telecom rejected local reminder-call request")
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
    }
}
