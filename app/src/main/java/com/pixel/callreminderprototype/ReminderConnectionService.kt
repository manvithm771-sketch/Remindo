package com.pixel.callreminderprototype

import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Handles a locally generated reminder-call connection.
 * Reminder announcements use Android's native TextToSpeech engine only.
 */
class ReminderConnectionService : ConnectionService() {
    companion object {
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_SPEECH_LANGUAGE = "extra_speech_language"
        const val EXTRA_SPOKEN_MESSAGE = "extra_spoken_message"
        const val EXTRA_HISTORY_ID = "extra_history_id"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        private const val TAG = "ReminderTelecomTest"
    }

    private fun hasMaleVoiceHint(name: String): Boolean {
        val normalized = name.lowercase(Locale.ROOT)
        return listOf("male", "masculine", "david", "mark", "james", "daniel", "guy", "alex", "tom", "matthew")
            .any { token -> normalized.contains(token) }
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ): Connection {
        val title = request.extras?.getString(EXTRA_REMINDER_TITLE) ?: "Reminder"
        val callerName = request.extras?.getString(EXTRA_CALLER_NAME)?.trim().orEmpty().ifBlank { title }
        val customSpokenMessage = request.extras?.getString(EXTRA_SPOKEN_MESSAGE)
        val historyId = request.extras?.getString(EXTRA_HISTORY_ID).orEmpty()
        val oneTimeReminderId = request.extras?.getString(EXTRA_REMINDER_ID).orEmpty()
        Log.i(TAG, "Local reminder alert created; titleLength=${title.length}")

        return object : Connection() {
            private val mainHandler = Handler(Looper.getMainLooper())
            private var connectionEnded = false
            private var answeredAtMs = 0L
            private var answerHandled = false
            private var reminderDeleted = false
            private var reminderTts: TextToSpeech? = null
            private val audioManager = getSystemService(AudioManager::class.java)
            private var previousAnnouncementVolume: Int? = null

            init {
                setCallerDisplayName(callerName, TelecomManager.PRESENTATION_ALLOWED)
                setAudioModeIsVoip(true)
                Log.i(TAG, "Requested Telecom VoIP audio mode for reminder connection")
                setRinging()
            }

            override fun onAnswer() {
                if (answerHandled || connectionEnded) return
                answerHandled = true
                answeredAtMs = System.currentTimeMillis()
                Log.i(TAG, "Reminder answered; scheduling Android TextToSpeech announcement")
                CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "answered")
                setActive()
                mainHandler.postDelayed({ speakReminderWithAndroidTts() }, 1_000L)
            }

            private fun speakReminderWithAndroidTts() {
                if (connectionEnded) return

                val now = java.time.LocalTime.now()
                val minuteOfDay = now.hour * 60 + now.minute
                val greeting = when (minuteOfDay) {
                    in 300..719 -> "Good morning!"
                    in 720..929 -> "Good afternoon!"
                    in 990..1229 -> "Good evening!"
                    else -> ""
                }
                val spokenBody = customSpokenMessage?.takeIf { it.isNotBlank() } ?: title
                val spokenText = (listOf("Hello boss.", greeting, spokenBody))
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                if (spokenText.isBlank()) {
                    Log.e(TAG, "Android TextToSpeech received an empty reminder message")
                    return
                }

                raiseCallVolumeForAnnouncement()
                try {
                    val tts = TextToSpeech(this@ReminderConnectionService) { status ->
                        if (connectionEnded) {
                            reminderTts?.shutdown()
                            reminderTts = null
                            return@TextToSpeech
                        }
                        if (status != TextToSpeech.SUCCESS) {
                            Log.e(TAG, "Android TextToSpeech initialization failed: status=$status")
                            restoreCallVolume()
                            return@TextToSpeech
                        }

                        val engine = reminderTts
                        if (engine == null) {
                            Log.e(TAG, "Android TextToSpeech initialized but engine reference is missing")
                            restoreCallVolume()
                            return@TextToSpeech
                        }

                        try {
                            engine.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
                            val savedVoiceName = prefs.getString("english_voice_name", null)
                            val englishVoices = engine.voices.orEmpty()
                                .filter { it.locale.language == "en" }
                                .sortedWith(
                                    compareByDescending<android.speech.tts.Voice> { hasMaleVoiceHint(it.name) }
                                        .thenByDescending { !it.isNetworkConnectionRequired }
                                        .thenByDescending { it.quality }
                                        .thenByDescending { it.locale.country == "IN" }
                                        .thenBy { it.name }
                                )
                            val selectedVoice = englishVoices.firstOrNull { it.name == savedVoiceName && hasMaleVoiceHint(it.name) }
                                ?: englishVoices.firstOrNull { hasMaleVoiceHint(it.name) }
                                ?: englishVoices.firstOrNull()
                            if (selectedVoice != null) {
                                engine.voice = selectedVoice
                                engine.setLanguage(selectedVoice.locale)
                                Log.i(TAG, "Android TextToSpeech selected voice=${selectedVoice.name}")
                            } else {
                                val languageResult = engine.setLanguage(Locale("en", "IN"))
                                if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                                    languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                                ) {
                                    val fallbackResult = engine.setLanguage(Locale.ENGLISH)
                                    Log.i(TAG, "Android TextToSpeech English fallback language result=$fallbackResult")
                                }
                            }
                            engine.setSpeechRate(0.96f)
                            engine.setPitch(1.0f)
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {
                                    Log.i(TAG, "Android TextToSpeech reminder playback started")
                                }

                                override fun onDone(utteranceId: String?) {
                                    Log.i(TAG, "Android TextToSpeech reminder playback completed")
                                    restoreCallVolume()
                                    reminderTts?.shutdown()
                                    reminderTts = null
                                }

                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    Log.e(TAG, "Android TextToSpeech reminder playback failed")
                                    restoreCallVolume()
                                    reminderTts?.shutdown()
                                    reminderTts = null
                                }

                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    Log.e(TAG, "Android TextToSpeech reminder playback failed: error=$errorCode")
                                    restoreCallVolume()
                                    reminderTts?.shutdown()
                                    reminderTts = null
                                }
                            })

