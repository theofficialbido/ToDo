package com.bido.todo.sync

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bido.todo.data.AppDatabase
import com.bido.todo.data.PlanLoader
import com.bido.todo.data.TaskItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
) {
    val configured: Boolean get() = host.isNotBlank() && code.isNotBlank()
}

object SyncPrefs {
    private const val FILE = "laptop_sync"
    const val DEFAULT_PORT = 8765
    /** ToDoDesk used 8766 before the budget helper moved into it; saved connections move to the single port. */
    private const val LEGACY_PORT = 8766

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(c: Context): SyncSettings = prefs(c).let {
        SyncSettings(
            enabled = it.getBoolean("enabled", false),
            host = it.getString("host", "") ?: "",
            port = it.getInt("port", DEFAULT_PORT).let { p -> if (p == LEGACY_PORT) DEFAULT_PORT else p },
            code = it.getString("code", "") ?: "",
            lastSyncMillis = it.getLong("last", 0L),
            lastStatus = it.getString("status", "") ?: "",
        )
    }

    fun saveConnection(c: Context, enabled: Boolean, host: String, port: Int, code: String) {
        prefs(c).edit().putBoolean("enabled", enabled).putString("host", host.trim())
            .putInt("port", port).putString("code", code.trim().uppercase()).apply()
    }

    fun saveResult(c: Context, ok: Boolean, message: String) {
        val e = prefs(c).edit().putString("status", message)
        if (ok) e.putLong("last", System.currentTimeMillis())
        e.apply()
    }
}

sealed interface PushResult {
    data class Ok(val tasks: Int) : PushResult
    data class Failed(val message: String) : PushResult
}

object LaptopSync {
    private const val WORK_NAME = "laptop-sync"

    /** Starts or stops the periodic background sync according to the saved settings. */
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!SyncPrefs.load(context).let { it.enabled && it.configured }) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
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
        if (!s.configured) return@withContext PushResult.Failed("Enter the laptop address and pairing code first.")
        val result = try {
            val snap = snapshot(context)
            val body = SyncJson.encode(snap).toByteArray(Charsets.UTF_8)
            val conn = URL("http://${s.host}:${s.port}/api/todo/sync").openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 4_000
                conn.readTimeout = 10_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("Authorization", "Bearer ${s.code}")
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
                when (val code = conn.responseCode) {
                    200 -> {
                        val reply = SyncReplyJson.decode(conn.inputStream.bufferedReader().use { it.readText() })
                        SelfUpdater.onOffer(context, reply.update)
                        PushResult.Ok(snap.tasks.size)
                    }
                    401 -> PushResult.Failed("The laptop rejected the pairing code.")
                    else -> PushResult.Failed("The laptop answered with error $code.")
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: java.net.SocketTimeoutException) {
            PushResult.Failed("The laptop did not answer. Is the app running and on the same Wi-Fi?")
        } catch (e: java.io.IOException) {
            PushResult.Failed("Could not reach the laptop (${e.message ?: "network error"}).")
        } catch (e: Exception) {
            PushResult.Failed("Sync failed: ${e.message ?: e.javaClass.simpleName}")
        }
        when (result) {
            is PushResult.Ok -> SyncPrefs.saveResult(context, true, "Synced ${result.tasks} tasks")
            is PushResult.Failed -> SyncPrefs.saveResult(context, false, result.message)
        }
        result
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // An unreachable laptop is normal (away from home); the next periodic run simply tries again.
        LaptopSync.push(applicationContext)
        return Result.success()
    }
}
