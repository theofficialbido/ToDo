package com.bido.todo.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import com.bido.todo.MainActivity
import com.bido.todo.data.AppDatabase
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Settings for the daily reminder, kept in SharedPreferences. */
object ReminderPrefs {
    private const val FILE = "reminders"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    const val DEFAULT_HOUR = 8

    fun enabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)
    fun hour(context: Context) = prefs(context).getInt(KEY_HOUR, DEFAULT_HOUR)

    fun save(context: Context, enabled: Boolean, hour: Int) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).putInt(KEY_HOUR, hour).apply()
    }

    /** The one-time "remind you each morning?" question has been shown. */
    fun asked(context: Context) = prefs(context).getBoolean("asked", false)
    fun markAsked(context: Context) = prefs(context).edit().putBoolean("asked", true).apply()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

object Reminders {
    private const val WORK_NAME = "daily-plan-reminder"
    private const val CHANNEL_ID = "daily_plan"
    private const val NOTIFICATION_ID = 1001

    /** Applies the saved settings: schedules the next run, or cancels everything when switched off. */
    fun apply(context: Context, replace: Boolean = true) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!ReminderPrefs.enabled(context)) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        // Zoned, so the delay is right across a DST change.
        val now = ZonedDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(ReminderPrefs.hour(context), 0)).atZone(now.zone)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(Duration.between(now, next))
            .build()
        // KEEP when just opening the app: replacing would push a reminder that is running late to tomorrow.
        wm.enqueueUniqueWork(WORK_NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Posts today's list now (used by the daily worker and by the "send test" button). */
    suspend fun post(context: Context, always: Boolean) {
        if (!canNotify(context)) return
        val today = LocalDate.now()
        val open = AppDatabase.get(context).tasks().openDueUpTo(today.toEpochDay())
        val dueToday = open.filter { it.dueDay == today.toEpochDay() }
        val overdue = open.size - dueToday.size
        val thursday = today.dayOfWeek == DayOfWeek.THURSDAY
        if (open.isEmpty() && !always && !thursday) return

        val title = when {
            dueToday.isEmpty() && overdue == 0 -> "Nothing due today"
            dueToday.isEmpty() -> "$overdue overdue task${if (overdue == 1) "" else "s"}"
            else -> "Today: ${dueToday.size} task${if (dueToday.size == 1) "" else "s"}" +
                if (overdue > 0) " (+$overdue overdue)" else ""
        }
        val style = NotificationCompat.InboxStyle()
        dueToday.take(5).forEach { style.addLine(it.title) }
        if (dueToday.size > 5) style.addLine("...and ${dueToday.size - 5} more")
        if (thursday) style.addLine("Thursday: review the week and tick your hours.")

        val channel = NotificationChannel(CHANNEL_ID, "Daily plan", NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val contentIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(title)
            .setContentText(dueToday.firstOrNull()?.title ?: if (thursday) "Review the week" else "Open ToDo")
            .setStyle(style)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the call; nothing to do.
        }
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
