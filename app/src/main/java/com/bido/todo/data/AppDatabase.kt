package com.bido.todo.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Task::class, Category::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun categories(): CategoryDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        /** v2 adds the study-plan columns; existing tasks keep working and simply have them null. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN planItemId TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN kind TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN plannedMinutes INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN refs TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN weekNo INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN phaseId TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_tasks_planItemId ON tasks (planItemId)")
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "todo.db")
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}
