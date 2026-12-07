package com.bido.todo.notify

import com.bido.todo.data.Task
import java.time.DayOfWeek
import java.time.LocalDate

/** What a reminder says. Kept free of Android so the wording can be unit tested. */
data class Digest(val title: String, val text: String, val lines: List<String>)

private const val MAX_LINES = 5

private fun tasks(n: Int) = "$n task${if (n == 1) "" else "s"}"

/** Today's tasks first, then older ones marked as overdue, cut off so the notification stays readable. */
private fun taskLines(dueToday: List<Task>, overdue: List<Task>): List<String> {
    val all = dueToday.map { it.title } + overdue.map { "Overdue: ${it.title}" }
    return if (all.size <= MAX_LINES) all else all.take(MAX_LINES) + "...and ${all.size - MAX_LINES} more"
}

/** The morning list: what needs doing today. [open] is every unfinished task due today or earlier. */
fun morningDigest(open: List<Task>, today: LocalDate): Digest {
    val (dueToday, overdue) = open.partition { it.dueDay == today.toEpochDay() }
    val thursday = today.dayOfWeek == DayOfWeek.THURSDAY
    val title = when {
        open.isEmpty() -> "Nothing due today"
        dueToday.isEmpty() -> "${overdue.size} overdue task${if (overdue.size == 1) "" else "s"}"
        overdue.isEmpty() -> "Today: ${tasks(dueToday.size)}"
        else -> "Today: ${tasks(dueToday.size)} (+${overdue.size} overdue)"
    }
    return Digest(
        title = title,
        text = (dueToday.firstOrNull() ?: overdue.firstOrNull())?.title ?: if (thursday) "Review the week" else "Open ToDo",
        lines = taskLines(dueToday, overdue) + if (thursday) listOf("Thursday: review the week and tick your hours.") else emptyList(),
    )
}

/** The end-of-day summary: what did not get done. [open] is every unfinished task due today or earlier. */
fun eveningDigest(open: List<Task>, today: Long): Digest {
    val (dueToday, overdue) = open.partition { it.dueDay == today }
    val title = when {
        open.isEmpty() -> "Everything done today"
        dueToday.isEmpty() -> "Still overdue: ${tasks(overdue.size)}"
        overdue.isEmpty() -> "Not done today: ${tasks(dueToday.size)}"
        else -> "Not done today: ${tasks(dueToday.size)} (+${overdue.size} overdue)"
    }
    return Digest(
        title = title,
        text = (dueToday.firstOrNull() ?: overdue.firstOrNull())?.title ?: "Nothing left on your list",
        lines = taskLines(dueToday, overdue),
    )
}
