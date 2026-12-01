package com.pixel.callreminderprototype

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.os.Build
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
            private var oneSecondAfterAnswer = false
            private var connectionEnded = false
            private var answeredAtMs = 0L
            private var answerHandled = false
            private var reminderDeleted = false
            private val audioManager = getSystemService(AudioManager::class.java)
            // Telecom owns call audio mode; preserve only the volume changed for speech.
            private var previousAnnouncementVolume: Int? = null
            private var previousCommunicationDevice: AudioDeviceInfo? = null
            private var previousSpeakerphoneOn: Boolean? = null
            private var communicationRouteChanged = false
            private var fallbackTts: TextToSpeech? = null
            private var fallbackStarted = false

            init {
                // Deliberately do not set a telephone-number address.
                // The system call UI receives only the reminder display name.
                setCallerDisplayName(title, TelecomManager.PRESENTATION_ALLOWED)
                // Tell Telecom this is an app-generated VoIP-style call so it
                // configures MODE_IN_COMMUNICATION for voice playback.
                setAudioModeIsVoip(true)
                Log.i(TAG, "Requested Telecom VoIP audio mode for reminder connection")
                setRinging()


            }

            override fun onAnswer() {
                handleAnsweredCall()
            }

            private fun handleAnsweredCall() {
                if (answerHandled || connectionEnded) return
                answerHandled = true
                Log.i(TAG, "Reminder answered; Telecom VoIP audio mode=${getAudioModeIsVoip()}; announcement scheduled after 1 second")
                answeredAtMs = System.currentTimeMillis()
                CallHistoryStore.updateStatus(this@ReminderConnectionService, historyId, "answered")
                setActive()
                mainHandler.postDelayed({
                    oneSecondAfterAnswer = true
                    speakIfReady()
                }, 1_000L)
            }

            private fun speakIfReady() {
                if (connectionEnded || !oneSecondAfterAnswer) return

                val now = java.time.LocalTime.now()
                val minuteOfDay = now.hour * 60 + now.minute
                val greeting = when (minuteOfDay) {
                    in 300..719 -> "Good morning."       // 5:00 AM–11:59 AM
                    in 720..929 -> "Good afternoon."     // 12:00 PM–3:29 PM
                    in 990..1229 -> "Good evening."      // 4:30 PM–8:29 PM
                    else -> ""                           // No greeting at other times
                }
                val spokenBody = customSpokenMessage?.takeIf { it.isNotBlank() } ?: title
                val greetingParts = if (greeting.isNotBlank()) {
                    listOf("Hello boss.", greeting)
                } else {
                    emptyList()
                }
                val spokenText = (greetingParts + spokenBody)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")

                if (KittenVoiceEngine.isModelReady(this@ReminderConnectionService)) {
                    Log.i(TAG, "Voice model ready; starting announcement")
                    speakNeuralAnnouncement(spokenText)
                } else {
                    Log.w(TAG, "Voice model is not ready at answer time; downloading before announcement")
                    KittenVoiceEngine.download(
                        this@ReminderConnectionService,
                        onProgress = {},
                        onComplete = { speakNeuralAnnouncement(spokenText) },
                        onError = { error ->
                            Log.e(TAG, "Unable to prepare neural voice; switching to Android speech: $error")
                            speakSystemFallback(spokenText)
                        }
                    )
                }
            }

            private fun speakNeuralAnnouncement(spokenText: String) {
                if (connectionEnded) return
                forceAnnouncementToSpeaker()
                raiseCallVolumeForAnnouncement()
                val sid = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
                    .getInt("kitten_voice_sid", 0)
                val accepted = KittenVoiceEngine.speak(
                    this@ReminderConnectionService,
                    spokenText,
                    sid,
                    speed = 0.96f,
                    // Use the voice-communication route so Android sends speech
                    // through the answered call's earpiece/speaker path.
                    usage = AudioAttributes.USAGE_VOICE_COMMUNICATION,
                    onStart = {
                        Log.i(TAG, "Male neural announcement audio playback started")
                    },
                    onComplete = {
                        Log.i(TAG, "Male neural announcement audio playback completed")
                        // Do not leave the user's accessibility volume changed
                        // while the answered reminder call remains on screen.
                        restoreCallVolume()
                        restoreCommunicationRoute()
                    },
                    onError = { error ->
                        Log.e(TAG, "Neural voice synthesis/playback failed; switching to Android speech: $error")
                        speakSystemFallback(spokenText)
                    }
                )
                if (accepted) {
                    Log.i(TAG, "Queued offline Kitten neural English announcement; speaker=$sid")
                } else {
                    Log.e(TAG, "Neural voice engine rejected announcement; switching to Android speech")
                    speakSystemFallback(spokenText)
                }
            }

            private fun speakSystemFallback(spokenText: String) {
                if (connectionEnded || fallbackStarted || spokenText.isBlank()) return
                fallbackStarted = true
                forceAnnouncementToSpeaker()
                raiseCallVolumeForAnnouncement()
                try {
                    val tts = TextToSpeech(this@ReminderConnectionService) { status ->
                        if (connectionEnded) {
                            fallbackTts?.shutdown()
                            fallbackTts = null
                            return@TextToSpeech
                        }
                        if (status != TextToSpeech.SUCCESS) {
                            Log.e(TAG, "Android fallback speech engine initialization failed: $status")
                            restoreCallVolume()
                            restoreCommunicationRoute()
                            return@TextToSpeech
                        }
                        val engine = fallbackTts ?: return@TextToSpeech
                        try {
                            engine.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            engine.setSpeechRate(0.96f)
                            engine.setPitch(0.92f)
                            val voices = engine.voices.orEmpty().filter { it.locale.language == "en" }
                            val maleVoice = voices.firstOrNull { voice ->
                                val name = voice.name.lowercase(Locale.ROOT)
                                listOf("male", "masculine", "david", "mark", "james", "daniel", "guy", "alex", "tom", "matthew")
                                    .any { name.contains(it) }
                            }
                            val selectedVoice = maleVoice
                                ?: voices.firstOrNull { it.locale.country == "IN" }
                                ?: voices.firstOrNull()
                            if (selectedVoice != null) engine.voice = selectedVoice
                            val languageResult = engine.setLanguage(Locale("en", "IN"))
                            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                            ) engine.setLanguage(Locale.ENGLISH)
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {
                                    Log.i(TAG, "Android fallback reminder speech playback started")
                                }
                                override fun onDone(utteranceId: String?) {
                                    Log.i(TAG, "Android fallback reminder speech playback completed")
                                    restoreCallVolume()
                                    restoreCommunicationRoute()
                                    fallbackTts?.shutdown()
                                    fallbackTts = null
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    Log.e(TAG, "Android fallback reminder speech playback failed")
                                    restoreCallVolume()
                                    restoreCommunicationRoute()
                                    fallbackTts?.shutdown()
                                    fallbackTts = null
                                }
                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    Log.e(TAG, "Android fallback reminder speech playback failed: $errorCode")
                                    restoreCallVolume()
                                    restoreCommunicationRoute()
                                    fallbackTts?.shutdown()
                                    fallbackTts = null
                                }
                            })
                            val result = engine.speak(
                                spokenText,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "remindo-reminder-" + System.currentTimeMillis()
                            )
                            if (result == TextToSpeech.ERROR) {
                                Log.e(TAG, "Android fallback engine rejected reminder speech")
                                restoreCallVolume()
                                restoreCommunicationRoute()
                            } else {
                                Log.i(TAG, "Android fallback reminder announcement queued; audio usage=VOICE_COMMUNICATION; call volume stream=VOICE_CALL")
                            }
                        } catch (error: Exception) {
                            Log.e(TAG, "Android fallback reminder speech setup failed", error)
                            restoreCallVolume()
                            restoreCommunicationRoute()
                        }
                    }
                    fallbackTts = tts
                } catch (error: Exception) {
                    Log.e(TAG, "Could not create Android fallback speech engine", error)
                    restoreCallVolume()
                    restoreCommunicationRoute()
                }
            }

            private fun deleteOneTimeReminderAfterHandling() {
                if (reminderDeleted || oneTimeReminderId.isBlank()) return
                reminderDeleted = true
                ReminderStore.delete(this@ReminderConnectionService, oneTimeReminderId)
                Log.i(TAG, "One-time reminder deleted after call was handled: $oneTimeReminderId")
            }

            /** Route this locally generated reminder announcement to the phone speaker. */
            private fun forceAnnouncementToSpeaker() {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        previousCommunicationDevice = audioManager.communicationDevice
                        val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        if (speaker != null) {
                            communicationRouteChanged = audioManager.setCommunicationDevice(speaker)
                            Log.i(TAG, "Requested built-in speaker communication route; accepted=$communicationRouteChanged")
                        } else {
                            Log.w(TAG, "Built-in speaker is not available as a communication device")
                        }
                    } else {
                        previousSpeakerphoneOn = audioManager.isSpeakerphoneOn
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = true
                        communicationRouteChanged = true
                        Log.i(TAG, "Enabled legacy speakerphone route for reminder announcement")
                    }
                } catch (error: Exception) {
                    Log.e(TAG, "Could not route reminder announcement to speaker", error)
                }
            }

            private fun restoreCommunicationRoute() {
                if (!communicationRouteChanged) return
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val previous = previousCommunicationDevice
                        if (previous != null) {
                            audioManager.setCommunicationDevice(previous)
                        } else {
                            audioManager.clearCommunicationDevice()
                        }
                        previousCommunicationDevice = null
                    } else {
                        previousSpeakerphoneOn?.let {
                            @Suppress("DEPRECATION")
                            audioManager.isSpeakerphoneOn = it
                        }
                        previousSpeakerphoneOn = null
                    }
                    Log.i(TAG, "Restored communication audio route")
                } catch (error: Exception) {
                    Log.w(TAG, "Could not restore communication audio route", error)
                } finally {
                    communicationRouteChanged = false
                }
            }

            private fun raiseCallVolumeForAnnouncement() {
                try {
                    if (previousAnnouncementVolume == null) {
                        previousAnnouncementVolume =
                            audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
                    }
                    val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, maximum, 0)
                    Log.i(
                        TAG,
                        "Telecom audio mode=${audioManager.mode}; raised call volume to $maximum for reminder announcement"
                    )
                } catch (error: Exception) {
                    Log.w(TAG, "Could not raise in-call volume; using current phone volume", error)
                }
            }

            private fun restoreCallVolume() {
                val previous = previousAnnouncementVolume
                if (previous != null) {
                    try {
                        audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, previous, 0)
                        Log.i(TAG, "Restored previous call volume")
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not restore previous call volume", error)
                    } finally {
                        previousAnnouncementVolume = null
                    }
                }
            }

            private fun releaseSpeech() {
                connectionEnded = true
                KittenVoiceEngine.stop()
                fallbackTts?.stop()
                fallbackTts?.shutdown()
                fallbackTts = null
                restoreCallVolume()
                restoreCommunicationRoute()
                mainHandler.removeCallbacksAndMessages(null)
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
