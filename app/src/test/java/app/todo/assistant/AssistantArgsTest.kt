package app.todo.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AssistantArgsTest {
    private fun args(vararg extras: Pair<String, Any?>) = mapOf(*extras).let { m -> AssistantArgs { m[it] } }

    private fun refused(block: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java) { block() }
    }

    @Test
    fun acceptsWholeNumbersAndDefaultsWhatIsAbsent() {
        assertEquals(20_000L, args("dueDay" to 20_000).dueDay(today = 1))
        assertEquals(20_000L, args("dueDay" to 20_000L).dueDay(today = 1))
        assertEquals(1L, args().dueDay(today = 1))
        assertNull(args().long("fromDay"))
        assertEquals("", args().category())
        assertEquals("Buy milk", args("title" to "  Buy milk ").title())
    }

    @Test
    fun refusesDaysThatWouldCrashTheScreens() {
        refused { args("dueDay" to Long.MAX_VALUE).dueDay(today = 1) }
        refused { args("dueDay" to -100_000L).dueDay(today = 1) }
    }

    @Test
    fun refusesWrongTypesAndOversizedText() {
        refused { args("dueDay" to "2026-01-01").dueDay(today = 1) }
        refused { args("id" to "7").id() }
        refused { args().id() }
        refused { args("includeDone" to "yes").boolean("includeDone", false) }
        refused { args("title" to "   ").title() }
        refused { args("title" to 5).title() }
        refused { args("title" to "x".repeat(AssistantArgs.MAX_TITLE + 1)).title() }
        refused { args("category" to "x".repeat(AssistantArgs.MAX_CATEGORY + 1)).category() }
    }
}
