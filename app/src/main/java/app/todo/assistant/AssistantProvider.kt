package com.bido.todo.assistant

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.bido.todo.data.AppDatabase
import com.bido.todo.data.Repository
import com.bido.todo.sync.LaptopSync
import com.bido.todo.widget.TodoWidget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/**
 * Task API for the Jarvis assistant app (same signing key). Authority "com.bido.todo.assistant", guarded by the signature
 * permission "com.bido.permission.ASSISTANT". Everything goes through ContentResolver.call(uri, method, arg, extras);
 * query/insert/update/delete/getType are unsupported.
 *
 * Every reply is a Bundle with `ok` (Boolean), `json` (String payload) and, only when ok is false, `error` (String).
 * Callers without the permission get a SecurityException instead of a Bundle.
 *
 * Methods (extras in, `json` out):
 *  - listTasks: `fromDay` Long?, `toDay` Long? (epoch days, inclusive), `includeDone` Boolean = false,
 *    `includeUndated` Boolean = true. -> [{id, title, dueDay, date "yyyy-MM-dd", category, done, kind?}], sorted by dueDay
 *    then id. Study-plan tasks are included (`kind` is only present for them). Every task in this app has a due day, so
 *    dueDay/date are never null in practice and includeUndated has no effect.
 *  - addTask: `title` String (required, trimmed, not empty), `dueDay` Long? (default: today, which is what the add screen
 *    uses, because tasks cannot be without a due day), `category` String? (matched case-insensitively, created if missing).
 *    -> {id}
 *  - completeTask: `id` Long. Same as ticking the checkbox (done, completedDay = today, all-time counter). -> {id};
 *    error "task not found" if there is no such task.
 *  - listCategories: -> [{id, name}] ordered by name.
 *  - anything else: ok=false, error "unknown method".
 */
class AssistantProvider : ContentProvider() {
    // Created lazily: a provider's onCreate runs before Application.onCreate and must stay cheap.
    private val repo by lazy { Repository(context!!) }
    private val db by lazy { AppDatabase.get(context!!) }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        // call() is not covered by the manifest permission, so check it here. The SecurityException goes to the caller.
        context!!.enforceCallingPermission(PERMISSION, "Jarvis access only")
        return try {
            // call() runs on a binder thread, so blocking here is fine.
            val json = runBlocking { dispatch(method, extras ?: Bundle.EMPTY) }
            if (json == null) reply(false, "", "unknown method") else reply(true, json)
        } catch (e: Exception) {
            reply(false, "", e.message ?: e.javaClass.simpleName)
        }
    }

    /** Returns the JSON payload, or null for an unknown method. */
    private suspend fun dispatch(method: String, extras: Bundle): String? = when (method) {
        "listTasks" -> {
            val filter = TaskFilter(
                fromDay = extras.optLong("fromDay"),
                toDay = extras.optLong("toDay"),
                includeDone = extras.getBoolean("includeDone", false),
                includeUndated = extras.getBoolean("includeUndated", true),
            )
            AssistantJson.tasksJson(AssistantJson.select(db.tasks().allWithCategory(), filter))
        }
        "addTask" -> {
            val title = extras.getString("title")?.trim().orEmpty()
            require(title.isNotEmpty()) { "title is required" }
            val day = extras.optLong("dueDay") ?: LocalDate.now().toEpochDay()
            // Same repository call as the add screen, with the category as a "new" name (case-insensitive find or create).
            val id = repo.addTask(title, day, null, extras.getString("category").orEmpty())
            afterChange()
            AssistantJson.idJson(id)
        }
        "completeTask" -> {
            val id = extras.optLong("id") ?: throw IllegalArgumentException("id is required")
            requireNotNull(db.tasks().get(id)) { "task not found" }
            repo.setDone(id, true, LocalDate.now().toEpochDay())
            afterChange()
            AssistantJson.idJson(id)
        }
        "listCategories" -> AssistantJson.categoriesJson(
            db.categories().observeAll().first().map { it.id to it.name },
        )
        else -> null
    }

    /**
     * What the open app does when the list changes (MainViewModel.startAutoSync): redraw the widget and push to the laptop.
     * The app may be closed here, so the push goes through the Wi-Fi-only background sync instead. Reminders are daily
     * digests built from the list when they fire, so they need nothing.
     */
    private fun afterChange() {
        val app = context!!.applicationContext
        TodoWidget.refresh(app)
        LaptopSync.requestSoon(app)
    }

    private fun Bundle.optLong(key: String): Long? = if (containsKey(key)) getLong(key) else null

    private fun reply(ok: Boolean, json: String, error: String? = null) = Bundle().apply {
        putBoolean("ok", ok)
        putString("json", json)
        if (!ok) putString("error", error)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val PERMISSION = "com.bido.permission.ASSISTANT"
    }
}
