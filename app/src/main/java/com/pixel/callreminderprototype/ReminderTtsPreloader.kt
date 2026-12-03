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
                compareByDescending<android.speech.tts.Voice> { isMaleEnglishVoice(it) }
                    .thenByDescending { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenByDescending { it.locale.country == "IN" }
                    .thenBy { it.name }
            )
        val selectedMaleVoice = englishVoices.firstOrNull { isMaleEnglishVoice(it) }

        // Set the language first. Some TTS engines reset their selected voice
        // when setLanguage() is called, so apply the chosen voice afterwards.
        val requestedLocale = selectedMaleVoice?.locale ?: Locale("en", "IN")
        var languageResult = tts.setLanguage(requestedLocale)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            languageResult = tts.setLanguage(Locale.ENGLISH)
        }

        if (selectedMaleVoice != null) {
            tts.voice = selectedMaleVoice
            tts.setPitch(1.0f)
            Log.i(TAG, "Selected actual male English voice: name=${selectedMaleVoice.name}, locale=${selectedMaleVoice.locale}, quality=${selectedMaleVoice.quality}, network=${selectedMaleVoice.isNetworkConnectionRequired}")
        } else {
            // Android does not expose reliable voice-gender metadata on every
            // TTS engine. Do not label a pitch-shifted default voice as male.
            tts.setPitch(0.88f)
            Log.e(TAG, "NO MALE ENGLISH VOICE FOUND. Available English voices: ${englishVoices.joinToString { "${it.name} [${it.locale}, features=${it.features}]" }}")
        }
        tts.setSpeechRate(0.96f)

        val readyCallbacks: List<(TextToSpeech) -> Unit>
        synchronized(this) {
            ready = true
            initializing = false
            readyCallbacks = callbacks.toList()
            callbacks.clear()
        }
        Log.i(TAG, "Shared Android TTS engine is ready; maleVoiceSelected=${selectedMaleVoice != null}")
        readyCallbacks.forEach { callback ->
            try { callback(tts) } catch (error: Exception) {
                Log.e(TAG, "TTS ready callback failed", error)
            }
        }
    }

    private fun isMaleEnglishVoice(voice: android.speech.tts.Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val features = voice.features.orEmpty().joinToString(" ").lowercase(Locale.ROOT)
        val explicitMaleName = Regex("(^|[^a-z])(male|masculine|man|david|mark|james|daniel|guy|alex|tom|matthew)([^a-z]|$)")
            .containsMatchIn(name)
        val explicitMaleFeature = Regex("(^|[^a-z])(male|masculine)([^a-z]|$)")
            .containsMatchIn(features)
        val explicitlyFemale = Regex("(^|[^a-z])(female|feminine|woman)([^a-z]|$)")
            .containsMatchIn(name) || Regex("(^|[^a-z])(female|feminine)([^a-z]|$)")
            .containsMatchIn(features)
        return !explicitlyFemale && (explicitMaleName || explicitMaleFeature)
    }
}
