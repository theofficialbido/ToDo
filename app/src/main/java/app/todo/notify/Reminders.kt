package app.todo.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.todo.MainActivity
import app.todo.data.AppDatabase
import app.todo.data.Repository
import app.todo.data.TaskOrder
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Settings for the morning reminder and the evening summary, kept in SharedPreferences. */
object ReminderPrefs {
    private const val FILE = "reminders"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    private const val KEY_EVENING = "evening_enabled"
    private const val KEY_EVENING_HOUR = "evening_hour"
    const val DEFAULT_HOUR = 8
    const val DEFAULT_EVENING_HOUR = 21

    fun enabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)
    fun hour(context: Context) = prefs(context).getInt(KEY_HOUR, DEFAULT_HOUR)

    /** Until it is set, the evening summary starts out on for anyone who already gets the morning reminder. */
    fun eveningEnabled(context: Context) = prefs(context).getBoolean(KEY_EVENING, enabled(context))
    fun eveningHour(context: Context) = prefs(context).getInt(KEY_EVENING_HOUR, DEFAULT_EVENING_HOUR)

    fun save(context: Context, enabled: Boolean, hour: Int) {
        val edit = prefs(context).edit()
        // Pin the evening default first, so changing the morning switch doesn't also flip the evening one.
        if (!prefs(context).contains(KEY_EVENING)) edit.putBoolean(KEY_EVENING, eveningEnabled(context))
        edit.putBoolean(KEY_ENABLED, enabled).putInt(KEY_HOUR, hour).apply()
    }

    fun saveEvening(context: Context, enabled: Boolean, hour: Int) {
        prefs(context).edit().putBoolean(KEY_EVENING, enabled).putInt(KEY_EVENING_HOUR, hour).apply()
    }

    /** The one-time question has been shown. A new key, so people who said no before hear about the evening summary. */
    fun asked(context: Context) = prefs(context).getBoolean("asked_evening", false)
    fun markAsked(context: Context) = prefs(context).edit().putBoolean("asked_evening", true).apply()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

object Reminders {
    private const val WORK_NAME = "daily-plan-reminder"
    private const val CHANNEL_ID = "daily_plan"
    private const val NOTIFICATION_ID = 1001

    private const val EVENING_WORK_NAME = "evening-summary"
    private const val EVENING_CHANNEL_ID = "evening_summary"
    private const val EVENING_NOTIFICATION_ID = 1002
    internal const val KEY_DAY = "day"

    /** Next time the clock shows [hour]:00. Zoned, so the delay is right across a DST change. */
    private fun nextAt(hour: Int, now: ZonedDateTime): ZonedDateTime {
        val next = now.toLocalDate().atTime(LocalTime.of(hour, 0)).atZone(now.zone)
        return if (next.isAfter(now)) next else next.plusDays(1)
    }

    // KEEP when just opening the app: replacing would push a reminder that is running late to tomorrow.
    private fun policy(replace: Boolean) = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP

    /** Applies the morning settings: schedules the next run, or cancels it when switched off. */
    fun apply(context: Context, replace: Boolean = true) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!ReminderPrefs.enabled(context)) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val now = ZonedDateTime.now()
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(Duration.between(now, nextAt(ReminderPrefs.hour(context), now)))
            .build()
        wm.enqueueUniqueWork(WORK_NAME, policy(replace), request)
    }

    /**
     * Applies the evening settings. Separate from [apply] on purpose: each worker reschedules itself with
     * REPLACE, which would cancel the other one if the two shared a schedule and it was due at the same time.
     */
    fun applyEvening(context: Context, replace: Boolean = true) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!ReminderPrefs.eveningEnabled(context)) {
            wm.cancelUniqueWork(EVENING_WORK_NAME)
            return
        }
        val now = ZonedDateTime.now()
        val next = nextAt(ReminderPrefs.eveningHour(context), now)
        val request = OneTimeWorkRequestBuilder<EveningWorker>()
            .setInitialDelay(Duration.between(now, next))
            .setInputData(workDataOf(KEY_DAY to next.toLocalDate().toEpochDay()))
            .build()
        wm.enqueueUniqueWork(EVENING_WORK_NAME, policy(replace), request)
    }

    /** Both schedules, without disturbing a run that is already pending. */
    fun ensureScheduled(context: Context) {
        apply(context, replace = false)
        applyEvening(context, replace = false)
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Posts today's list now (used by the daily worker and by the "send test" button). */
    suspend fun post(context: Context, always: Boolean) {
        if (!canNotify(context)) return
        val today = LocalDate.now()
        val open = TaskOrder.sortTasks(AppDatabase.get(context).tasks().openDueUpTo(today.toEpochDay()), Repository.loadTaskOrder(context))
        if (open.isEmpty() && !always && today.dayOfWeek != DayOfWeek.THURSDAY) return
        show(context, CHANNEL_ID, "Daily plan", NOTIFICATION_ID, morningDigest(open, today))
    }

    /** Posts what was left undone today. With [always] off it stays quiet when there is nothing to report. */
    suspend fun postEvening(context: Context, always: Boolean) {
        if (!canNotify(context)) return
        val today = LocalDate.now().toEpochDay()
        val open = TaskOrder.sortTasks(AppDatabase.get(context).tasks().openDueUpTo(today), Repository.loadTaskOrder(context))
        if (open.isEmpty() && !always) return
        show(context, EVENING_CHANNEL_ID, "Evening summary", EVENING_NOTIFICATION_ID, eveningDigest(open, today))
    }

    private fun show(context: Context, channelId: String, channelName: String, id: Int, digest: Digest) {
        val channel = NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val style = NotificationCompat.InboxStyle()
        digest.lines.forEach { style.addLine(it) }
        val contentIntent = PendingIntent.getActivity(
            context, 0,
            // Bring the open app forward instead of stacking a second copy on top of it.
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(digest.title)
            .setContentText(digest.text)
            .setStyle(style)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the call; nothing to do.
        }
    }
}

/** The pending runs are fixed delays, so work them out again when the clock or time zone changes. */
class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIMEZONE_CHANGED && intent.action != Intent.ACTION_TIME_CHANGED) return
        Reminders.apply(context)
        Reminders.applyEvening(context)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            Reminders.post(applicationContext, always = false)
        } finally {
            Reminders.apply(applicationContext) // schedule tomorrow's, even if today's could not be posted
        }
        return Result.success()
    }
}

class EveningWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            // Android can hold background work back. Past midnight "today" is a different day, whose tasks
            // haven't had their chance yet; the morning reminder picks up what was missed as overdue.
            val day = inputData.getLong(Reminders.KEY_DAY, LocalDate.now().toEpochDay())
            if (day == LocalDate.now().toEpochDay()) Reminders.postEvening(applicationContext, always = false)
        } finally {
            Reminders.applyEvening(applicationContext) // schedule tomorrow's, even if today's could not be posted
        }
        return Result.success()
    }
}
