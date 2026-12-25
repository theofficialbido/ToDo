package app.todo.data

import android.content.Context
import android.content.SharedPreferences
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
    // One per process: the screen and the assistant provider each hold a Repository, and both change this number.
    private val _allTimeDone = sharedAllTime(prefs)
    val allTimeDone: StateFlow<Int> = _allTimeDone

    /** Returns the id of the category with this name, creating it if it is new (case-insensitive match). */
    private suspend fun categoryId(name: String): Long {
        val clean = name.trim()
        db.categories().findByName(clean)?.let { return it.id }
        return db.categories().insert(Category(name = clean))
    }

    /** Returns the new task's id (the screen ignores it; the assistant API reports it back). */
    suspend fun addTask(title: String, dueDay: Long, existingCategoryId: Long?, newCategory: String): Long =
        // One transaction: two adds naming the same new category must not both try to create it (the loser got id -1).
        db.withTransaction {
            val catId = if (newCategory.isNotBlank()) categoryId(newCategory) else existingCategoryId
            db.tasks().insert(Task(title = title.trim(), dueDay = dueDay, categoryId = catId))
        }

    suspend fun updateTask(id: Long, title: String, dueDay: Long, existingCategoryId: Long?, newCategory: String) {
        // One transaction, so a tick arriving from the assistant mid-edit is not overwritten by the stale row.
        db.withTransaction {
            val task = db.tasks().get(id) ?: return@withTransaction
            val catId = if (newCategory.isNotBlank()) categoryId(newCategory) else existingCategoryId
            db.tasks().update(task.copy(title = title.trim(), dueDay = dueDay, categoryId = catId))
            if (task.dueDay != dueDay) forgetOrder(listOf(id))
        }
    }

    /** Puts a deleted task back (same id), used by the Undo action. */
    suspend fun restore(task: Task) {
        db.tasks().restore(task)
    }

    suspend fun setDone(id: Long, done: Boolean, today: Long) {
        val changed = db.tasks().setDoneIfChanged(id, done, if (done) today else null)
        if (changed == 1) bumpAllTime(if (done) 1 else -1)
    }

    suspend fun delete(id: Long) = db.tasks().delete(id)

    // ---- order, bulk actions and undo ------------------------------------------------------------------------

    private fun bumpAllTime(delta: Int) {
        if (delta == 0) return
        synchronized(_allTimeDone) {
            val next = (_allTimeDone.value + delta).coerceAtLeast(0)
            _allTimeDone.value = next
            prefs.edit().putInt(KEY_ALL_TIME, next).apply()
        }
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

    /** A task that changes day loses its dragged place, so it arrives at the end of its new day. */
    private fun forgetOrder(ids: Collection<Long>) {
        val gone = ids.toSet()
        val next = _taskOrder.value.filter { it !in gone }
        if (next.size == _taskOrder.value.size) return
        orderBeforeMove = _taskOrder.value
        saveTaskOrder(next)
    }

    /** The order before the last move took places away, so that Undo can give them back. */
    private var orderBeforeMove: List<Long> = emptyList()

    /** [ids] are going back to their old day: give them their old places again. */
    private fun recallOrder(ids: Set<Long>) {
        val next = TaskOrder.reinsert(_taskOrder.value, orderBeforeMove, ids)
        if (next != _taskOrder.value) saveTaskOrder(next)
    }

    private fun saveTaskOrder(order: List<Long>) {
        _taskOrder.value = order
        prefs.edit().putString(KEY_TASK_ORDER, OrderCodec.encode(order)).apply()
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
        forgetOrder(rows.map { it.id })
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
            val movedBack = HashSet<Long>()
            for (row in rows) {
                val current = db.tasks().get(row.id)
                if (current != null && current.dueDay != row.dueDay) movedBack += row.id
                d += counterDelta(current, row)
                db.tasks().restore(row)
            }
            recallOrder(movedBack)
            d
        }
        bumpAllTime(delta)
    }

    // ---- sample data -----------------------------------------------------------------------------------------

    private fun idSet(key: String): Set<Long> =
        prefs.getString(key, null)?.split(',')?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()

    private val _sampleActive = MutableStateFlow(prefs.getBoolean(KEY_SAMPLE, false))
    /** True while the invented sample tasks are in the list (so Settings offers "Clear" instead of "Load"). */
    val sampleActive: StateFlow<Boolean> = _sampleActive

    /**
     * Fills an EMPTY task list with invented sample tasks and the bundled example study plan, remembering exactly which
     * tasks and categories it made so [clearSample] removes only those. Returns false (and does nothing) when the list
     * already has tasks, so sample data never mixes with real data.
     */
    suspend fun loadSample(today: Long): Boolean {
        val ok = db.withTransaction {
            if (_sampleActive.value || db.tasks().count() > 0) return@withTransaction false
            val existingCategories = db.categories().allIds().toSet()
            val ids = SampleData.categories.associateWith { categoryId(it) }
            db.tasks().insertAll(SampleData.build(today, ids))
            PlanLoader.load(appContext, db)
            val taskIds = db.tasks().allIds()
            val newCategories = db.categories().allIds().filter { it !in existingCategories }
            prefs.edit().putBoolean(KEY_SAMPLE, true)
                .putString(KEY_SAMPLE_TASKS, taskIds.joinToString(","))
                .putString(KEY_SAMPLE_CATEGORIES, newCategories.joinToString(","))
                .apply()
            true
        }
        if (ok) {
            val done = db.tasks().byIds(idSet(KEY_SAMPLE_TASKS).toList()).count { it.done }
            bumpAllTime(done)
            _sampleActive.value = true
        }
        return ok
    }

    /** Removes every sample task (and the categories the sample made, unless your own tasks use them). */
    suspend fun clearSample() {
        val taskIds = idSet(KEY_SAMPLE_TASKS).toList()
        val categoryIds = idSet(KEY_SAMPLE_CATEGORIES).toList()
        val done = db.withTransaction {
            val finished = taskIds.chunked(500).sumOf { chunk -> db.tasks().byIds(chunk).count { it.done } }
            taskIds.chunked(500).forEach { db.tasks().deleteByIds(it) }
            categoryIds.chunked(500).forEach { db.categories().deleteUnused(it) }
            finished
        }
        bumpAllTime(-done)
        prefs.edit().remove(KEY_SAMPLE).remove(KEY_SAMPLE_TASKS).remove(KEY_SAMPLE_CATEGORIES).apply()
        _sampleActive.value = false
    }

    private val _planOfferHidden = MutableStateFlow(prefs.getBoolean(KEY_PLAN_OFFER_HIDDEN, false))
    /** True once "Not now" was tapped on the list's study plan card. */
    val planOfferHidden: StateFlow<Boolean> = _planOfferHidden

    fun hidePlanOffer() {
        _planOfferHidden.value = true
        prefs.edit().putBoolean(KEY_PLAN_OFFER_HIDDEN, true).apply()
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
        forgetOrder(old.keys)
        old
    }

    suspend fun restoreDueDays(old: Map<Long, Long>) {
        db.withTransaction {
            for ((id, day) in old) {
                val t = db.tasks().get(id) ?: continue
                db.tasks().update(t.copy(dueDay = day))
            }
            recallOrder(old.keys)
        }
    }

    companion object {
        const val KEY_ALL_TIME = "all_time_done"
        const val KEY_TASK_ORDER = "task_order"
        const val KEY_CATEGORY_ORDER = "category_order"
        const val KEY_PLAN_OFFER_HIDDEN = "plan_offer_hidden"
        const val KEY_SAMPLE = "sample_active"
        const val KEY_SAMPLE_TASKS = "sample_task_ids"
        const val KEY_SAMPLE_CATEGORIES = "sample_category_ids"

        private var allTimeFlow: MutableStateFlow<Int>? = null

        @Synchronized
        private fun sharedAllTime(prefs: SharedPreferences): MutableStateFlow<Int> =
            allTimeFlow ?: MutableStateFlow(prefs.getInt(KEY_ALL_TIME, 0)).also { allTimeFlow = it }

        /** The saved same-day task order, for code that lists tasks without a Repository (reminders). */
        fun loadTaskOrder(context: Context): List<Long> = OrderCodec.decode(
            context.applicationContext.getSharedPreferences("stats", Context.MODE_PRIVATE).getString(KEY_TASK_ORDER, null),
        )
    }
}
