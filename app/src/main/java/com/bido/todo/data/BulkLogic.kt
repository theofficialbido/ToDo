package com.bido.todo.data

/** What a bulk action is about to touch, for the confirmation text. */
data class BulkSummary(val total: Int, val open: Int, val done: Int, val plan: Int)

fun bulkSummary(tasks: List<Task>): BulkSummary = BulkSummary(
    total = tasks.size,
    open = tasks.count { !it.done },
    done = tasks.count { it.done },
    plan = tasks.count { it.isPlan },
)

private fun tasksWord(n: Int) = if (n == 1) "1 task" else "$n tasks"

/** "Delete 5 tasks?" and what is in them, so a big selection is never deleted blind. */
fun BulkSummary.deleteTitle(): String = "Delete ${tasksWord(total)}?"

fun BulkSummary.deleteMessage(): String {
    val parts = buildList {
        if (open > 0) add("$open not done")
        if (done > 0) add("$done completed")
    }
    val plan = if (this.plan > 0) " ${if (this.plan == 1) "1 is" else "${this.plan} are"} from your study plan." else ""
    return parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "." + plan + " You can undo this right after."
}

/** The tasks a "set done" action would really change (the rest are already in that state). */
fun tasksToChange(tasks: List<Task>, done: Boolean): List<Task> = tasks.filter { it.done != done }

/** True when every selected task is finished, so the bar offers "Reopen" instead of "Complete". */
fun allDone(tasks: List<Task>): Boolean = tasks.isNotEmpty() && tasks.all { it.done }

/** "3 tasks completed", "2 tasks completed (1 already done)". */
fun doneMessage(changed: Int, skipped: Int, done: Boolean): String {
    val verb = if (done) "completed" else "reopened"
    val note = if (done) "already done" else "not done"
    return when {
        changed == 0 -> "Nothing to change ($note)"
        skipped == 0 -> "${tasksWord(changed)} $verb"
        else -> "${tasksWord(changed)} $verb ($skipped $note)"
    }
}

fun deletedMessage(count: Int): String = "${tasksWord(count)} deleted"

fun movedDateMessage(count: Int, label: String): String = "${tasksWord(count)} moved to $label"

fun movedCategoryMessage(count: Int, name: String?): String =
    if (name == null) "${tasksWord(count)} set to no category" else "${tasksWord(count)} moved to $name"

/**
 * Undo bookkeeping for the all-time finished counter. Undo puts back the rows as they were; the counter must follow
 * the rows that are finished now versus before. A row that is gone now (a delete being undone) changes nothing,
 * because deleting never lowers the counter.
 */
fun counterDelta(current: Task?, prior: Task): Int = when {
    current == null -> 0
    current.done == prior.done -> 0
    prior.done -> 1
    else -> -1
}
