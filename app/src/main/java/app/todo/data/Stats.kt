package app.todo.data

data class BannerStats(val dueToday: Int, val doneToday: Int, val allTimeDone: Int)

/** Finished tasks among those due today: the "X of Y done" numerator, never more than Y. */
fun doneDueToday(tasks: List<Task>, today: Long): Int = tasks.count { it.dueDay == today && it.done }

/** Tasks due today (finished or not), tasks completed today (whatever their deadline), and the lifetime counter. */
fun computeStats(tasks: List<Task>, today: Long, allTimeDone: Int): BannerStats = BannerStats(
    dueToday = tasks.count { it.dueDay == today },
    doneToday = tasks.count { it.done && it.completedDay == today },
    allTimeDone = allTimeDone,
)

/** How many finished tasks the list keeps, newest first. */
const val COMPLETED_SHOWN = 50

data class TaskGroups(
    val overdue: List<TaskItem>,
    val today: List<TaskItem>,
    val upcoming: List<TaskItem>,
    /** Study-plan tasks more than a week away, kept out of Upcoming so it stays readable. */
    val later: List<TaskItem>,
    val completed: List<TaskItem>,
) {
    companion object {
        val Empty = TaskGroups(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}

fun groupTasks(items: List<TaskItem>, today: Long): TaskGroups {
    val open = items.filter { !it.task.done }
    val future = open.filter { it.task.dueDay > today }
    fun TaskItem.isLater() = task.isPlan && task.dueDay > today + LATER_AFTER_DAYS
    return TaskGroups(
        overdue = open.filter { it.task.dueDay < today },
        today = open.filter { it.task.dueDay == today },
        upcoming = future.filter { !it.isLater() },
        later = future.filter { it.isLater() },
        completed = items.filter { it.task.done }
            .sortedByDescending { it.task.completedDay ?: 0L }
            .take(COMPLETED_SHOWN),
    )
}
