package app.todo.data

import java.time.LocalDate

/** Plan tasks start as "Later" once they are more than this many days away. */
const val LATER_AFTER_DAYS = 7L

private val kindLabels = mapOf(
    "STUDY" to "Study", "LAB" to "Lab", "PROJECT" to "Project", "PRACTICE" to "Practice",
    "REVIEW" to "Review", "LIGHT" to "Light", "EXAM" to "Exam",
)

fun formatMinutes(minutes: Int): String = when {
    minutes <= 0 -> ""
    minutes % 60 == 0 -> "${minutes / 60}h"
    minutes < 60 -> "${minutes}m"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

/** "Study 1h: Command line basics" - the title a plan activity gets in the task list. */
fun kindLabel(kind: String): String = kindLabels[kind] ?: kind.lowercase().replaceFirstChar { it.uppercase() }

fun planTaskTitle(kind: String, minutes: Int, text: String): String {
    val label = kindLabel(kind)
    val hours = formatMinutes(minutes)
    return if (hours.isEmpty()) "$label: $text" else "$label $hours: $text"
}

// Full URLs, "www." addresses, and bare domains such as "example.com/book.php" as the plan PDF writes them.
private val linkRx = Regex(
    """(?<![@\w.-])(?:(?:https?://|www\.)[^\s<>()"']+|[a-z0-9][a-z0-9-]*(?:\.[a-z0-9-]+)*""" +
        """\.(?:com|org|net|io|dev|edu|gov|me|co|app|info|tech)\b(?:/[^\s<>()"']*)?)""",
    RegexOption.IGNORE_CASE,
)

/** Links mentioned in free text, in order, without trailing punctuation. */
fun findLinks(text: String): List<String> =
    linkRx.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }.distinct().toList()

/** A link as written in the plan, made openable. */
fun linkUrl(link: String): String = if (link.startsWith("http", ignoreCase = true)) link else "https://$link"

/** The title of a milestone's task. */
fun milestoneTitle(id: String, doneWhen: String): String = "Milestone $id: $doneWhen"

/**
 * Ids of the [finished] tasks to unlink when [plan] replaces their plan. A task the new plan also has (same plan id and
 * title) stays linked, so importing a corrected plan does not bring finished work back as open.
 */
fun planTasksToDetach(finished: List<Task>, plan: StudyPlan): List<Long> {
    val titles = plan.items.associate { it.id to planTaskTitle(it.kind, it.minutes, it.text) } +
        plan.milestones.associate { "ms-${it.id}" to milestoneTitle(it.id, it.doneWhen) }
    return finished.filter { titles[it.planItemId] != it.title }.map { it.id }
}

/**
 * The "Behind?" rule: every unfinished plan task moves later by [weeks] weeks, and nothing is left in the past.
 * Returns task id -> new due day.
 */
fun shiftedDates(open: List<Task>, weeks: Int, today: Long): Map<Long, Long> =
    open.associate { it.id to maxOf(it.dueDay + 7L * weeks, today) }

/** Epoch day of the Saturday that starts the plan week containing [day] (weeks run Sat-Fri). */
fun weekStart(day: Long): Long {
    val dow = LocalDate.ofEpochDay(day).dayOfWeek.value // Mon=1 .. Sun=7
    return day - ((dow + 1) % 7)
}

data class PhaseProgress(
    val id: String,
    val name: String,
    val start: Long?,
    val end: Long?,
    val totalTasks: Int,
    val doneTasks: Int,
    val plannedMinutes: Int,
    val doneMinutes: Int,
) {
    val started: Boolean get() = doneTasks > 0
    val finished: Boolean get() = totalTasks > 0 && doneTasks == totalTasks
    val fraction: Float get() = if (plannedMinutes > 0) doneMinutes / plannedMinutes.toFloat()
    else if (totalTasks > 0) doneTasks / totalTasks.toFloat() else 0f
}

data class MilestoneState(val id: String, val doneWhen: String, val due: Long, val done: Boolean)

data class PlanProgress(
    val totalTasks: Int,
    val doneTasks: Int,
    val plannedMinutes: Int,
    val doneMinutes: Int,
    val overdueTasks: Int,
    val weekPlannedMinutes: Int,
    val weekDoneMinutes: Int,
    val phases: List<PhaseProgress>,
    val milestones: List<MilestoneState>,
    val examDay: Long?,
)

/** Everything the Plan screen shows, computed from the plan tasks currently in the database. */
fun computePlanProgress(tasks: List<Task>, plan: StudyPlan, today: Long): PlanProgress {
    val activities = tasks.filter { it.isPlan && !it.isMilestone }
    val weekFrom = weekStart(today)
    val weekTo = weekFrom + 6
    val phaseIds = (plan.phases.map { it.id } + activities.mapNotNull { it.phaseId }).distinct()
        .sortedWith(compareBy({ it.removePrefix("P").toIntOrNull() ?: Int.MAX_VALUE }, { it }))

    val phases = phaseIds.mapNotNull { id ->
        val own = activities.filter { it.phaseId == id }
        if (own.isEmpty()) return@mapNotNull null
        PhaseProgress(
            id = id,
            name = plan.categoryName(id),
            start = own.minOf { it.dueDay },
            end = own.maxOf { it.dueDay },
            totalTasks = own.size,
            doneTasks = own.count { it.done },
            plannedMinutes = own.sumOf { it.plannedMinutes ?: 0 },
            doneMinutes = own.filter { it.done }.sumOf { it.plannedMinutes ?: 0 },
        )
    }

    val byMilestoneId = tasks.filter { it.isMilestone }.associateBy { it.planItemId?.removePrefix("ms-") }
    val milestones = plan.milestones.mapNotNull { m ->
        val t = byMilestoneId[m.id] ?: return@mapNotNull null
        MilestoneState(m.id, m.doneWhen, t.dueDay, t.done)
    }.sortedBy { it.due }

    val thisWeek = activities.filter { it.dueDay in weekFrom..weekTo }
    return PlanProgress(
        totalTasks = activities.size,
        doneTasks = activities.count { it.done },
        plannedMinutes = activities.sumOf { it.plannedMinutes ?: 0 },
        doneMinutes = activities.filter { it.done }.sumOf { it.plannedMinutes ?: 0 },
        overdueTasks = activities.count { !it.done && it.dueDay < today },
        weekPlannedMinutes = thisWeek.sumOf { it.plannedMinutes ?: 0 },
        weekDoneMinutes = thisWeek.filter { it.done }.sumOf { it.plannedMinutes ?: 0 },
        phases = phases,
        milestones = milestones,
        examDay = milestones.firstOrNull { it.id == "EXAM" }?.due,
    )
}
