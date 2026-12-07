package com.bido.todo.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

class Repository(context: Context) {
    private val appContext = context.applicationContext
    private val db = AppDatabase.get(context)
    private val prefs = appContext.getSharedPreferences("stats", Context.MODE_PRIVATE)

    val tasks: Flow<List<TaskItem>> = db.tasks().observeAll()
    val categories: Flow<List<Category>> = db.categories().observeAll()
    val planTasks: Flow<List<Task>> = db.tasks().observePlan()

    // The user's own order (see TaskOrder / CategoryOrder). Kept in preferences, so the database schema is untouched.
    private val _taskOrder = MutableStateFlow(OrderCodec.decode(prefs.getString(KEY_TASK_ORDER, null)))
    private val _categoryOrder = MutableStateFlow(OrderCodec.decode(prefs.getString(KEY_CATEGORY_ORDER, null)))

    /** [tasks] with same-day tasks in the user's order. Separate from [tasks] so a reorder never triggers a laptop sync. */
    val orderedTasks: Flow<List<TaskItem>> = combine(tasks, _taskOrder) { items, order -> TaskOrder.sort(items, order) }
    val orderedCategories: Flow<List<Category>> =
        combine(categories, _categoryOrder) { list, order -> CategoryOrder.ordered(list, order) }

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

    // ---- order, bulk actions and undo ------------------------------------------------------------------------

    private fun bumpAllTime(delta: Int) {
        if (delta == 0) return
        val next = (_allTimeDone.value + delta).coerceAtLeast(0)
        _allTimeDone.value = next
        prefs.edit().putInt(KEY_ALL_TIME, next).apply()
    }

    /**
     * Saves a new order for [subsetNew], tasks due the same day (a section or filtered view may show only some of that
     * day's tasks). Tasks of that day not listed keep their places; other days are untouched.
     */
    suspend fun reorderTasks(subsetNew: List<Long>) {
        val first = subsetNew.firstOrNull() ?: return
        db.withTransaction {
            val day = db.tasks().get(first)?.dueDay ?: return@withTransaction
            val sameDay = db.tasks().onDay(day)
            val current = TaskOrder.sortTasks(sameDay, _taskOrder.value).map { it.id }
            val fullNew = TaskOrder.reorderSubset(current, subsetNew.filter { id -> sameDay.any { it.id == id } })
            val merged = TaskOrder.merge(_taskOrder.value, fullNew, db.tasks().allIds().toSet())
            _taskOrder.value = merged
            prefs.edit().putString(KEY_TASK_ORDER, OrderCodec.encode(merged)).apply()
        }
    }

    /** Saves the order the category chips are shown in. [ids] is the whole list in its new order. */
    fun setCategoryOrder(ids: List<Long>) {
        _categoryOrder.value = ids
        prefs.edit().putString(KEY_CATEGORY_ORDER, OrderCodec.encode(ids)).apply()
    }

    /**
     * Finishes or reopens [ids] in one transaction. Returns the rows as they were before (only those that changed),
     * which [restoreAll] puts back for Undo.
     */
    suspend fun setDoneMany(ids: Collection<Long>, done: Boolean, today: Long): List<Task> {
        val prior = db.withTransaction {
            val rows = ids.mapNotNull { db.tasks().get(it) }
            val changing = tasksToChange(rows, done)
            db.tasks().updateAll(changing.map { it.copy(done = done, completedDay = if (done) today else null) })
            changing
        }
        bumpAllTime(if (done) prior.size else -prior.size)
        return prior
    }

    /** Deletes [ids] in one transaction and returns the rows, for Undo. */
    suspend fun deleteMany(ids: Collection<Long>): List<Task> = db.withTransaction {
        val rows = ids.mapNotNull { db.tasks().get(it) }
        rows.forEach { db.tasks().delete(it.id) }
        rows
    }

    /** Moves [ids] to one due day. Returns the prior rows of those that changed, for Undo. */
    suspend fun moveToDay(ids: Collection<Long>, day: Long): List<Task> = db.withTransaction {
        val rows = ids.mapNotNull { db.tasks().get(it) }.filter { it.dueDay != day }
        db.tasks().updateAll(rows.map { it.copy(dueDay = day) })
        rows
    }

    /** Puts [ids] in a category (null = none). Returns the prior rows of those that changed, for Undo. */
    suspend fun moveToCategory(ids: Collection<Long>, categoryId: Long?): List<Task> = db.withTransaction {
        val rows = ids.mapNotNull { db.tasks().get(it) }.filter { it.categoryId != categoryId }
        db.tasks().updateAll(rows.map { it.copy(categoryId = categoryId) })
        rows
    }

    /**
     * Undo for every action above: puts each row back as it was (deleted ones come back under their old id) and
     * moves the all-time counter by however many finished flags differ, all in one transaction.
     */
    suspend fun restoreAll(rows: List<Task>) {
        val delta = db.withTransaction {
            var d = 0
            for (row in rows) {
                d += counterDelta(db.tasks().get(row.id), row)
                db.tasks().restore(row)
            }
            d
        }
        bumpAllTime(delta)
    }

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
        const val KEY_TASK_ORDER = "task_order"
        const val KEY_CATEGORY_ORDER = "category_order"

        /** The saved same-day task order, for code that lists tasks without a Repository (reminders). */
        fun loadTaskOrder(context: Context): List<Long> = OrderCodec.decode(
            context.applicationContext.getSharedPreferences("stats", Context.MODE_PRIVATE).getString(KEY_TASK_ORDER, null),
        )
    }
}
