package app.todo.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.sql.DriverManager

/** The statement that decides whether ticking a task changes the all-time count, run on real SQLite. */
class SetDoneSqlTest {
    @Test
    fun onlyTheCallThatChangesTheTaskReportsARow() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use {
                it.execute("CREATE TABLE tasks (id INTEGER PRIMARY KEY, done INTEGER NOT NULL, completedDay INTEGER)")
                it.execute("INSERT INTO tasks VALUES (1, 0, NULL)")
            }
            fun setDone(id: Long, done: Boolean): Int {
                // Room's named parameters, in the order they appear
                val sql = SET_DONE_IF_CHANGED.replace(Regex(":\\w+"), "?")
                db.prepareStatement(sql).use {
                    it.setInt(1, if (done) 1 else 0)
                    it.setObject(2, if (done) 5 else null)
                    it.setLong(3, id)
                    it.setInt(4, if (done) 1 else 0)
                    return it.executeUpdate()
                }
            }
            assertEquals(1, setDone(1, true))
            assertEquals(0, setDone(1, true))
            assertEquals(1, setDone(1, false))
            assertEquals(0, setDone(1, false))
            assertEquals(0, setDone(2, true))
        }
    }
}
