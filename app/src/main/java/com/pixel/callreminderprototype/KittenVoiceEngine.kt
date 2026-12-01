package com.pixel.callreminderprototype

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKittenModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * On-device English neural TTS.
 *
 * The model is downloaded once into app-private storage. Synthesis never
 * contacts a server; only the initial model download requires connectivity.
 */
object KittenVoiceEngine {
    private const val TAG = "RemindoKittenTTS"
    private const val MODEL_FOLDER = "kitten-nano-en-v0_8-int8"
    private const val MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kitten-nano-en-v0_8-int8.tar.bz2"

    private val executor = Executors.newSingleThreadExecutor()
    private val requestIds = AtomicLong(0L)
    private val synthesisLock = Any()

    @Volatile private var cachedTts: OfflineTts? = null
    @Volatile private var activeTrack: AudioTrack? = null

    fun isModelReady(context: Context): Boolean {
        val dir = modelDirectory(context)
        return File(dir, "model.int8.onnx").length() > 10_000_000L &&
            File(dir, "voices.bin").length() > 1_000L &&
            File(dir, "tokens.txt").length() > 100L &&
            File(dir, "espeak-ng-data").isDirectory &&
            File(dir, "espeak-ng-data").list()?.isNotEmpty() == true
    }

    fun download(
        context: Context,
        onProgress: (Int) -> Unit,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appContext = context.applicationContext
        if (isModelReady(appContext)) {
            onComplete()
            return
        }

        executor.execute {
            try {
                downloadAndInstall(appContext, onProgress)
                onComplete()
            } catch (error: Exception) {
                Log.e(TAG, "English voice model download failed", error)
                onError(error.message ?: "Could not download the English voice model")
            }
        }
    }

