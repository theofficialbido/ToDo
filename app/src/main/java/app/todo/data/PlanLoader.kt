package app.todo.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/** What replacing the plan did to the task list. */
data class ReplaceOutcome(val added: Int, val removedOpen: Int, val keptDone: Int)

object PlanLoader {
    private const val ASSET = "study_plan.json"
    private const val IMPORTED = "study_plan_imported.json"

    @Volatile private var cached: StudyPlan? = null

    private fun importedFile(context: Context) = File(context.applicationContext.filesDir, IMPORTED)

    /** True when the user imported their own PDF; false while the bundled example plan is in use. */
    fun isImported(context: Context): Boolean = importedFile(context).exists()

    /** The plan in use: the imported one if there is one, otherwise the bundled example. Parsed once. */
    suspend fun plan(context: Context): StudyPlan = cached ?: withContext(Dispatchers.IO) {
        val file = importedFile(context)
        val imported = if (file.exists()) {
            runCatching { StudyPlan.parse(file.readText(Charsets.UTF_8)) }.getOrNull()
        } else null
        val plan = imported ?: context.applicationContext.assets.open(ASSET).bufferedReader(Charsets.UTF_8)
            .use { StudyPlan.parse(it.readText()) }
        cached = plan
        plan
    }

    /**
     * Creates a task for every plan activity and milestone that is not in the database yet.
     * Safe to run again: existing plan tasks (and their progress) are left alone.
     * Returns how many tasks were added.
     */
    suspend fun load(context: Context, db: AppDatabase): Int {
        val plan = plan(context)
        return withContext(Dispatchers.IO) { db.withTransaction { insertMissing(db, plan) } }
    }

    /**
     * Swaps the current plan for [plan]: unfinished tasks of the old plan are removed and finished ones are kept (still
     * linked when the new plan has the same activity, otherwise as ordinary completed tasks), then the new plan's other
     * tasks are created and the plan is stored.
     */
    suspend fun replaceWith(context: Context, db: AppDatabase, plan: StudyPlan): ReplaceOutcome =
        withContext(Dispatchers.IO) {
            val target = importedFile(context)
            val old = plan(context)
            val tmp = File(target.parentFile, "$IMPORTED.tmp")
            tmp.writeText(plan.toJson(), Charsets.UTF_8)
            try {
                val outcome = db.withTransaction {
                    // the old phases' categories, to drop the ones the swap leaves empty (nothing else deletes them)
                    val phaseCategories = db.tasks().openPlanTasks().mapNotNull { it.phaseId }.distinct()
                        .mapNotNull { db.categories().findByName(old.categoryName(it))?.id }
                    val removed = db.tasks().deleteOpenPlanTasks()
                    val finished = db.tasks().donePlanTasks()
                    planTasksToDetach(finished, plan).chunked(500).forEach { db.tasks().detachPlanTasks(it) }
                    val added = insertMissing(db, plan)
                    db.categories().deleteUnused(phaseCategories)
                    ReplaceOutcome(added, removed, finished.size)
                }
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                cached = plan
                outcome
            } finally {
                tmp.delete()
            }
        }

    private suspend fun insertMissing(db: AppDatabase, plan: StudyPlan): Int {
        val existing = db.tasks().planIds().toHashSet()

        val categoryIds = HashMap<String, Long>()
        suspend fun categoryFor(phaseId: String): Long {
            categoryIds[phaseId]?.let { return it }
            val name = plan.categoryName(phaseId)
            val id = db.categories().findByName(name)?.id ?: db.categories().insert(Category(name = name))
            categoryIds[phaseId] = id
            return id
        }

        val fresh = ArrayList<Task>()
        for (item in plan.items) {
            if (item.id in existing) continue
            fresh += Task(
                title = planTaskTitle(item.kind, item.minutes, item.text),
                dueDay = LocalDate.parse(item.date).toEpochDay(),
                categoryId = categoryFor(item.phaseId),
                planItemId = item.id,
                kind = item.kind,
                plannedMinutes = item.minutes,
                refs = item.refs.joinToString(",").ifEmpty { null },
                weekNo = item.weekNo,
                phaseId = item.phaseId,
            )
        }
        for (m in plan.milestones) {
            val id = "ms-${m.id}"
            if (id in existing) continue
            // A milestone belongs to the phase whose activities end on or just before its due date.
            val phaseId = plan.items.lastOrNull { it.date <= m.due }?.phaseId ?: "P0"
            fresh += Task(
                title = milestoneTitle(m.id, m.doneWhen),
                dueDay = LocalDate.parse(m.due).toEpochDay(),
                categoryId = categoryFor(phaseId),
                planItemId = id,
                kind = Task.KIND_MILESTONE,
                plannedMinutes = 0,
                weekNo = m.week,
                phaseId = phaseId,
            )
        }
        db.tasks().insertAll(fresh)
        return fresh.size
    }
}
