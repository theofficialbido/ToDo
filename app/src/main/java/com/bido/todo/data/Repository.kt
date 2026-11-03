package com.bido.todo.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class Repository(context: Context) {
    private val appContext = context.applicationContext
    private val db = AppDatabase.get(context)
    private val prefs = appContext.getSharedPreferences("stats", Context.MODE_PRIVATE)

    val tasks: Flow<List<TaskItem>> = db.tasks().observeAll()
    val categories: Flow<List<Category>> = db.categories().observeAll()
    val planTasks: Flow<List<Task>> = db.tasks().observePlan()

    // The all-time counter lives outside the tasks table so deleting a finished task never lowers it.
    private val _allTimeDone = MutableStateFlow(prefs.getInt(KEY_ALL_TIME, 0))
    val allTimeDone: StateFlow<Int> = _allTimeDone

    /** Returns the id of the category with this name, creating it if it is new (case-insensitive match). */
    private suspend fun categoryId(name: String): Long {
        val clean = name.trim()
        db.categories().findByName(clean)?.let { return it.id }
        return db.categories().insert(Category(name = clean))
    }

    /** Returns the new task's id (the screen ignores it; the assistant API reports it back). */
    suspend fun addTask(title: String, dueDay: Long, existingCategoryId: Long?, newCategory: String): Long {
        val catId = if (newCategory.isNotBlank()) categoryId(newCategory) else existingCategoryId
        return db.tasks().insert(Task(title = title.trim(), dueDay = dueDay, categoryId = catId))
    }

    suspend fun updateTask(id: Long, title: String, dueDay: Long, existingCategoryId: Long?, newCategory: String) {
        val task = db.tasks().get(id) ?: return
        val catId = if (newCategory.isNotBlank()) categoryId(newCategory) else existingCategoryId
        db.tasks().update(task.copy(title = title.trim(), dueDay = dueDay, categoryId = catId))
    }

    /** Puts a deleted task back (same id), used by the Undo action. */
    suspend fun restore(task: Task) {
        db.tasks().restore(task)
    }

    suspend fun setDone(id: Long, done: Boolean, today: Long) {
        val task = db.tasks().get(id) ?: return
        if (task.done == done) return
        db.tasks().update(task.copy(done = done, completedDay = if (done) today else null))
        val next = (_allTimeDone.value + if (done) 1 else -1).coerceAtLeast(0)
        _allTimeDone.value = next
        prefs.edit().putInt(KEY_ALL_TIME, next).apply()
    }

    suspend fun delete(id: Long) = db.tasks().delete(id)

    suspend fun plan(): StudyPlan = PlanLoader.plan(appContext)

    /** Adds the bundled study plan's tasks (idempotent). Returns how many were created. */
    suspend fun loadPlan(): Int = PlanLoader.load(appContext, db)

    fun isPlanImported(): Boolean = PlanLoader.isImported(appContext)

    /** (unfinished, finished) plan tasks currently in the list, for the import confirmation. */
    suspend fun planTaskCounts(): Pair<Int, Int> = db.tasks().countOpenPlan() to db.tasks().countDonePlan()

    suspend fun replacePlan(plan: StudyPlan): ReplaceOutcome = PlanLoader.replaceWith(appContext, db, plan)

    /** "Behind?" - pushes every unfinished plan task [weeks] later. Returns the old due days, for Undo. */
    suspend fun shiftPlan(weeks: Int, today: Long): Map<Long, Long> = db.withTransaction {
        val open = db.tasks().openPlanTasks()
        val moves = shiftedDates(open, weeks, today)
        val old = open.filter { moves[it.id] != it.dueDay }.associate { it.id to it.dueDay }
        db.tasks().updateAll(open.map { it.copy(dueDay = moves.getValue(it.id)) })
        old
    }

    suspend fun restoreDueDays(old: Map<Long, Long>) {
        db.withTransaction {
            for ((id, day) in old) {
                val t = db.tasks().get(id) ?: continue
                db.tasks().update(t.copy(dueDay = day))
            }
        }
    }

    companion object {
        const val KEY_ALL_TIME = "all_time_done"
    }
}
