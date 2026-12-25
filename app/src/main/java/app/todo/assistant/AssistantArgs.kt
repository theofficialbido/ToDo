package app.todo.assistant

import java.time.LocalDate

/**
 * Checks the extras another app sends to [AssistantProvider]. A wrong type or an out-of-range value is refused with a
 * message instead of being read as 0 or stored: a due day outside the calendar would crash every screen that formats it.
 * [get] is the extras lookup, so this can be unit tested without Android.
 */
class AssistantArgs(private val get: (String) -> Any?) {
    /** A whole number (Long or Int), or null when absent. */
    fun long(key: String): Long? = when (val v = get(key)) {
        null -> null
        is Long -> v
        is Int -> v.toLong()
        else -> throw IllegalArgumentException("$key must be a whole number")
    }

    fun boolean(key: String, default: Boolean): Boolean = when (val v = get(key)) {
        null -> default
        is Boolean -> v
        else -> throw IllegalArgumentException("$key must be true or false")
    }

    /** Trimmed text of at most [max] characters; empty when absent. */
    private fun text(key: String, max: Int): String {
        val v = get(key) ?: return ""
        val s = (v as? String ?: throw IllegalArgumentException("$key must be text")).trim()
        require(s.length <= max) { "$key is longer than $max characters" }
        return s
    }

    fun title(): String = text("title", MAX_TITLE).also { require(it.isNotEmpty()) { "title is required" } }

    fun category(): String = text("category", MAX_CATEGORY)

    fun dueDay(today: Long): Long {
        val day = long("dueDay") ?: return today
        require(day in DAYS) { "dueDay must be between 1900-01-01 and 2100-12-31, as days since 1970-01-01" }
        return day
    }

    fun id(): Long = long("id") ?: throw IllegalArgumentException("id is required")

    companion object {
        const val MAX_TITLE = 500
        const val MAX_CATEGORY = 100
        private val DAYS = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(2100, 12, 31).toEpochDay()
    }
}
