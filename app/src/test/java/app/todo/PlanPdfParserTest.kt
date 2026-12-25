package app.todo

import org.junit.Assert.assertThrows
import app.todo.data.PlanImportException
import app.todo.data.PlanPdfParser
import app.todo.data.StudyPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlanPdfParserTest {
    private val sample = listOf(
        listOf(
            "Week 1", "| Sat 17 Oct - Fri 23 Oct 2026", "Basics: files | 5 h",
            "Sat 17 Oct", "3 h", "STUDY 1h", "R01", "Chapter one", "LAB 2h", "Exercises 4-8.",
            "Sun 18 Oct", "2 h", "LAB 2h", "Exercises 9-12.",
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
        assertEquals("Chapter one", items[0].text)
        assertEquals(120, items[1].minutes)
        assertEquals("2026-10-18", items[2].date)
        assertEquals("2026-10-17", r.plan.start)
        assertTrue(r.warnings.none { it.contains("add up") })
    }

    @Test
    fun warnsWhenWeekHoursDoNotAddUp() {
        val bad = listOf(sample[0].map { if (it == "Basics: files | 5 h") "Basics: files | 9 h" else it })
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


    /** A PDF with [count] compressed streams, each unpacking to a text block padded to [size] bytes. */
    private fun bomb(count: Int, size: Int): ByteArray {
        val content = ("BT (hello) Tj ET" + " ".repeat(size)).toByteArray()
        val packed = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.DeflaterOutputStream(out).use { it.write(content) }
        }.toByteArray()
        val pdf = java.io.ByteArrayOutputStream()
        pdf.write("%PDF-1.7\n".toByteArray())
        repeat(count) {
            pdf.write("1 0 obj << /Filter /FlateDecode >>\nstream\n".toByteArray())
            pdf.write(packed)
            pdf.write("endstream\nendobj\n".toByteArray())
        }
        return pdf.toByteArray()
    }

    @Test
    fun aStreamThatUnpacksHugeIsSkipped() {
        val e = assertThrows(PlanImportException::class.java) { PlanPdfParser.parse(bomb(1, 9 * 1024 * 1024)) }
        assertTrue(e.message!!.startsWith("No readable text"))
    }

    @Test
    fun tooMuchTextAltogetherIsRefused() {
        val e = assertThrows(PlanImportException::class.java) { PlanPdfParser.parse(bomb(3, 6 * 1024 * 1024)) }
        assertTrue(e.message!!.contains("too much text"))
    }
}
