package com.bido.todo.assistant

import com.bido.todo.data.Task
import com.bido.todo.data.TaskItem
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantJsonTest {
    private fun item(id: Long, day: Long, done: Boolean = false, cat: String? = null, kind: String? = null) =
        TaskItem(Task(id = id, title = "t$id", dueDay = day, done = done, kind = kind), cat)

    private val items = listOf(
        item(3, 20_002), item(1, 20_001), item(2, 20_001, done = true), item(4, 20_010, cat = "Work", kind = "STUDY"),
    )

    @Test
    fun hidesDoneByDefaultAndSortsByDayThenId() {
        assertEquals(listOf(1L, 3L, 4L), AssistantJson.select(items, TaskFilter()).map { it.task.id })
        assertEquals(listOf(1L, 2L, 3L, 4L), AssistantJson.select(items, TaskFilter(includeDone = true)).map { it.task.id })
    }

    @Test
    fun appliesInclusiveDayRange() {
        val got = AssistantJson.select(items, TaskFilter(fromDay = 20_002, toDay = 20_010)).map { it.task.id }
        assertEquals(listOf(3L, 4L), got)
    }

    @Test
    fun shapesTasksAsJson() {
        val arr = JSONArray(AssistantJson.tasksJson(listOf(item(4, 20_010, cat = "Work", kind = "STUDY"), item(1, 20_001))))
        val a = arr.getJSONObject(0)
        assertEquals(4L, a.getLong("id"))
        assertEquals(20_010L, a.getLong("dueDay"))
        assertEquals("2024-10-14", a.getString("date"))
        assertEquals("Work", a.getString("category"))
        assertEquals("STUDY", a.getString("kind"))
        val b = arr.getJSONObject(1)
        assertTrue(b.isNull("category"))
        assertFalse(b.has("kind"))
        assertFalse(b.getBoolean("done"))
    }

    @Test
    fun shapesCategoriesAndIds() {
        val arr = JSONArray(AssistantJson.categoriesJson(listOf(1L to "Work", 2L to "Uni")))
        assertEquals("Uni", arr.getJSONObject(1).getString("name"))
        assertEquals(9L, org.json.JSONObject(AssistantJson.idJson(9)).getLong("id"))
    }
}
