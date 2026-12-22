package app.todo.sync

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.todo.BuildConfig
import app.todo.MainActivity
import app.todo.notify.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * A build that is available. From GitHub [versionCode] is 0 (releases carry only a version name) and [apkUrl], [notes],
 * [htmlUrl] and [apkSize] are set; from the laptop only the version is known.
 */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String = "",
    val htmlUrl: String = "",
    val apkUrl: String? = null,
    val apkSize: Long = 0,
)

sealed interface UpdateCheck {
    data class Available(val info: UpdateInfo) : UpdateCheck
    data class UpToDate(val installed: String) : UpdateCheck
    data class Failed(val message: String) : UpdateCheck
}

/**
 * Updates the app. The default source is the latest release on GitHub ([BuildConfig.UPDATE_REPO]); the BaseCamp laptop
 * is an optional second source. Either way the APK has the same package name and signing key, so Android installs it
 * over the current app and keeps every task. (Updates BaseCamp pushes with "Update phone" arrive with a sync instead;
 * see [SelfUpdater].)
 */
object Updater {
    private const val FILE = "updates/app.apk"
    private const val WORK = "github-update-check"
    private const val NOTIFY_TAP_CODE = 7302

    fun installedVersion(context: Context): Pair<Long, String> = SelfUpdater.installed(context)

    /** Checks the chosen source. Unless [force], a laptop that just did not answer is not searched for again straight away. */
    suspend fun check(context: Context, force: Boolean = true): UpdateCheck =
        if (UpdatePrefs.source(context) == UpdateSource.LAPTOP) checkLaptop(context, force) else checkGithub(context)

    // ---- GitHub ---------------------------------------------------------------------------------------------

    private suspend fun checkGithub(context: Context): UpdateCheck = withContext(Dispatchers.IO) {
        val installedName = installedVersion(context).second
        try {
            val url = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 20_000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "ToDo-Android/${BuildConfig.VERSION_NAME}")
                when (val status = conn.responseCode) {
                    200 -> {
                        val release = ReleaseLogic.parse(conn.inputStream.bufferedReader().use { it.readText() })
                        UpdatePrefs.markChecked(context)
                        when {
                            release == null -> {
                                UpdatePrefs.setFound(context, null)
                                UpdateCheck.UpToDate(installedName)
                            }
                            ReleaseLogic.isNewer(release.version, installedName) -> {
                                UpdatePrefs.setFound(context, release)
                                UpdateCheck.Available(release.toInfo())
                            }
                            else -> {
                                UpdatePrefs.setFound(context, null)
                                UpdateCheck.UpToDate(installedName)
                            }
                        }
                    }
                    404 -> UpdateCheck.Failed("No release has been published yet")
                    403, 429 -> UpdateCheck.Failed("GitHub is limiting requests right now. Try again later.")
                    else -> UpdateCheck.Failed("GitHub answered with error $status")
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            UpdateCheck.Failed("Could not reach GitHub. Check your connection.")
        } catch (e: Exception) {
            UpdateCheck.Failed("Update check failed")
        }
    }

    private fun GithubRelease.toInfo() = UpdateInfo(0, version, notes, htmlUrl, apkUrl, apkSize)

    /** The release a background check found earlier and that is still newer than this build, or null. */
    fun pending(context: Context): UpdateCheck.Available? {
        val r = UpdatePrefs.found(context) ?: return null
        return if (ReleaseLogic.isNewer(r.version, installedVersion(context).second)) UpdateCheck.Available(r.toInfo()) else null
    }

    // ---- laptop (BaseCamp) ----------------------------------------------------------------------------------

