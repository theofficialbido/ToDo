package app.todo.sync

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.todo.data.AppDatabase
import app.todo.data.PlanLoader
import app.todo.data.TaskItem
import app.todo.data.tasksWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Where the laptop app listens and the pairing code it showed. Kept in SharedPreferences. */
data class SyncSettings(
    val enabled: Boolean,
    val host: String,
    val port: Int,
    val code: String,
    val lastSyncMillis: Long,
    val lastStatus: String,
    /** Look for the laptop on the current network instead of relying on one saved address. */
    val autoDiscover: Boolean,
    /** The "ip:port" that last answered, tried first next time. */
    val lastAddress: String,
) {
    val configured: Boolean get() = code.isNotBlank() && (host.isNotBlank() || autoDiscover)
    /** The address typed in Settings, with its port. */
    val manualAddress: String get() = if (host.isBlank()) "" else "$host:$port"
}

object SyncPrefs {
    private const val FILE = "laptop_sync"
    const val DEFAULT_PORT = 8765
    /** BaseCamp used 8766 before the budget helper moved into it; saved connections move to the single port. */
    private const val LEGACY_PORT = 8766

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private const val CODE = "code_sealed"
    /** Where versions up to 1.5 kept the code as typed. */
    private const val PLAIN_CODE = "code"

    /**
     * Writes the code encrypted. Only if this phone's keystore cannot encrypt at all is it kept as typed (in the app's
     * private storage, which Android backup skips), so that sync keeps working.
     */
    private fun putCode(c: Context, e: SharedPreferences.Editor, code: String) {
        val sealed = runCatching { SecretBox.seal(SecretBox.phoneKey(), code) }.getOrNull()
        if (sealed == null) e.putString(PLAIN_CODE, code).remove(CODE)
        else e.putString(CODE, sealed).remove(PLAIN_CODE)
    }

    private fun readCode(c: Context): String {
        val p = prefs(c)
        val plain = p.getString(PLAIN_CODE, null)
        if (plain != null) {
            // saved by an earlier version: encrypt it now
            val e = p.edit()
            putCode(c, e, plain)
            e.apply()
            return plain
        }
        val sealed = p.getString(CODE, null) ?: return ""
        return runCatching { SecretBox.open(SecretBox.phoneKey(), sealed) }.getOrNull().orEmpty()
    }

    fun load(c: Context): SyncSettings = prefs(c).let {
        SyncSettings(
            enabled = it.getBoolean("enabled", false),
            host = it.getString("host", "") ?: "",
            port = it.getInt("port", DEFAULT_PORT).let { p -> if (p == LEGACY_PORT) DEFAULT_PORT else p },
            code = readCode(c),
            lastSyncMillis = it.getLong("last", 0L),
            lastStatus = it.getString("status", "") ?: "",
            autoDiscover = it.getBoolean("autoDiscover", true),
            lastAddress = it.getString("lastAddress", "") ?: "",
        )
    }

    fun saveConnection(c: Context, enabled: Boolean, host: String, port: Int, code: String) {
        val e = prefs(c).edit().putBoolean("enabled", enabled).putString("host", host.trim()).putInt("port", port)
        putCode(c, e, code.trim().uppercase())
        e.apply()
    }

    fun saveAutoDiscover(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("autoDiscover", on).apply()
    }

    fun saveLastAddress(c: Context, address: String) {
        prefs(c).edit().putString("lastAddress", address).apply()
    }

    fun saveResult(c: Context, ok: Boolean, message: String) {
        val e = prefs(c).edit().putString("status", message)
        if (ok) e.putLong("last", System.currentTimeMillis())
        e.apply()
    }
}

sealed interface PushResult {
    data class Ok(val tasks: Int) : PushResult
    /** [retry] is true when the laptop simply could not be reached, so trying again later may work. */
    data class Failed(val message: String, val retry: Boolean = false) : PushResult
}

/** The laptop answered, but not with a yes (a wrong pairing code, an error). Other addresses are not tried then. */
class LaptopRefused(message: String) : IOException(message)

object LaptopSync {
    private const val WORK_NAME = "laptop-sync"
    private const val WORK_NOW = "laptop-sync-now"

    /** When the laptop last failed to answer. Background checks (like the update check) skip trying again for a while. */
    @Volatile private var unreachableAt = 0L
    private const val RETRY_AFTER_MS = 20_000L

