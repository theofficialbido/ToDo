package com.bido.mytasks

import com.bido.mytasks.data.Task
import com.bido.mytasks.data.TaskItem
import com.bido.mytasks.data.computeStats
import com.bido.mytasks.data.groupTasks
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsTest {
    private val today = 20_000L

    private fun t(id: Long, due: Long, done: Boolean = false, completed: Long? = null) =
        Task(id = id, title = "t$id", dueDay = due, done = done, completedDay = completed)

    @Test
    fun countsDueTodayAndDoneToday() {
        val tasks = listOf(
            t(1, today),
            t(2, today, done = true, completed = today),
            t(3, today + 3, done = true, completed = today),
            t(4, today - 1, done = true, completed = today - 1),
        )
        val s = computeStats(tasks, today, allTimeDone = 42)
        assertEquals(2, s.dueToday)
        assertEquals(2, s.doneToday)
        assertEquals(42, s.allTimeDone)
    }

    @Test
    fun groupsOpenTasksByDeadline() {
        val items = listOf(
            t(1, today - 2), t(2, today), t(3, today + 1), t(4, today, done = true, completed = today),
        ).map { TaskItem(it, null) }
        val g = groupTasks(items, today)
        assertEquals(listOf(1L), g.overdue.map { it.task.id })
        assertEquals(listOf(2L), g.today.map { it.task.id })
        assertEquals(listOf(3L), g.upcoming.map { it.task.id })
        assertEquals(listOf(4L), g.completed.map { it.task.id })
    }
}
