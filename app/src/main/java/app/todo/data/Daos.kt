package app.todo.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** One statement, so two callers ticking the same task at once count it once: only the one that changes it gets 1. */
internal const val SET_DONE_IF_CHANGED =
    "UPDATE tasks SET done = :done, completedDay = :completedDay WHERE id = :id AND done != :done"

@Dao
interface TaskDao {
    @Query(SET_DONE_IF_CHANGED)
    suspend fun setDoneIfChanged(id: Long, done: Boolean, completedDay: Long?): Int

    @Query(
        "SELECT t.*, c.name AS categoryName FROM tasks t " +
            "LEFT JOIN categories c ON c.id = t.categoryId ORDER BY t.dueDay, t.id"
    )
    fun observeAll(): Flow<List<TaskItem>>

    @Query(
        "SELECT t.*, c.name AS categoryName FROM tasks t " +
            "LEFT JOIN categories c ON c.id = t.categoryId ORDER BY t.dueDay, t.id"
    )
    suspend fun allWithCategory(): List<TaskItem>

    @Insert
    suspend fun insert(task: Task): Long

    /** Undo puts a row back under its old id; REPLACE so a plan task re-created meanwhile does not crash it. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restore(task: Task): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(tasks: List<Task>): List<Long>

    @Update
    suspend fun update(task: Task)

    @Update
    suspend fun updateAll(tasks: List<Task>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): Task?

    @Query("SELECT * FROM tasks WHERE dueDay = :day")
    suspend fun onDay(day: Long): List<Task>

    @Query("SELECT id FROM tasks")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM tasks WHERE planItemId IS NOT NULL ORDER BY dueDay, id")
    fun observePlan(): Flow<List<Task>>

    @Query("SELECT planItemId FROM tasks WHERE planItemId IS NOT NULL")
    suspend fun planIds(): List<String>

    @Query("SELECT * FROM tasks WHERE planItemId IS NOT NULL AND done = 0")
    suspend fun openPlanTasks(): List<Task>

    @Query("DELETE FROM tasks WHERE planItemId IS NOT NULL AND done = 0")
    suspend fun deleteOpenPlanTasks(): Int

    @Query("SELECT * FROM tasks WHERE planItemId IS NOT NULL AND done = 1")
    suspend fun donePlanTasks(): List<Task>

    /** Finished plan tasks the new plan no longer has stay as ordinary completed tasks. */
    @Query(
        "UPDATE tasks SET planItemId = NULL, kind = NULL, plannedMinutes = NULL, refs = NULL, " +
            "weekNo = NULL, phaseId = NULL WHERE id IN (:ids)"
    )
    suspend fun detachPlanTasks(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM tasks WHERE planItemId IS NOT NULL AND done = 0")
    suspend fun countOpenPlan(): Int

    @Query("SELECT COUNT(*) FROM tasks WHERE planItemId IS NOT NULL AND done = 1")
    suspend fun countDonePlan(): Int

    @Query("SELECT * FROM tasks WHERE done = 0 AND dueDay <= :day ORDER BY dueDay, id")
    suspend fun openDueUpTo(day: Long): List<Task>

    @Query("SELECT * FROM tasks WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<Task>

    @Query("DELETE FROM tasks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM tasks")
    suspend fun count(): Int
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): Category?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: Category): Long

    @Query("SELECT id FROM categories")
    suspend fun allIds(): List<Long>

    /** Removes the given categories unless a task still uses them. */
    @Query("DELETE FROM categories WHERE id IN (:ids) AND id NOT IN (SELECT categoryId FROM tasks WHERE categoryId IS NOT NULL)")
    suspend fun deleteUnused(ids: List<Long>)
}