    /**
     * Background syncs only run on Wi-Fi (or another unmetered network), as in the Budget app. The laptop is only ever
     * on Wi-Fi, so a try on mobile data can only fail, and failures there used to pile up while you were away.
     */
    private val onWifi = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()

    /**
     * Starts or stops the periodic background sync according to the saved settings. UPDATE also replaces the earlier
     * 30-minute job that ran on any network.
     */
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!SyncPrefs.load(context).let { it.enabled && it.configured }) {
            wm.cancelUniqueWork(WORK_NAME)
            wm.cancelUniqueWork(WORK_NOW)
            return
        }
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(onWifi).build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * A sync that waits until the phone is on Wi-Fi, then retries with backoff until the laptop answers. Used when a sync
     * from the app could not reach the laptop, so the change still gets there once you are home, even with the app closed.
     */
    fun requestSoon(context: Context) {
        if (!SyncPrefs.load(context).let { it.enabled && it.configured }) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(onWifi)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /** A request on its way to BaseCamp, and the nonce its reply must prove (see [fromLaptop]). */
    internal class Signed(val conn: HttpURLConnection, private val code: String, private val nonce: String) {
        /** True if the reply came from BaseCamp with this code, not from some other device on that address. */
        fun fromLaptop(): Boolean = RequestSigner.provesCode(conn.getHeaderField(RequestSigner.PROOF), code, nonce)

        /** Why a 401 was given: a wrong code, or a phone clock too far off for the signature to count. */
        fun refusal(): String {
            val body = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
            return if (body.contains("\"clock\"")) "The phone's clock is off. Set it to automatic time, then try again."
            else "The laptop rejected the pairing code."
        }
    }

    /**
     * A request to [path] on BaseCamp at [address] ("host:port"), signed with the pairing code; the code itself is never
     * sent. A [body] is signed here and must then be written unchanged by the caller.
     */
    internal fun open(
        address: String, code: String, path: String, method: String = "GET", body: ByteArray? = null, connectMs: Int = 4_000,
    ): Signed {
        val url = URL("http://$address$path")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = connectMs
            readTimeout = 10_000
            requestMethod = method
        }
        val nonce = RequestSigner.newNonce()
        RequestSigner.headers(code, method, url.file, body, nonce).forEach { (k, v) -> conn.setRequestProperty(k, v) }
        return Signed(conn, code, nonce)
    }

    /** True if BaseCamp at [address] answers and takes the code; false if nothing (or something else) answers there. */
    private fun answers(address: String, code: String): Boolean {
        val signed = try { open(address, code, "/api/ping", connectMs = 2_500) } catch (_: IOException) { return false }
        val conn = signed.conn
        try {
            return when (val status = conn.responseCode) {
                // Only a reply that proves the code is BaseCamp; anything else is another device on that address.
                200 -> signed.fromLaptop()
                401 -> throw LaptopRefused(signed.refusal())
                // Anything else is some other service on that address (a stale last address, say): try the next one.
                else -> false
            }
        } catch (e: LaptopRefused) {
            throw e
        } catch (_: IOException) {
            return false
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Finds an address that answers, the way the Budget app does: the one that worked last time, then whatever BaseCamp
     * announces on this network, then a look for its port on the phone's own network, then the address typed in Settings.
     * Only "no answer" moves on to the next candidate; a real reply (wrong code) is thrown as [LaptopRefused].
     * Returns "host:port", or null if nothing answers. Unless [force], a laptop that just did not answer is not tried
     * again for a few seconds, so a background check does not repeat the same slow search.
     */
    suspend fun reach(context: Context, force: Boolean = true): String? = withContext(Dispatchers.IO) {
        val s = SyncPrefs.load(context)
        if (!s.configured) return@withContext null
        if (!force && System.currentTimeMillis() - unreachableAt < RETRY_AFTER_MS) return@withContext null
        val tried = HashSet<String>()
        fun attempt(address: String?): String? {
            val a = address?.trim().orEmpty()
            if (a.isEmpty() || !tried.add(a)) return null
            return a.takeIf { answers(it, s.code) }
        }
        var found: String? = null
        if (s.autoDiscover) {
            found = attempt(s.lastAddress) ?: attempt(Discovery.find(context))
            if (found == null) {
                // mDNS is silent on many hotspots; look for BaseCamp's port on the phone's own network instead
                for (candidate in Discovery.sweep(s.port)) {
                    found = attempt(candidate)
                    if (found != null) break
                }
            }
        }
        found = found ?: attempt(s.manualAddress)
        unreachableAt = if (found == null) System.currentTimeMillis() else 0L
        if (found != null) SyncPrefs.saveLastAddress(context, found)
        found
    }

    /** Builds the snapshot from the local database. */
    suspend fun snapshot(context: Context): SyncSnapshot {
        val db = AppDatabase.get(context)
        val items: List<TaskItem> = db.tasks().allWithCategory()
        val plan = if (items.any { it.task.isPlan }) PlanLoader.plan(context) else null
        val allTime = context.applicationContext.getSharedPreferences("stats", Context.MODE_PRIVATE)
            .getInt("all_time_done", 0)
        return SyncSnapshot(
            device = Build.MODEL ?: "phone",
            generatedAt = System.currentTimeMillis(),
            today = LocalDate.now().toEpochDay(),
            allTimeDone = allTime,
            tasks = items.map {
                val t = it.task
                SyncTask(
                    id = t.id, planItemId = t.planItemId, title = t.title, dueDay = t.dueDay, done = t.done,
                    completedDay = t.completedDay, category = it.categoryName, kind = t.kind,
                    plannedMinutes = t.plannedMinutes, refs = t.refList, weekNo = t.weekNo, phaseId = t.phaseId,
                )
            },
            plan = plan,
            appVersionCode = SelfUpdater.installed(context).first,
            appVersionName = SelfUpdater.installed(context).second,
        )
    }

    /** Sends the current state to the laptop. Never throws; the outcome is also saved for the settings card. */
    suspend fun push(context: Context): PushResult = withContext(Dispatchers.IO) {
        val s = SyncPrefs.load(context)
        if (!s.configured) return@withContext PushResult.Failed("Enter the BaseCamp code first.")
        val result = try {
            val address = reach(context)
            if (address == null) {
                PushResult.Failed("Laptop not reachable on this network. Is BaseCamp running, on the same Wi-Fi?", retry = true)
            } else {
                val snap = snapshot(context)
                val body = SyncJson.encode(snap).toByteArray(Charsets.UTF_8)
                val signed = open(address, s.code, "/api/todo/sync", method = "POST", body = body)
                val conn = signed.conn
                try {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.setFixedLengthStreamingMode(body.size)
                    conn.outputStream.use { it.write(body) }
                    when (val code = conn.responseCode) {
                        200 -> if (!signed.fromLaptop()) {
                            PushResult.Failed("That address is not BaseCamp with this code.", retry = true)
                        } else {
                            val reply = SyncReplyJson.decode(conn.inputStream.bufferedReader().use { it.readText() })
                            SelfUpdater.onOffer(context, reply.update)
                            PushResult.Ok(snap.tasks.size)
                        }
                        401 -> PushResult.Failed(signed.refusal())
                        else -> PushResult.Failed("The laptop answered with error $code.")
                    }
                } finally {
                    conn.disconnect()
                }
            }
        } catch (e: LaptopRefused) {
            PushResult.Failed(e.message ?: "The laptop refused the sync.")
        } catch (e: java.net.SocketTimeoutException) {
            PushResult.Failed("The laptop did not answer. Is the app running and on the same Wi-Fi?", retry = true)
        } catch (e: IOException) {
            PushResult.Failed("Could not reach the laptop (${e.message ?: "network error"}).", retry = true)
        } catch (e: Exception) {
            PushResult.Failed("Sync failed: ${e.message ?: e.javaClass.simpleName}")
        }
        when (result) {
            is PushResult.Ok -> SyncPrefs.saveResult(context, true, "Synced ${tasksWord(result.tasks)}")
            is PushResult.Failed -> SyncPrefs.saveResult(context, false, result.message)
        }
        result
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // An unreachable laptop is normal (away from home, or BaseCamp closed): retry with backoff, as the Budget app does.
        // A wrong code is not retried; it needs fixing in Settings.
        val result = LaptopSync.push(applicationContext)
        return if (result is PushResult.Failed && result.retry) Result.retry() else Result.success()
    }
}
