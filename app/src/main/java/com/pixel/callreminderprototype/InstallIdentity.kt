package com.pixel.callreminderprototype

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Privacy-preserving identity for one Remindo installation.
 *
 * This is deliberately an app-generated installation ID, not IMEI, serial,
 * advertising ID, or Android ID. It stays inside app-private no-backup storage
 * and is never transmitted anywhere.
 *
 * Android gives every installed app a private sandbox. A fresh install on a
 * different phone therefore receives a new ID and empty local data. Updating
 * Remindo on the same phone keeps its ID and user data.
 */
object InstallIdentity {
    private const val FILE_NAME = "remindo-install.json"
    private val lock = Any()

    data class Info(
        val installationId: String,
        val firstInstalledAt: Long,
        val appVersion: String,
        val isFirstLaunch: Boolean
    )

    fun initialize(context: Context): Info = synchronized(lock) {
        val appContext = context.applicationContext
        val identityFile = AtomicFile(File(appContext.noBackupFilesDir, FILE_NAME))
        val existing = read(identityFile)

        if (existing != null) {
            val id = existing.optString("installationId")
            val firstInstalledAt = existing.optLong("firstInstalledAt", 0L)
            if (id.isNotBlank() && firstInstalledAt > 0L) {
                val updated = JSONObject(existing.toString())
                    .put("lastOpenedAt", System.currentTimeMillis())
                    .put("appVersion", versionName(appContext))
                write(identityFile, updated)
                return@synchronized Info(
                    installationId = id,
                    firstInstalledAt = firstInstalledAt,
                    appVersion = versionName(appContext),
                    isFirstLaunch = false
                )
            }
        }

        // No identity file means this app sandbox is new (new phone or fresh install).
        val now = System.currentTimeMillis()
        val created = JSONObject()
            .put("installationId", UUID.randomUUID().toString())
            .put("firstInstalledAt", now)
            .put("lastOpenedAt", now)
            .put("appVersion", versionName(appContext))
            .put("platform", "android")
        write(identityFile, created)
        Info(
            installationId = created.getString("installationId"),
            firstInstalledAt = now,
            appVersion = versionName(appContext),
            isFirstLaunch = true
        )
    }

    fun get(context: Context): Info = synchronized(lock) {
        val appContext = context.applicationContext
        val file = AtomicFile(File(appContext.noBackupFilesDir, FILE_NAME))
        val saved = read(file) ?: return@synchronized initialize(appContext)
        Info(
            installationId = saved.optString("installationId"),
            firstInstalledAt = saved.optLong("firstInstalledAt", 0L),
            appVersion = versionName(appContext),
            isFirstLaunch = false
        )
    }

    private fun read(file: AtomicFile): JSONObject? {
        if (!file.baseFile.exists()) return null
        return try {
            file.openRead().bufferedReader(StandardCharsets.UTF_8).use {
                JSONObject(it.readText())
            }
        } catch (error: Exception) {
            // Do not silently mint a different ID when an existing identity is unreadable.
            throw IllegalStateException("Remindo installation identity could not be read", error)
        }
    }

    private fun write(file: AtomicFile, value: JSONObject) {
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(value.toString().toByteArray(StandardCharsets.UTF_8))
            stream.fd.sync()
            file.finishWrite(stream)
            stream = null
        } catch (error: Exception) {
            if (stream != null) file.failWrite(stream)
            throw IllegalStateException("Remindo installation identity could not be saved", error)
        }
    }

    @Suppress("DEPRECATION")
    private fun versionName(context: Context): String {
        return try {
            val info: PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
    }
}
