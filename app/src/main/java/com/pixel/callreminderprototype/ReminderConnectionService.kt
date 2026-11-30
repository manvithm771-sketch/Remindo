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

private fun hasMaleVoiceHint(name: String): Boolean {
    val normalized = name.lowercase(Locale.ROOT)
    return listOf("male", "masculine", "david", "mark", "james", "daniel", "guy", "alex", "tom", "matthew")
        .any { token -> normalized.contains(token) }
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
                        val requestedLocale = Locale("en", "IN")
                        textToSpeech?.setSpeechRate(0.96f)
                        textToSpeech?.setPitch(1.0f)
                        textToSpeech?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )

                        val settings = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
                        val savedVoiceName = settings.getString("english_voice_name", null)
                        val availableOfflineVoices = textToSpeech?.voices
                            ?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                            .orEmpty()
                        val selectedVoice = availableOfflineVoices.firstOrNull {
                            !savedVoiceName.isNullOrBlank() && it.name == savedVoiceName
                        }
                        val fallbackVoice = availableOfflineVoices.sortedWith(
                            compareByDescending<android.speech.tts.Voice> { hasMaleVoiceHint(it.name) }
                                .thenByDescending { it.quality }
                                .thenByDescending { it.locale.country == "IN" }
                                .thenBy { it.name }
                        ).firstOrNull()
                        val offlineVoice = selectedVoice ?: fallbackVoice

                        if (offlineVoice != null) {
                            textToSpeech?.setLanguage(offlineVoice.locale)
                            textToSpeech?.voice = offlineVoice
                            Log.i(
                                TAG,
                                "Selected offline English TTS voice: ${offlineVoice.name}; quality=${offlineVoice.quality}"
                            )
                        } else {
                            val languageResult = textToSpeech?.setLanguage(requestedLocale)
                            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                Log.e(TAG, "No offline English TTS voice is installed")
                                return@TextToSpeech
                            }
                            Log.w(TAG, "No offline English voice listed; using the device English default")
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
                if (connectionEnded || !oneSecondAfterAnswer ||
                    (!ttsReady && !KittenVoiceEngine.isModelReady(this@ReminderConnectionService))
                ) return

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

                if (KittenVoiceEngine.isModelReady(this@ReminderConnectionService)) {
                    raiseCallVolumeForAnnouncement()
                    val sid = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
                        .getInt("kitten_voice_sid", 0)
                    val accepted = KittenVoiceEngine.speak(
                        this@ReminderConnectionService,
                        spokenText,
                        sid,
                        speed = 0.96f,
                        usage = AudioAttributes.USAGE_VOICE_COMMUNICATION,
                        onError = { error ->
                            Log.e(TAG, "Neural voice failed; falling back to Android TTS: $error")
                            mainHandler.post {
                                if (!connectionEnded && ttsReady) {
                                    val fallbackParams = Bundle().apply {
                                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                                        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_VOICE_CALL)
                                    }
                                    textToSpeech?.speak(
                                        spokenText,
                                        TextToSpeech.QUEUE_FLUSH,
                                        fallbackParams,
                                        "call-reminder-announcement-fallback"
                                    )
                                }
                            }
                        }
                    )
                    if (accepted) {
                        Log.i(TAG, "Started offline Kitten neural English announcement; speaker=$sid")
                        return
                    }
                }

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
                KittenVoiceEngine.stop()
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
