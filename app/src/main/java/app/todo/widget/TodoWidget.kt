package app.todo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.todo.MainActivity
import app.todo.R
import app.todo.data.AppDatabase
import app.todo.data.Repository
import app.todo.data.ThemePrefs
import app.todo.data.Themes
import app.todo.data.computeStats
import app.todo.data.doneDueToday
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Home-screen widget, the sister of the Budget app's: today's tasks and how many are finished, and a button that opens
 * the app straight onto a new task. The numbers come from the phone's own database, so it needs no connection.
 */
class TodoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = build(context)
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Redraws every placed widget, for example after a task is added or ticked off. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodoWidget::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, TodoWidget::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }

        /** The background drawable for a preset: the same two-colour gradient as its banner. */
        private fun background(presetId: String): Int = when (presetId) {
            "ocean" -> R.drawable.widget_bg_ocean
            "lagoon" -> R.drawable.widget_bg_lagoon
            "plum" -> R.drawable.widget_bg_plum
            "sunset" -> R.drawable.widget_bg_sunset
            "rose" -> R.drawable.widget_bg_rose
            "graphite" -> R.drawable.widget_bg_graphite
            "midnight" -> R.drawable.widget_bg_midnight
            else -> R.drawable.widget_bg
        }

        private fun open(context: Context, what: String?, code: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction("open-${what ?: "app"}")
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            what?.let { intent.putExtra(MainActivity.EXTRA_OPEN, it) }
            return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private suspend fun build(context: Context): RemoteViews {
            val today = LocalDate.now().toEpochDay()
            val tasks = AppDatabase.get(context).tasks().allWithCategory().map { it.task }
            val allTime = context.applicationContext.getSharedPreferences("stats", Context.MODE_PRIVATE)
                .getInt(Repository.KEY_ALL_TIME, 0)
            val stats = computeStats(tasks, today, allTime)
            val overdue = tasks.count { !it.done && it.dueDay < today }
            val left = tasks.count { !it.done && it.dueDay == today }
            // the chosen colour theme's banner (Custom uses the closest preset; wallpaper colours are not followed here)
            val theme = Themes.widgetPreset(ThemePrefs.load(context))
            return RemoteViews(context.packageName, R.layout.widget_todo).apply {
                setInt(R.id.widget_root, "setBackgroundResource", background(theme.id))
                setTextColor(R.id.widget_add_task, theme.light.primary)
                setTextViewText(
                    R.id.widget_today,
                    if (stats.dueToday == 0) "Nothing due today" else "${doneDueToday(tasks, today)} of ${stats.dueToday} done",
                )
                setTextViewText(
                    R.id.widget_sub,
                    buildList {
                        add(if (left == 1) "1 task left today" else "$left tasks left today")
                        if (overdue > 0) add("$overdue overdue")
                    }.joinToString(" · "),
                )
                setOnClickPendingIntent(R.id.widget_root, open(context, null, 10))
                setOnClickPendingIntent(R.id.widget_add_task, open(context, "task", 11))
            }
        }
    }
}
