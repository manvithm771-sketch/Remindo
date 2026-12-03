package com.pixel.callreminderprototype

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.Locale

/**
 * Keeps one application-scoped Android TTS engine warm before a reminder call.
 * The alarm receiver starts preparation before asking Telecom to show the call.
 */
object ReminderTtsPreloader {
    private const val TAG = "ReminderTtsPreloader"
    @Volatile private var engine: TextToSpeech? = null
    @Volatile private var ready = false
    private var initializing = false
    private val callbacks = mutableListOf<(TextToSpeech) -> Unit>()

    fun prepare(context: Context, onReady: ((TextToSpeech) -> Unit)? = null) {
        var existing: TextToSpeech? = null
        var shouldInitialize = false
        synchronized(this) {
            if (ready) {
                existing = engine
            } else {
                if (onReady != null) callbacks.add(onReady)
                if (!initializing) {
                    initializing = true
                    shouldInitialize = true
                }
            }
        }
        if (existing != null) {
            onReady?.invoke(existing!!)
            return
        }
        if (!shouldInitialize) return

        try {
            val created = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    Log.e(TAG, "Android TTS initialization failed: status=$status")
                    synchronized(this) {
                        initializing = false
                        callbacks.clear()
                    }
                    return@TextToSpeech
                }
                try {
                    Handler(Looper.getMainLooper()).post { createdEngineSetup() }
                } catch (error: Exception) {
                    Log.e(TAG, "Android TTS warm-up configuration failed", error)
                    synchronized(this) {
                        initializing = false
                        callbacks.clear()
                    }
                }
            }
            synchronized(this) {
                engine = created
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not create Android TTS engine", error)
            synchronized(this) {
                initializing = false
                callbacks.clear()
            }
        }
    }

    // Called after the asynchronous engine constructor has assigned engine.
    private fun createdEngineSetup() {
        val tts = engine ?: return
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        val englishVoices = tts.voices.orEmpty()
            .filter { it.locale.language == "en" }
            .sortedWith(
                compareByDescending<android.speech.tts.Voice> { hasMaleVoiceHint(it.name) }
                    .thenByDescending { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenByDescending { it.locale.country == "IN" }
                    .thenBy { it.name }
            )
        val selectedVoice = englishVoices.firstOrNull { hasMaleVoiceHint(it.name) }
        if (selectedVoice != null) {
            tts.voice = selectedVoice
            tts.setLanguage(selectedVoice.locale)
            Log.i(TAG, "Selected installed English male voice: ${selectedVoice.name}")
        } else {
            val languageResult = tts.setLanguage(Locale("en", "IN"))
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                tts.setLanguage(Locale.ENGLISH)
            }
            tts.setPitch(0.88f)
            Log.w(TAG, "No identifiable English male voice installed; using lower-pitch system fallback")
        }
        tts.setSpeechRate(0.96f)
        if (selectedVoice != null) tts.setPitch(1.0f)

        val readyCallbacks: List<(TextToSpeech) -> Unit>
        synchronized(this) {
            ready = true
            initializing = false
            readyCallbacks = callbacks.toList()
            callbacks.clear()
        }
        Log.i(TAG, "Shared Android TTS engine is ready")
        readyCallbacks.forEach { callback ->
            try { callback(tts) } catch (error: Exception) {
                Log.e(TAG, "TTS ready callback failed", error)
            }
        }
    }

    private fun hasMaleVoiceHint(name: String): Boolean {
        val normalized = name.lowercase(Locale.ROOT)
        return listOf("male", "masculine", "david", "mark", "james", "daniel", "guy", "alex", "tom", "matthew")
            .any { token -> normalized.contains(token) }
    }
}
