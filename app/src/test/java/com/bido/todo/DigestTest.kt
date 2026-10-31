package com.bido.todo

import com.bido.todo.data.Task
import com.bido.todo.notify.eveningDigest
import com.bido.todo.notify.morningDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DigestTest {
    private val saturday = LocalDate.of(2026, 10, 31)
    private val thursday = LocalDate.of(2026, 10, 29)
    private val day = saturday.toEpochDay()

    private fun task(title: String, dueDay: Long = day) = Task(title = title, dueDay = dueDay)

    @Test
    fun morningListsTodayThenOverdue() {
        val d = morningDigest(listOf(task("Old", day - 2), task("Laundry"), task("Lab")), saturday)
        assertEquals("Today: 2 tasks (+1 overdue)", d.title)
        assertEquals("Laundry", d.text)
        assertEquals(listOf("Laundry", "Lab", "Overdue: Old"), d.lines)
    }

    @Test
    fun morningWithOnlyOverdueStillNamesThem() {
        val d = morningDigest(listOf(task("Old", day - 1)), saturday)
        assertEquals("1 overdue task", d.title)
        assertEquals("Old", d.text)
        assertEquals(listOf("Overdue: Old"), d.lines)
    }

    @Test
    fun morningOnThursdayAddsTheReviewEvenWithAnEmptyList() {
        val d = morningDigest(emptyList(), thursday)
        assertEquals("Nothing due today", d.title)
        assertEquals("Review the week", d.text)
        assertEquals(listOf("Thursday: review the week and tick your hours."), d.lines)
    }

    @Test
    fun eveningSeparatesTodayFromOlderTasks() {
        val d = eveningDigest(listOf(task("Old", day - 3), task("Laundry")), day)
        assertEquals("Not done today: 1 task (+1 overdue)", d.title)
        assertEquals("Laundry", d.text)
        assertEquals(listOf("Laundry", "Overdue: Old"), d.lines)
    }

    @Test
    fun eveningWithTodayFinishedStillMentionsOverdue() {
        assertEquals("Still overdue: 2 tasks", eveningDigest(listOf(task("A", day - 1), task("B", day - 2)), day).title)
    }

    @Test
    fun eveningWithNothingLeft() {
        val d = eveningDigest(emptyList(), day)
        assertEquals("Everything done today", d.title)
        assertTrue(d.lines.isEmpty())
    }

    @Test
    fun longListsAreCutOff() {
        val d = eveningDigest((1..8).map { task("T$it") }, day)
        assertEquals(6, d.lines.size)
        assertEquals("...and 3 more", d.lines.last())
    }
}