                            val result = engine.speak(
                                spokenText,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "remindo-reminder-${System.currentTimeMillis()}"
                            )
                            if (result == TextToSpeech.ERROR) {
                                Log.e(TAG, "Android TextToSpeech rejected reminder announcement")
                                restoreCallVolume()
                            } else {
                                Log.i(TAG, "Android TextToSpeech reminder announcement queued; textLength=${spokenText.length}")
                            }
                        } catch (error: Exception) {
                            Log.e(TAG, "Android TextToSpeech setup failed", error)
                            restoreCallVolume()
                        }
                    }
                    reminderTts = tts
                } catch (error: Exception) {
                    Log.e(TAG, "Could not create Android TextToSpeech engine", error)
                    restoreCallVolume()
                }
            }

            private fun raiseCallVolumeForAnnouncement() {
                try {
                    if (previousAnnouncementVolume == null) {
                        previousAnnouncementVolume = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
                    }
                    val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, maximum, 0)
                    Log.i(TAG, "Telecom audio mode=${audioManager.mode}; raised call volume to $maximum")
                } catch (error: Exception) {
                    Log.w(TAG, "Could not raise in-call volume; using current phone volume", error)
                }
            }

            private fun restoreCallVolume() {
                val previous = previousAnnouncementVolume ?: return
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, previous, 0)
                    Log.i(TAG, "Restored previous call volume")
                } catch (error: Exception) {
                    Log.w(TAG, "Could not restore previous call volume", error)
                } finally {
                    previousAnnouncementVolume = null
                }
            }

            private fun deleteOneTimeReminderAfterHandling() {
                if (reminderDeleted || oneTimeReminderId.isBlank()) return
                reminderDeleted = true
                ReminderStore.delete(this@ReminderConnectionService, oneTimeReminderId)
                Log.i(TAG, "One-time reminder deleted after call was handled")
            }

            private fun releaseSpeech() {
                connectionEnded = true
                mainHandler.removeCallbacksAndMessages(null)
                reminderTts?.stop()
                reminderTts?.shutdown()
                reminderTts = null
                restoreCallVolume()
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
                    CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "answered", durationSec)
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
                    CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "answered", durationSec)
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
