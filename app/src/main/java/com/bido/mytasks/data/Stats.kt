package com.bido.mytasks.data

data class BannerStats(val dueToday: Int, val doneToday: Int, val allTimeDone: Int)

/** Tasks due today (finished or not), tasks completed today (whatever their deadline), and the lifetime counter. */
fun computeStats(tasks: List<Task>, today: Long, allTimeDone: Int): BannerStats = BannerStats(
    dueToday = tasks.count { it.dueDay == today },
    doneToday = tasks.count { it.done && it.completedDay == today },
    allTimeDone = allTimeDone,
)

data class TaskGroups(
    val overdue: List<TaskItem>,
    val today: List<TaskItem>,
    val upcoming: List<TaskItem>,
    val completed: List<TaskItem>,
)

fun groupTasks(items: List<TaskItem>, today: Long): TaskGroups {
    val open = items.filter { !it.task.done }
    return TaskGroups(
        overdue = open.filter { it.task.dueDay < today },
        today = open.filter { it.task.dueDay == today },
        upcoming = open.filter { it.task.dueDay > today },
        completed = items.filter { it.task.done }
            .sortedByDescending { it.task.completedDay ?: 0L }
            .take(50),
    )
}
