package com.bido.todo.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bido.todo.data.BannerStats
import com.bido.todo.data.Category
import com.bido.todo.data.Repository
import com.bido.todo.data.Task
import com.bido.todo.data.TaskGroups
import com.bido.todo.data.computeStats
import com.bido.todo.data.groupTasks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(app)

    /** Epoch day of today, re-checked every minute so the screen rolls over at midnight. */
    val today: StateFlow<Long> = flow {
        while (true) {
            emit(LocalDate.now().toEpochDay())
            delay(60_000)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LocalDate.now().toEpochDay())

    val groups: StateFlow<TaskGroups> = combine(repo.tasks, today) { items, t -> groupTasks(items, t) }
        .stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000),
            TaskGroups(emptyList(), emptyList(), emptyList(), emptyList()),
        )

    val stats: StateFlow<BannerStats> = combine(repo.tasks, today, repo.allTimeDone) { items, t, all ->
        computeStats(items.map { it.task }, t, all)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BannerStats(0, 0, 0))

    val categories: StateFlow<List<Category>> = repo.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addTask(title: String, dueDay: Long, categoryId: Long?, newCategory: String) {
        viewModelScope.launch { repo.addTask(title, dueDay, categoryId, newCategory) }
    }

    fun setDone(id: Long, done: Boolean) {
        viewModelScope.launch { repo.setDone(id, done, today.value) }
    }

    fun updateTask(id: Long, title: String, dueDay: Long, categoryId: Long?, newCategory: String) {
        viewModelScope.launch { repo.updateTask(id, title, dueDay, categoryId, newCategory) }
    }

    fun delete(task: Task) {
        viewModelScope.launch { repo.delete(task.id) }
    }

    fun restore(task: Task) {
        viewModelScope.launch { repo.restore(task) }
    }
}
