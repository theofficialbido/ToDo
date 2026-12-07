package com.bido.todo.assistant

import com.bido.todo.data.TaskItem
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Which tasks listTasks returns. Days are epoch days, inclusive; null means no limit on that side. */
data class TaskFilter(
    val fromDay: Long? = null,
    val toDay: Long? = null,
    val includeDone: Boolean = false,
    /** Accepted for the contract, but every task in this app has a due day, so it changes nothing. */
    val includeUndated: Boolean = true,
)

/** Pure filtering and JSON shaping for [AssistantProvider], kept apart from Android so it can be unit tested. */
object AssistantJson {
    /** Applies [filter], then sorts by due day and id. */
    fun select(items: List<TaskItem>, filter: TaskFilter): List<TaskItem> =
        items.filter { item ->
            val day = item.task.dueDay
            (filter.includeDone || !item.task.done) &&
                (filter.fromDay == null || day >= filter.fromDay) &&
                (filter.toDay == null || day <= filter.toDay)
        }.sortedWith(compareBy({ it.task.dueDay }, { it.task.id }))

    fun tasksJson(items: List<TaskItem>): String {
        val arr = JSONArray()
        for (item in items) {
            val t = item.task
            val obj = JSONObject()
                .put("id", t.id)
                .put("title", t.title)
                .put("dueDay", t.dueDay)
                .put("date", LocalDate.ofEpochDay(t.dueDay).toString())
                .put("category", item.categoryName ?: JSONObject.NULL)
                .put("done", t.done)
            // only study-plan tasks have a kind
            t.kind?.let { obj.put("kind", it) }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun categoriesJson(cats: List<Pair<Long, String>>): String {
        val arr = JSONArray()
        for ((id, name) in cats) arr.put(JSONObject().put("id", id).put("name", name))
        return arr.toString()
    }

    fun idJson(id: Long): String = JSONObject().put("id", id).toString()
}
