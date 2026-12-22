package app.todo

import app.todo.data.PlanItem
import app.todo.data.StudyPlan
import app.todo.data.Task
import app.todo.data.TaskItem
import app.todo.data.computePlanProgress
import app.todo.data.groupTasks
import app.todo.data.planTaskTitle
import app.todo.data.planTasksToDetach
import app.todo.data.shiftedDates
import app.todo.data.weekStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class PlanTest {
    @Test
    fun phasesSortByNumberNotAsText() {
        val plan = StudyPlan(
            title = "p", start = "2026-10-17", end = "2026-10-17", phases = emptyList(), milestones = emptyList(),
            items = emptyList(), references = emptyMap(),
        )
        val tasks = listOf("P10", "P2", "P1").mapIndexed { i, p ->
            Task(id = i + 1L, title = p, dueDay = 1, planItemId = "a$i", phaseId = p)
        }
        assertEquals(listOf("P1", "P2", "P10"), computePlanProgress(tasks, plan, 1).phases.map { it.id })
    }

    @Test
    fun finishedTasksTheNewPlanAlsoHasStayLinked() {
        val plan = StudyPlan(
            title = "p", start = "2026-10-17", end = "2026-10-17", phases = emptyList(),
            milestones = emptyList(),
            items = listOf(PlanItem("w01-2026-10-17-0", "2026-10-17", "STUDY", 60, "Shells", emptyList(), 1, "P1")),
            references = emptyMap(),
        )
        fun done(id: Long, planId: String, title: String) =
            Task(id = id, title = title, dueDay = 1, done = true, planItemId = planId)
        val finished = listOf(
            done(1, "w01-2026-10-17-0", "Study 1h: Shells"),
            done(2, "w01-2026-10-17-0", "Study 1h: Another plan"),
            done(3, "ms-M9", "Milestone M9: gone"),
        )
        assertEquals(listOf(2L, 3L), planTasksToDetach(finished, plan))
    }

    private val plan: StudyPlan by lazy {
        StudyPlan.parse(File("src/main/assets/study_plan.json").readText(Charsets.UTF_8))
    }

    private fun day(iso: String) = LocalDate.parse(iso).toEpochDay()

    @Test
    fun bundledSamplePlanIsConsistent() {
        assertEquals(2, plan.phases.size)
        assertEquals(2, plan.milestones.size)
        assertEquals(3, plan.references.size)
        assertEquals(16, plan.items.size)
        assertEquals(18, plan.items.sumOf { it.minutes } / 60)
        assertEquals("2027-01-09", plan.start)
        assertEquals("2027-02-05", plan.end)
        // Ids are unique, dates are in range, every R-code resolves.
        assertEquals(plan.items.size, plan.items.map { it.id }.toSet().size)
        assertTrue(plan.items.all { it.date >= plan.start && it.date <= plan.end })
        assertTrue(plan.items.flatMap { it.refs }.all { it in plan.references })
        assertEquals("2027-02-05", plan.milestones.first { it.id == "EXAM" }.due)
        // First activity of the plan: a one-hour study session on the first Saturday.
        val first = plan.items.first()
        assertEquals("2027-01-09", first.date)
        assertEquals("STUDY", first.kind)
        assertEquals(60, first.minutes)
        assertEquals(listOf("R01"), first.refs)
        assertEquals("P1 Foundations", plan.categoryName("P1"))
        assertNotNull(plan.references["R01"]?.link?.takeIf { it.isNotBlank() })
    }

    @Test
    fun titlesNameKindAndHours() {
        assertEquals("Study 1h: Chapter one", planTaskTitle("STUDY", 60, "Chapter one"))
        assertEquals("Lab 1h 30m: Workshop", planTaskTitle("LAB", 90, "Workshop"))
        assertEquals("Light: Rest.", planTaskTitle("LIGHT", 0, "Rest."))
    }

    @Test
    fun weeksStartOnSaturday() {
        val sat = day("2026-10-17")
        assertEquals(sat, weekStart(sat))
        assertEquals(sat, weekStart(day("2026-10-21"))) // Wednesday
        assertEquals(sat, weekStart(day("2026-10-23"))) // Friday
        assertEquals(day("2026-10-24"), weekStart(day("2026-10-24")))
    }

    @Test
    fun shiftMovesUnfinishedTasksAndNeverIntoThePast() {
        val today = day("2026-11-01")
        val open = listOf(
            Task(id = 1, title = "a", dueDay = today - 30, planItemId = "a"),
            Task(id = 2, title = "b", dueDay = today + 3, planItemId = "b"),
        )
        val moved = shiftedDates(open, 2, today)
        assertEquals(today, moved[1])          // still in the past after +14 days -> today
        assertEquals(today + 3 + 14, moved[2])
    }

    @Test
    fun laterGroupHoldsOnlyFarAwayPlanTasks() {
        val today = 20_000L
        fun item(id: Long, due: Long, plan: Boolean) =
            TaskItem(Task(id = id, title = "t$id", dueDay = due, planItemId = if (plan) "p$id" else null), null)
        val g = groupTasks(
            listOf(
                item(1, today + 3, plan = true),   // upcoming
                item(2, today + 8, plan = true),   // later
                item(3, today + 30, plan = false), // ordinary far task stays upcoming
            ),
            today,
        )
        assertEquals(listOf(1L, 3L), g.upcoming.map { it.task.id })
        assertEquals(listOf(2L), g.later.map { it.task.id })
    }

    @Test
    fun progressCountsHoursPhasesAndMilestones() {
        val today = day("2026-10-19")
        fun t(id: Long, due: String, min: Int, done: Boolean, phase: String = "P1") = Task(
            id = id, title = "t$id", dueDay = day(due), done = done, planItemId = "i$id",
            kind = "LAB", plannedMinutes = min, phaseId = phase,
        )
        val tasks = listOf(
            t(1, "2026-10-17", 60, true),    // this week, done
            t(2, "2026-10-18", 120, false),  // this week, overdue? due before today -> overdue
            t(3, "2026-10-20", 120, false),  // this week, open
            t(4, "2026-10-31", 60, false),   // next week
            Task(
                id = 9, title = "m", dueDay = day("2026-11-12"), planItemId = "ms-M1", kind = Task.KIND_MILESTONE,
                plannedMinutes = 0, phaseId = "P1", done = true,
            ),
        )
        val p = computePlanProgress(tasks, plan, today)
        assertEquals(4, p.totalTasks)
        assertEquals(1, p.doneTasks)
        assertEquals(360, p.plannedMinutes)
        assertEquals(60, p.doneMinutes)
        assertEquals(1, p.overdueTasks)
        assertEquals(300, p.weekPlannedMinutes) // tasks 1-3 fall in Sat 17 - Fri 23 Oct
        assertEquals(60, p.weekDoneMinutes)
        val p1 = p.phases.single { it.id == "P1" }
        assertEquals(4, p1.totalTasks)
        assertFalse(p1.finished)
        assertTrue(p.milestones.single { it.id == "M1" }.done)
    }
}
