package com.bido.todo

import com.bido.todo.data.Task
import com.bido.todo.data.allDone
import com.bido.todo.data.bulkSummary
import com.bido.todo.data.counterDelta
import com.bido.todo.data.deleteMessage
import com.bido.todo.data.deleteTitle
import com.bido.todo.data.deletedMessage
import com.bido.todo.data.doneMessage
import com.bido.todo.data.movedCategoryMessage
import com.bido.todo.data.movedDateMessage
import com.bido.todo.data.tasksToChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkLogicTest {
    private fun t(id: Long, done: Boolean = false, plan: Boolean = false) =
        Task(id = id, title = "t$id", dueDay = 1, done = done, planItemId = if (plan) "p$id" else null)

    @Test
    fun summaryCountsOpenDoneAndPlan() {
        val s = bulkSummary(listOf(t(1), t(2), t(3, done = true), t(4, plan = true)))
        assertEquals(4, s.total); assertEquals(3, s.open); assertEquals(1, s.done); assertEquals(1, s.plan)
        assertEquals("Delete 4 tasks?", s.deleteTitle())
        assertEquals("3 not done, 1 completed. 1 is from your study plan. You can undo this right after.", s.deleteMessage())
    }

    @Test
    fun deleteTextHandlesSingularAndPlural() {
        assertEquals("Delete 1 task?", bulkSummary(listOf(t(1))).deleteTitle())
        assertEquals("1 completed. You can undo this right after.", bulkSummary(listOf(t(1, done = true))).deleteMessage())
        assertEquals(
            "2 not done. 2 are from your study plan. You can undo this right after.",
            bulkSummary(listOf(t(1, plan = true), t(2, plan = true))).deleteMessage(),
        )
    }

    @Test
    fun onlyTasksInTheOtherStateChange() {
        val rows = listOf(t(1), t(2, done = true), t(3))
        assertEquals(listOf(1L, 3L), tasksToChange(rows, done = true).map { it.id })
        assertEquals(listOf(2L), tasksToChange(rows, done = false).map { it.id })
    }

    @Test
    fun allDoneNeedsEveryTaskFinished() {
        assertTrue(allDone(listOf(t(1, done = true), t(2, done = true))))
        assertFalse(allDone(listOf(t(1, done = true), t(2))))
        assertFalse(allDone(emptyList()))
    }

    @Test
    fun resultMessages() {
        assertEquals("3 tasks completed", doneMessage(3, 0, true))
        assertEquals("1 task completed (2 already done)", doneMessage(1, 2, true))
        assertEquals("Nothing to change (already done)", doneMessage(0, 2, true))
        assertEquals("2 tasks reopened", doneMessage(2, 0, false))
        assertEquals("1 task deleted", deletedMessage(1))
        assertEquals("5 tasks moved to tomorrow", movedDateMessage(5, "tomorrow"))
        assertEquals("2 tasks moved to Work", movedCategoryMessage(2, "Work"))
        assertEquals("2 tasks set to no category", movedCategoryMessage(2, null))
    }

    @Test
    fun undoMovesTheCounterOnlyForRowsWhoseDoneFlagDiffers() {
        // Completed, then undone: the row is done now but was not before, so the counter goes down.
        assertEquals(-1, counterDelta(current = t(1, done = true), prior = t(1)))
        // Reopened, then undone: up.
        assertEquals(1, counterDelta(current = t(1), prior = t(1, done = true)))
        // Unchanged rows (a date move) and deleted rows leave it alone, because deleting never lowers the counter.
        assertEquals(0, counterDelta(current = t(1), prior = t(1)))
        assertEquals(0, counterDelta(current = null, prior = t(1, done = true)))
    }
}