    private suspend fun checkLaptop(context: Context, force: Boolean): UpdateCheck = withContext(Dispatchers.IO) {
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
                        UpdatePrefs.markChecked(context)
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

    // ---- installing -----------------------------------------------------------------------------------------

    /** Whether Android lets this app start an install. If not, the user must allow it once in system settings. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /**
     * Downloads the new build from the chosen source, checks it and hands it to Android's installer. [onProgress] gets
     * 0..1 while a GitHub download runs (-1 when the size is unknown). Returns an error message, or null on success.
     */
    suspend fun downloadAndInstall(context: Context, info: UpdateInfo?, onProgress: (Float) -> Unit = {}): String? =
        withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, FILE)
            try {
                if (UpdatePrefs.source(context) == UpdateSource.GITHUB) {
                    val url = info?.apkUrl ?: return@withContext "No download is available. Check for updates again."
                    downloadGithub(url, info.apkSize, file, onProgress)
                    ApkVerifier.verify(context, file)?.let { file.delete(); return@withContext it }
                } else {
                    SelfUpdater.download(context, file)
                }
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

    /** Streams a release asset to [dest], following GitHub's redirect to its CDN, and checks the size when it is known. */
    private fun downloadGithub(url: String, expectedSize: Long, dest: File, onProgress: (Float) -> Unit) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.path + ".part")
        var current = URL(url)
        var conn: HttpURLConnection? = null
        try {
            var hops = 0
            while (true) {
                val c = current.openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", "ToDo-Android/${BuildConfig.VERSION_NAME}")
                val status = c.responseCode
                if (status in 300..399) {
                    val next = c.getHeaderField("Location") ?: throw IOException("Download redirected without an address")
                    c.disconnect()
                    current = URL(current, next)
                    if (current.protocol != "https") throw IOException("Download refused: not a secure address")
                    if (++hops > 6) throw IOException("Download redirected too many times")
                    continue
                }
                if (status != 200) { c.disconnect(); throw IOException("Download failed (error $status)") }
                conn = c
                break
            }
            val total = conn!!.contentLengthLong.takeIf { it > 0 } ?: expectedSize
            var done = 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f)
                    }
                }
            }
            if (expectedSize > 0 && done != expectedSize) {
                throw IOException("The download is incomplete or damaged ($done of $expectedSize bytes)")
            }
            if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
        } finally {
            conn?.disconnect()
            tmp.delete()
        }
    }

    // ---- automatic checks -----------------------------------------------------------------------------------

    /** Keeps the once-a-day background check scheduled (or cancels it when switched off). Safe to call often. */
    fun scheduleChecks(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!UpdatePrefs.auto(context) || UpdatePrefs.source(context) != UpdateSource.GITHUB) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Tells the user about [info] once per version (only when notifications are allowed). */
    internal fun notifyAvailable(context: Context, info: UpdateInfo) {
        if (UpdatePrefs.notified(context) == info.versionName || !Reminders.canNotify(context)) return
        UpdatePrefs.setNotified(context, info.versionName)
        val tap = PendingIntent.getActivity(
            context, NOTIFY_TAP_CODE,
            // Bring the open app forward instead of stacking a second copy on top of it.
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        SelfUpdater.notify(context, "ToDo ${info.versionName} is available", "Open the app to read what's new and update.", tap)
    }

    /** True when [info] is the version the user chose to skip. */
    fun isSkipped(context: Context, info: UpdateInfo) = UpdatePrefs.skipped(context) == info.versionName
}

/** Looks for a newer GitHub release about once a day; stays silent on any failure. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!UpdatePrefs.auto(ctx) || UpdatePrefs.source(ctx) != UpdateSource.GITHUB) return Result.success()
        val found = Updater.check(ctx) as? UpdateCheck.Available ?: return Result.success()
        if (!Updater.isSkipped(ctx, found.info)) Updater.notifyAvailable(ctx, found.info)
        return Result.success()
    }
}

/** Android's own check that [file] is an update of this very app: same package name, same signing certificate. */
object ApkVerifier {
    /** Returns a message when the file must not be installed, null when it is safe to hand to the installer. */
    @Suppress("DEPRECATION")
    fun verify(context: Context, file: File): String? {
        val pm = context.packageManager
        val modern = Build.VERSION.SDK_INT >= 28
        val flags = if (modern) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return "The downloaded file is not a valid app."
        if (archive.packageName != context.packageName) return "The downloaded file is a different app, so it was not installed."
        val installed = pm.getPackageInfo(context.packageName, flags)
        val a = signers(archive)
        val b = signers(installed)
        if (a.isEmpty() || a != b) return "The downloaded update is not signed with the same key as this app, so it was not installed."
        return null
    }

    @Suppress("DEPRECATION")
    private fun signers(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
        else info.signatures
        return sigs?.map { it.toCharsString() }?.toSet() ?: emptySet()
    }
}
