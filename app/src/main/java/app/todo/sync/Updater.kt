package com.bido.todo.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** The build published on the laptop. */
data class UpdateInfo(val versionCode: Long, val versionName: String)

sealed interface UpdateCheck {
    data class Available(val info: UpdateInfo) : UpdateCheck
    data class UpToDate(val installed: String) : UpdateCheck
    data class Failed(val message: String) : UpdateCheck
}

/**
 * Updates the app from the laptop when you ask, as the Budget app does: "Check for update" in Settings, and a check every
 * time the app opens, which shows an "Update available" card on the main screen. The published APK has the same package
 * name and signing key and a higher versionCode, so Android installs it over the current app and keeps every task.
 * (Updates BaseCamp pushes with "Update phone" arrive with a sync instead; see [SelfUpdater].)
 */
object Updater {
    private const val FILE = "updates/app.apk"

    fun installedVersion(context: Context): Pair<Long, String> = SelfUpdater.installed(context)

    /** Unless [force], a laptop that just did not answer is not searched for again straight away. */
    suspend fun check(context: Context, force: Boolean = true): UpdateCheck = withContext(Dispatchers.IO) {
        val s = SyncPrefs.load(context)
        if (!s.enabled || !s.configured) return@withContext UpdateCheck.Failed("Set up laptop sync first")
        val (installedCode, installedName) = installedVersion(context)
        try {
            val address = LaptopSync.reach(context, force) ?: return@withContext UpdateCheck.Failed("Laptop not reachable on this network")
            val signed = LaptopSync.open(address, s.code, "/api/todo/app/version")
            val conn = signed.conn
            try {
                when (val status = conn.responseCode) {
                    200 -> if (!signed.fromLaptop()) UpdateCheck.Failed("That address is not BaseCamp with this code") else {
                        val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        val code = o.getLong("versionCode")
                        val name = o.optString("versionName", code.toString())
                        if (code > installedCode) UpdateCheck.Available(UpdateInfo(code, name))
                        else UpdateCheck.UpToDate("$installedName (build $installedCode)")
                    }
                    404 -> UpdateCheck.Failed("No update published on the laptop yet")
                    401 -> UpdateCheck.Failed(signed.refusal().removeSuffix("."))
                    else -> UpdateCheck.Failed("The laptop answered with error $status")
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: LaptopRefused) {
            UpdateCheck.Failed(e.message ?: "Update check failed")
        } catch (e: Exception) {
            UpdateCheck.Failed("Update check failed")
        }
    }

    /** Whether Android lets this app start an install. If not, the user must allow it once in system settings. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Downloads the published APK and hands it to Android's installer. Returns an error message, or null on success. */
    suspend fun downloadAndInstall(context: Context): String? = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, FILE)
        try {
            SelfUpdater.download(context, file)
        } catch (e: IOException) {
            return@withContext e.message ?: "Download failed"
        } catch (e: Exception) {
            return@withContext "Download failed"
        }
        try {
            SelfUpdater.install(context, file)
            null
        } catch (e: Exception) {
            "Install failed: " + (e.message ?: e.javaClass.simpleName)
        }
    }
}
