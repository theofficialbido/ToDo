package app.todo.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/** Runs the shipped migration on real SQLite and compares the result with the schema Room exported. */
class MigrationTest {
    /** The tables as version 1 made them: version 2 without the study-plan columns. */
    private val version1 = listOf(
        "CREATE TABLE categories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)",
        "CREATE UNIQUE INDEX index_categories_name ON categories (name)",
        "CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, " +
            "dueDay INTEGER NOT NULL, categoryId INTEGER, done INTEGER NOT NULL, completedDay INTEGER)",
    )

    private fun Connection.run(sql: String) = createStatement().use { it.execute(sql); Unit }

    /** name -> "TYPE" or "TYPE NOT NULL" for each column of [table]. */
    private fun Connection.columns(table: String): Map<String, String> = createStatement().use { s ->
        val rows = s.executeQuery("PRAGMA table_info($table)")
        buildMap {
            while (rows.next()) {
                put(rows.getString("name"), rows.getString("type") + if (rows.getInt("notnull") == 1) " NOT NULL" else "")
            }
        }
    }

    private fun Connection.indexes(): Set<String> = createStatement().use { s ->
        val rows = s.executeQuery("SELECT name FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL")
        buildSet { while (rows.next()) add(rows.getString(1)) }
    }

    @Test
    fun version1BecomesTheExportedVersion2AndKeepsItsTasks() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { sql ->
            version1.forEach { sql.run(it) }
            sql.run("INSERT INTO tasks (title, dueDay, done) VALUES ('kept', 20000, 0)")
            val db = Proxy.newProxyInstance(
                javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java),
            ) { _, method, args ->
                check(method.name == "execSQL") { "unexpected call ${method.name}" }
                sql.run(args[0] as String)
            } as SupportSQLiteDatabase

            AppDatabase.MIGRATION_1_2.migrate(db)

            val schema = JSONObject(File("schemas/app.todo.data.AppDatabase/2.json").readText()).getJSONObject("database")
            val entities = schema.getJSONArray("entities")
            val indexes = HashSet<String>()
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val fields = entity.getJSONArray("fields")
                val expected = (0 until fields.length()).map { fields.getJSONObject(it) }.associate {
                    it.getString("columnName") to
                        it.getString("affinity") + if (it.optBoolean("notNull")) " NOT NULL" else ""
                }
                assertEquals(expected, sql.columns(entity.getString("tableName")))
                val own = entity.getJSONArray("indices")
                for (n in 0 until own.length()) indexes += own.getJSONObject(n).getString("name")
            }
            assertEquals(indexes, sql.indexes())
            sql.createStatement().use {
                val row = it.executeQuery("SELECT title, planItemId FROM tasks")
                row.next()
                assertEquals("kept", row.getString(1))
                assertEquals(null, row.getString(2))
            }
        }
    }
}
