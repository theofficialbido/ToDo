package com.bido.todo.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories", indices = [Index(value = ["name"], unique = true)])
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

/**
 * Dates are stored as epoch days (LocalDate.toEpochDay()).
 * The plan* columns are only set for tasks that came from the bundled study plan.
 */
@Entity(tableName = "tasks", indices = [Index(value = ["planItemId"], unique = true)])
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueDay: Long,
    val categoryId: Long? = null,
    val done: Boolean = false,
    val completedDay: Long? = null,
    /** Stable id from the plan JSON ("w01-2026-10-17-0", "ms-M1"); null for ordinary tasks. */
    val planItemId: String? = null,
    /** STUDY, LAB, PROJECT, PRACTICE, REVIEW, LIGHT, EXAM or MILESTONE. */
    val kind: String? = null,
    val plannedMinutes: Int? = null,
    /** Comma separated reference codes, e.g. "R01,R02". */
    val refs: String? = null,
    val weekNo: Int? = null,
    val phaseId: String? = null,
) {
    val isPlan: Boolean get() = planItemId != null
    val isMilestone: Boolean get() = kind == KIND_MILESTONE
    val refList: List<String> get() = refs?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    companion object {
        const val KIND_MILESTONE = "MILESTONE"
    }
}

data class TaskItem(
    @Embedded val task: Task,
    @ColumnInfo(name = "categoryName") val categoryName: String?,
)
