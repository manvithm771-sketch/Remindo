package com.pixel.callreminderprototype

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Crash-safe, encrypted storage for app-owned JSON documents.
 *
 * Files remain in the app-private internal storage sandbox. New writes use
 * AES-256-GCM with a non-exportable Android Keystore key. Existing plaintext
 * JSON files are encrypted in place on their first successful read.
 *
 * Authentication/decryption errors are surfaced and never treated as empty
 * documents, preventing an unreadable file from being silently overwritten.
 */
object DurableJsonStore {
    private const val KEY_ALIAS = "remindo.local-storage.aes256.v1"
    private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH_BYTES = 12
    private const val MAX_DOCUMENT_BYTES = 4 * 1024 * 1024
    private val MAGIC = "RMDENC01".toByteArray(StandardCharsets.US_ASCII)
    private val lock = Any()

    private fun atomicFile(context: Context, name: String): AtomicFile {
        require(name.matches(Regex("^[a-z0-9_-]{1,64}$"))) { "Invalid local document name" }
        val directory = File(context.applicationContext.filesDir, "remindo-data")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Unable to create local data directory")
        }
        return AtomicFile(File(directory, "$name.json"))
    }

    fun exists(context: Context, name: String): Boolean = synchronized(lock) {
        atomicFile(context, name).baseFile.exists()
    }

    fun read(context: Context, name: String, fallback: String = "[]"): String = synchronized(lock) {
        val file = atomicFile(context, name)
        if (!file.baseFile.exists()) return@synchronized fallback

        val stored = try {
            file.openRead().use { input -> input.readBytes() }
        } catch (error: Exception) {
            throw IllegalStateException("Unable to read local $name data", error)
        }
        require(stored.size <= MAX_DOCUMENT_BYTES + 128) {
            "Local $name data exceeds the storage limit"
        }

        if (stored.startsWith(MAGIC)) {
            decrypt(stored, name)
        } else {
            // One-time migration from the previous plaintext JSON document format.
            val legacy = String(stored, StandardCharsets.UTF_8)
            require(legacy.toByteArray(StandardCharsets.UTF_8).size <= MAX_DOCUMENT_BYTES) {
                "Legacy local $name data exceeds the migration limit; original file was preserved"
            }
            val first = legacy.trimStart().firstOrNull()
            require(legacy.isBlank() || first == '{' || first == '[') {
                "Unrecognized local $name data format; original file was preserved"
            }
            if (first == '{') JSONObject(legacy) else if (first == '[') JSONArray(legacy)
            writeLocked(context, file, legacy, name)
            legacy
        }
    }

    fun write(context: Context, name: String, value: String) = synchronized(lock) {
        require(value.toByteArray(StandardCharsets.UTF_8).size <= MAX_DOCUMENT_BYTES) {
            "Local $name data exceeds the storage limit"
        }
        val file = atomicFile(context, name)
        if (file.baseFile.exists()) {
            val existing = file.openRead().use { input -> input.readBytes() }
            require(existing.size <= MAX_DOCUMENT_BYTES + 128) {
                "Existing local $name data exceeds the storage limit"
            }
            // Never overwrite an encrypted document whose key is missing or whose
            // authentication tag fails. This prevents accidental data destruction.
            if (existing.startsWith(MAGIC)) decrypt(existing, name)
        }
        writeLocked(context, file, value, name)
    }

    private fun writeLocked(context: Context, file: AtomicFile, value: String, name: String) {
        val plaintext = value.toByteArray(StandardCharsets.UTF_8)
        val encrypted = encrypt(context, plaintext, name)
        var output: java.io.FileOutputStream? = null
        try {
            output = file.startWrite()
            output.write(encrypted)
            output.fd.sync()
            file.finishWrite(output)
            output = null
        } catch (error: Exception) {
            if (output != null) file.failWrite(output)
            throw IllegalStateException("Unable to save encrypted local $name data", error)
        }
    }

    private fun encrypt(context: Context, plaintext: ByteArray, name: String): ByteArray {
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(context))
        cipher.updateAAD(name.toByteArray(StandardCharsets.UTF_8))
        val iv = cipher.iv
        require(iv.size == IV_LENGTH_BYTES) { "Unexpected AES-GCM IV length" }
        val ciphertext = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(MAGIC.size + 1 + iv.size + ciphertext.size)
            .put(MAGIC)
            .put(iv.size.toByte())
            .put(iv)
            .put(ciphertext)
            .array()
    }

    private fun decrypt(stored: ByteArray, name: String): String {
        try {
            require(stored.size >= MAGIC.size + 1 + IV_LENGTH_BYTES + 16) {
                "Encrypted local $name data is incomplete"
            }
            val buffer = ByteBuffer.wrap(stored)
            val header = ByteArray(MAGIC.size)
            buffer.get(header)
            require(header.contentEquals(MAGIC)) { "Invalid encrypted local data header" }
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength == IV_LENGTH_BYTES && buffer.remaining() >= 16) {
                "Invalid encrypted local $name data"
            }
            val iv = ByteArray(ivLength)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)

            val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getExistingKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(name.toByteArray(StandardCharsets.UTF_8))
            val plaintext = cipher.doFinal(ciphertext)
            require(plaintext.size <= MAX_DOCUMENT_BYTES) {
                "Decrypted local $name data exceeds the storage limit"
            }
            return String(plaintext, StandardCharsets.UTF_8)
        } catch (error: Exception) {
            throw IllegalStateException(
                "Cannot authenticate or decrypt local $name data. The stored file has been preserved.",
                error
            )
        }
    }

    private fun getExistingKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            ?: throw IllegalStateException("The local encryption key is unavailable")
    }

    private fun getOrCreateKey(context: Context): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        // Do not mint a replacement key if encrypted documents already exist:
        // doing so would permanently orphan every document encrypted by the old key.
        val dataDirectory = File(context.applicationContext.filesDir, "remindo-data")
        val encryptedDocumentExists = dataDirectory.listFiles()?.any { candidate ->
            candidate.isFile && candidate.name.endsWith(".json") &&
                candidate.inputStream().use { input ->
                    val header = ByteArray(MAGIC.size)
                    val count = input.read(header)
                    count == MAGIC.size && header.contentEquals(MAGIC)
                }
        } == true
        check(!encryptedDocumentExists) {
            "Remindo's local encryption key is missing; refusing to replace it because encrypted user data exists"
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        for (index in prefix.indices) {
            if (this[index] != prefix[index]) return false
        }
        return true
    }
}
