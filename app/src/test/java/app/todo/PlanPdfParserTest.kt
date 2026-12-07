package com.bido.todo

import com.bido.todo.data.PlanImportException
import com.bido.todo.data.PlanPdfParser
import com.bido.todo.data.StudyPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class PlanPdfParserTest {
    private val pdf = File(System.getProperty("user.home"), "OneDrive/Documents/Cyber Plan/Hands_On_Cyber_Study_Plan_v2.pdf")

    private val sample = listOf(
        listOf(
            "Week 1", "| Sat 17 Oct - Fri 23 Oct 2026", "Linux: files | 5 h",
            "Sat 17 Oct", "3 h", "STUDY 1h", "R01", "Command line basics", "LAB 2h", "Bandit levels 4-8.",
            "Sun 18 Oct", "2 h", "LAB 2h", "Bandit levels 9-12.",
            "Fri 23 Oct", "-", "OFF",
        ),
    )

    @Test
    fun parsesWeeksDaysAndActivities() {
        val r = PlanPdfParser.parsePages(sample)
        val items = r.plan.items
        assertEquals(3, items.size)
        assertEquals("2026-10-17", items[0].date)
        assertEquals(60, items[0].minutes)
        assertEquals(listOf("R01"), items[0].refs)
        assertEquals("Command line basics", items[0].text)
        assertEquals(120, items[1].minutes)
        assertEquals("2026-10-18", items[2].date)
        assertEquals("2026-10-17", r.plan.start)
        assertTrue(r.warnings.none { it.contains("add up") })
    }

    @Test
    fun warnsWhenWeekHoursDoNotAddUp() {
        val bad = listOf(sample[0].map { if (it == "Linux: files | 5 h") "Linux: files | 9 h" else it })
        val r = PlanPdfParser.parsePages(bad)
        assertTrue(r.warnings.any { it.contains("Week 1") && it.contains("add up") })
    }

    @Test
    fun rejectsNonPlanText() {
        try {
            PlanPdfParser.parsePages(listOf(listOf("Invoice", "Total 12.50")))
            fail("expected PlanImportException")
        } catch (e: PlanImportException) {
            assertTrue(e.message!!.contains("study plan"))
        }
    }

    @Test
    fun rejectsFilesThatAreNotPdfs() {
        try {
            PlanPdfParser.parse("hello world, not a pdf".toByteArray())
            fail("expected PlanImportException")
        } catch (e: PlanImportException) {
            assertTrue(e.message!!.contains("not a PDF"))
        }
    }

    @Test
    fun roundTripsThroughJson() {
        val plan = PlanPdfParser.parsePages(sample).plan
        val again = StudyPlan.parse(plan.toJson())
        assertEquals(plan.items, again.items)
        assertEquals(plan.title, again.title)
    }

    @Test
    fun parsesTheRealPdfLikeTheBundledJson() {
        if (!pdf.exists()) return // only runs on the author's machine
        val parsed = PlanPdfParser.parse(pdf.readBytes())
        val bundled = StudyPlan.parse(File("src/main/assets/study_plan.json").readText())
        assertEquals(bundled.items.size, parsed.plan.items.size)
        assertEquals(bundled.items.map { it.id to it.minutes }, parsed.plan.items.map { it.id to it.minutes })
        assertEquals(bundled.phases.size, parsed.plan.phases.size)
        assertEquals(bundled.milestones.map { it.id to it.due }, parsed.plan.milestones.map { it.id to it.due })
        assertEquals(bundled.references.keys, parsed.plan.references.keys)
    }
}