    private fun downloadAndInstall(context: Context, onProgress: (Int) -> Unit) {
        val archive = File(context.cacheDir, "$MODEL_FOLDER.tar.bz2")
        archive.parentFile?.mkdirs()

        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Remindo-Android")
            instanceFollowRedirects = true
        }

        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IOException("Voice download returned HTTP ${connection.responseCode}")
            }
            val totalBytes = connection.contentLengthLong
            connection.inputStream.use { input ->
                FileOutputStream(archive).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (totalBytes > 0L) {
                            onProgress(((downloaded * 75L) / totalBytes).toInt().coerceIn(0, 75))
                        }
                    }
                    output.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
        }

        if (archive.length() < 1_000_000L) {
            archive.delete()
            throw IOException("The downloaded voice package is incomplete")
        }

        val target = modelDirectory(context)
        target.mkdirs()
        onProgress(80)
        onProgress(80)
        extractModelArchive(archive, target)
        onProgress(99)
        archive.delete()

        if (!isModelReady(context)) {
            throw IOException("The voice package was extracted, but required model files are missing")
        }
        onProgress(100)
    }

    private fun extractModelArchive(archive: File, target: File) {
        val canonicalRoot = target.canonicalFile
        var extractedBytes = 0L
        TarArchiveInputStream(
            BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive)))
        ).use { tar ->
            while (true) {
                val entry = tar.nextTarEntry ?: break
                val entryName = entry.name.replace('\\', '/')
                val prefix = "$MODEL_FOLDER/"
                if (!entryName.startsWith(prefix)) continue

                val relativePath = entryName.removePrefix(prefix)
                if (relativePath.isBlank() || relativePath.split('/').any { it == ".." }) continue

                val output = File(target, relativePath)
                val canonicalOutput = output.canonicalFile
                if (canonicalOutput != canonicalRoot &&
                    !canonicalOutput.path.startsWith(canonicalRoot.path + File.separator)
                ) {
                    throw IOException("Unsafe path in voice package")
                }

                if (entry.isDirectory) {
                    output.mkdirs()
                } else if (entry.isFile) {
                    output.parentFile?.mkdirs()
                    FileOutputStream(output).use { fileOutput ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = tar.read(buffer)
                            if (count < 0) break
                            fileOutput.write(buffer, 0, count)
                            extractedBytes += count
                            if (extractedBytes > 500L * 1024L * 1024L) {
                                throw IOException("Voice package is unexpectedly large")
                            }
                        }
                        fileOutput.fd.sync()
                    }
                }
            }
        }
    }

    private fun modelDirectory(context: Context): File =
        File(File(context.filesDir, "speech-models"), MODEL_FOLDER)

    private fun getTts(context: Context): OfflineTts {
        cachedTts?.let { return it }
        synchronized(synthesisLock) {
            cachedTts?.let { return it }
            val dir = modelDirectory(context)
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kitten = OfflineTtsKittenModelConfig(
                        model = File(dir, "model.int8.onnx").absolutePath,
                        voices = File(dir, "voices.bin").absolutePath,
                        tokens = File(dir, "tokens.txt").absolutePath,
                        dataDir = File(dir, "espeak-ng-data").absolutePath
                    ),
                    numThreads = 2,
                    debug = false
                )
            )
            return OfflineTts(config = config).also { cachedTts = it }
        }
    }

    /**
     * Male speaker IDs in this model are 0, 2, 4 and 6.
     * The callback functions are invoked on the synthesis worker thread.
     */
    fun speak(
        context: Context,
        text: String,
        speakerId: Int,
        speed: Float = 1.0f,
        usage: Int = AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY,
        onStart: () -> Unit = {},
        onComplete: () -> Unit = {},
        onError: (String) -> Unit = {}
    ): Boolean {
        if (!isModelReady(context)) return false
        val cleanText = text.trim().take(4000)
        if (cleanText.isBlank()) return false

        val requestId = requestIds.incrementAndGet()
        executor.execute {
            try {
                val audio = getTts(context.applicationContext).generate(
                    cleanText,
                    speakerId.coerceIn(0, 6).let { if (it % 2 == 0) it else it - 1 },
                    speed.coerceIn(0.8f, 1.2f)
                )
                if (requestIds.get() != requestId) return@execute
                playAudio(context.applicationContext, audio.samples, audio.sampleRate, usage, requestId, onStart)
                if (requestIds.get() == requestId) onComplete()
            } catch (error: Exception) {
                Log.e(TAG, "Speech synthesis failed", error)
                if (requestIds.get() == requestId) onError(error.message ?: "Speech synthesis failed")
            }
        }
        return true
    }

    private fun playAudio(
        context: Context,
        samples: FloatArray,
        sampleRate: Int,
        usage: Int,
        requestId: Long,
        onStart: () -> Unit
    ) {
        if (samples.isEmpty()) throw IOException("The voice model returned empty audio")
        val pcm = ShortArray(samples.size) { index ->
            (samples[index].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuffer, 32 * 1024))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val speaker = context.getSystemService(AudioManager::class.java)
            .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        if (speaker != null) {
            val routed = track.setPreferredDevice(speaker)
            Log.i(TAG, "Requested explicit built-in speaker output for reminder audio; accepted=$routed")
        } else {
            Log.w(TAG, "No built-in speaker output device found for reminder audio")
        }

        activeTrack = track
        try {
            track.setVolume(1.0f)
            track.play()
            onStart()
            var offset = 0
            while (offset < pcm.size && requestIds.get() == requestId) {
                val chunkSize = minOf(4096, pcm.size - offset)
                val written = track.write(pcm, offset, chunkSize, AudioTrack.WRITE_BLOCKING)
                if (written < 0) throw IOException("Audio playback failed ($written)")
                if (written == 0) throw IOException("Audio output stopped unexpectedly")
                offset += written
            }
            while (requestIds.get() == requestId &&
                track.playbackHeadPosition < pcm.size
            ) {
                SystemClock.sleep(20L)
            }
        } finally {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            } catch (_: Exception) {}
            track.release()
            if (activeTrack === track) activeTrack = null
        }
    }

    fun stop() {
        requestIds.incrementAndGet()
        val track = activeTrack
        activeTrack = null
        try {
            track?.pause()
            track?.flush()
            track?.stop()
        } catch (_: Exception) {
            // The synthesis worker owns final release after its write loop exits.
        }
    }
}
