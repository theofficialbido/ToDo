package app.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleDataTest {
    @Test fun buildsBelievableMixOfTasks() {
        val ids = SampleData.categories.withIndex().associate { (i, n) -> n to (i + 1L) }
        val rows = SampleData.build(20_000L, ids)
        assertTrue(rows.size in 15..20)
        assertTrue(SampleData.categories.size in 3..4)
        assertTrue(rows.all { it.categoryId != null && it.title.isNotBlank() && it.planItemId == null })
        assertTrue(rows.any { it.dueDay == 20_000L && !it.done })
        assertTrue(rows.any { it.dueDay in 20_001L..20_006L && !it.done })
        assertTrue(rows.any { it.dueDay < 20_000L && !it.done })
        val done = rows.filter { it.done }
        assertTrue(done.size >= 3 && done.all { it.completedDay != null && it.completedDay!! <= 20_000L })
        assertEquals(rows.size, rows.map { it.title }.toSet().size)
    }
}
