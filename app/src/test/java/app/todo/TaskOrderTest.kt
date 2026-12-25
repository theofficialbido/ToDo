package app.todo

import app.todo.data.Category
import app.todo.data.CategoryOrder
import app.todo.data.OrderCodec
import app.todo.data.Task
import app.todo.data.TaskItem
import app.todo.data.TaskOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskOrderTest {
    private fun item(id: Long, day: Long, done: Boolean = false) =
        TaskItem(Task(id = id, title = "t$id", dueDay = day, done = done), null)

    private fun ids(items: List<TaskItem>) = items.map { it.task.id }

    @Test
    fun codecRoundTripsAndIgnoresJunk() {
        assertEquals(listOf(3L, 1L, 2L), OrderCodec.decode(OrderCodec.encode(listOf(3L, 1L, 2L))))
        assertEquals(listOf(1L, 2L), OrderCodec.decode("1, x,,2,1"))
        assertEquals(emptyList<Long>(), OrderCodec.decode(null))
    }

    @Test
    fun noSavedOrderKeepsDueDayThenId() {
        val items = listOf(item(5, 11), item(2, 10), item(1, 10))
        assertEquals(listOf(5L, 2L, 1L), ids(TaskOrder.sort(items, emptyList()))) // untouched: the database already sorted
        assertEquals(listOf(1L, 2L, 5L), ids(TaskOrder.sort(items, listOf(99L))))
    }

    @Test
    fun savedOrderOnlyDecidesWithinADay() {
        val items = listOf(item(1, 10), item(2, 10), item(3, 10), item(4, 11))
        // The saved order lists 4 first, but it is due a day later so it stays after the day-10 tasks.
        assertEquals(listOf(3L, 1L, 2L, 4L), ids(TaskOrder.sort(items, listOf(4L, 3L, 1L, 2L))))
    }

    @Test
    fun newTasksGoToTheEndOfTheirDay() {
        val items = listOf(item(1, 10), item(2, 10), item(9, 10), item(8, 10))
        assertEquals(listOf(2L, 1L, 8L, 9L), ids(TaskOrder.sort(items, listOf(2L, 1L))))
    }

    @Test
    fun sortTasksMatchesSort() {
        val tasks = listOf(item(1, 10), item(2, 10)).map { it.task }
        assertEquals(listOf(2L, 1L), TaskOrder.sortTasks(tasks, listOf(2L, 1L)).map { it.id })
    }

    @Test
    fun moveClampsAndKeepsOthers() {
        assertEquals(listOf(2, 3, 1), TaskOrder.move(listOf(1, 2, 3), 0, 9))
        assertEquals(listOf(1, 2, 3), TaskOrder.move(listOf(1, 2, 3), 1, 1))
        assertEquals(listOf(1, 2, 3), TaskOrder.move(listOf(1, 2, 3), 7, 0))
    }

    @Test
    fun movingStopsAtAnotherDay() {
        val section = listOf(item(1, 10), item(2, 10), item(3, 11))
        assertTrue(TaskOrder.canMove(section, 1, 1))
        assertFalse(TaskOrder.canMove(section, 1, -1))
        assertFalse(TaskOrder.canMove(section, 2, 1)) // the next row is due a day later
        assertNull(TaskOrder.movedInDay(section, 2, 1))
        assertEquals(listOf(2L, 1L), TaskOrder.movedInDay(section, 1, 1))
    }

    @Test
    fun aLoneTaskOfADayCannotBeReordered() {
        val section = listOf(item(1, 10), item(2, 11), item(3, 11))
        assertFalse(TaskOrder.isReorderable(section, 1))
        assertTrue(TaskOrder.isReorderable(section, 2))
    }

    @Test
    fun reorderingASubsetKeepsTheTasksNotShown() {
        // A day has 1..5; a filtered view shows 2 and 4 and swaps them. 1, 3 and 5 stay put.
        assertEquals(listOf(1L, 4L, 3L, 2L, 5L), TaskOrder.reorderSubset(listOf(1L, 2L, 3L, 4L, 5L), listOf(4L, 2L)))
        assertEquals(listOf(1L, 2L), TaskOrder.reorderSubset(listOf(1L, 2L), listOf(1L, 2L, 99L)))
    }

    @Test
    fun mergeKeepsOtherDaysAndDropsGoneTasks() {
        val merged = TaskOrder.merge(order = listOf(7L, 8L, 1L, 2L, 99L), fullDayNew = listOf(2L, 1L), existing = setOf(1L, 2L, 7L, 8L))
        assertEquals(listOf(7L, 8L, 2L, 1L), merged)
        val items = listOf(item(1, 10), item(2, 10), item(7, 11), item(8, 11))
        assertEquals(listOf(2L, 1L, 7L, 8L), ids(TaskOrder.sort(items, merged)))
    }

    @Test
    fun deletedThenRestoredTaskComesBackAtTheEnd() {
        val order = TaskOrder.merge(listOf(1L, 2L, 3L), listOf(3L, 1L, 2L), existing = setOf(1L, 2L, 3L))
        // Task 1 is deleted and another reorder happens: 1 is forgotten.
        val afterDelete = TaskOrder.merge(order, listOf(3L, 2L), existing = setOf(2L, 3L))
        val restored = listOf(item(1, 10), item(2, 10), item(3, 10))
        assertEquals(listOf(3L, 2L, 1L), ids(TaskOrder.sort(restored, afterDelete)))
    }

    @Test
    fun categoriesFollowSavedOrderAndNewOnesGoLast() {
        val cats = listOf(Category(1, "A"), Category(2, "B"), Category(3, "C"))
        assertEquals(listOf(3L, 1L, 2L), CategoryOrder.ordered(cats, listOf(3L, 1L, 42L)).map { it.id })
        assertEquals(cats, CategoryOrder.ordered(cats, emptyList()))
        assertEquals(listOf(1L, 3L, 2L), CategoryOrder.moved(cats, 2, 1))
        assertEquals(listOf(1L, 2L, 3L), CategoryOrder.moved(cats, 1, -1))
    }

    @Test
    fun undoingAMoveGivesBackTheDraggedPlace() {
        val before = listOf(3L, 1L, 2L)
        assertEquals(before, TaskOrder.reinsert(listOf(1L, 2L), before, setOf(3L)))
        assertEquals(before, TaskOrder.reinsert(listOf(3L, 2L), before, setOf(1L)))
        assertEquals(before, TaskOrder.reinsert(emptyList(), before, setOf(1L, 2L, 3L)))
        // a task that never had a place is not given one
        assertEquals(listOf(1L), TaskOrder.reinsert(listOf(1L), before, setOf(9L)))
    }
}
