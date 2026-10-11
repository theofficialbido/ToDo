package com.bido.todo.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

object PlanLoader {
    private const val ASSET = "study_plan.json"

    @Volatile private var cached: StudyPlan? = null

    /** The bundled plan, parsed once. */
    suspend fun plan(context: Context): StudyPlan = cached ?: withContext(Dispatchers.IO) {
        val text = context.applicationContext.assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        StudyPlan.parse(text).also { cached = it }
    }

    /**
     * Creates a task for every plan activity and milestone that is not in the database yet.
     * Safe to run again: existing plan tasks (and their progress) are left alone.
     * Returns how many tasks were added.
     */
    suspend fun load(context: Context, db: AppDatabase): Int {
        val plan = plan(context)
        return withContext(Dispatchers.IO) {
            db.withTransaction {
                val existing = db.tasks().planIds().toHashSet()

                val categoryIds = HashMap<String, Long>()
                suspend fun categoryFor(phaseId: String): Long {
                    return categoryIds.getOrPut(phaseId) {
                        val name = plan.categoryName(phaseId)
                        db.categories().findByName(name)?.id ?: db.categories().insert(Category(name = name))
                    }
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
                        title = "Milestone ${m.id}: ${m.doneWhen}",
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
                fresh.size
            }
        }
    }
}
