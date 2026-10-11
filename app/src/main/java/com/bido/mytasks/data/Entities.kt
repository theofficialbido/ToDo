package com.bido.mytasks.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories", indices = [Index(value = ["name"], unique = true)])
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

/** Dates are stored as epoch days (LocalDate.toEpochDay()). */
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueDay: Long,
    val categoryId: Long? = null,
    val done: Boolean = false,
    val completedDay: Long? = null,
)

data class TaskItem(
    @Embedded val task: Task,
    @ColumnInfo(name = "categoryName") val categoryName: String?,
)
