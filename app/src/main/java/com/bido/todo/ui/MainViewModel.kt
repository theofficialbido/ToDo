package com.bido.todo.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bido.todo.data.BannerStats
import com.bido.todo.data.Category
import com.bido.todo.data.PlanProgress
import com.bido.todo.data.Repository
import com.bido.todo.data.StudyPlan
import com.bido.todo.data.Task
import com.bido.todo.data.TaskGroups
import com.bido.todo.data.computePlanProgress
import com.bido.todo.data.computeStats
import com.bido.todo.data.groupTasks
import com.bido.todo.notify.ReminderPrefs
import com.bido.todo.notify.Reminders
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** What the Behind? action did, so the screen can offer Undo. */
data class ShiftResult(val weeks: Int, val moved: Int, val old: Map<Long, Long>)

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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskGroups.Empty)

    val stats: StateFlow<BannerStats> = combine(repo.tasks, today, repo.allTimeDone) { items, t, all ->
        computeStats(items.map { it.task }, t, all)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BannerStats(0, 0, 0))

    val categories: StateFlow<List<Category>> = repo.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---- study plan ------------------------------------------------------------------------------------------

    private val _plan = MutableStateFlow<StudyPlan?>(null)
    /** The bundled plan's metadata (phases, references...), null until it has been read from assets. */
    val plan: StateFlow<StudyPlan?> = _plan

    /** Null while the database is still being read; then true once any plan task exists. */
    val planLoaded: StateFlow<Boolean?> = repo.planTasks.map<List<Task>, Boolean?> { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val planProgress: StateFlow<PlanProgress?> = combine(repo.planTasks, _plan, today) { tasks, plan, t ->
        if (plan == null || tasks.isEmpty()) null else computePlanProgress(tasks, plan, t)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _reminderEnabled = MutableStateFlow(ReminderPrefs.enabled(app))
    val reminderEnabled: StateFlow<Boolean> = _reminderEnabled
    private val _reminderHour = MutableStateFlow(ReminderPrefs.hour(app))
    val reminderHour: StateFlow<Int> = _reminderHour

    init {
        viewModelScope.launch { _plan.value = runCatching { repo.plan() }.getOrNull() }
        Reminders.apply(app) // keeps the schedule alive after app updates
    }

    fun loadPlan(onDone: (Int) -> Unit) {
        if (_loading.value) return
        viewModelScope.launch {
            _loading.value = true
            val added = runCatching { repo.loadPlan() }.getOrDefault(-1)
            _loading.value = false
            onDone(added)
        }
    }

    fun shiftPlan(weeks: Int, onDone: (ShiftResult) -> Unit) {
        viewModelScope.launch {
            val old = repo.shiftPlan(weeks, today.value)
            onDone(ShiftResult(weeks, old.size, old))
        }
    }

    fun undoShift(result: ShiftResult) {
        viewModelScope.launch { repo.restoreDueDays(result.old) }
    }

    fun setReminder(enabled: Boolean, hour: Int) {
        val app = getApplication<Application>()
        ReminderPrefs.save(app, enabled, hour)
        _reminderEnabled.value = enabled
        _reminderHour.value = hour
        Reminders.apply(app)
    }

    fun sendTestReminder() {
        val app = getApplication<Application>()
        viewModelScope.launch { Reminders.post(app, always = true) }
    }

    // ---- tasks -----------------------------------------------------------------------------------------------

    fun addTask(title: String, dueDay: Long, categoryId: Long?, newCategory: String) {
        viewModelScope.launch { repo.addTask(title, dueDay, categoryId, newCategory) }
    }

    fun updateTask(id: Long, title: String, dueDay: Long, categoryId: Long?, newCategory: String) {
        viewModelScope.launch { repo.updateTask(id, title, dueDay, categoryId, newCategory) }
    }

    fun setDone(id: Long, done: Boolean) {
        viewModelScope.launch { repo.setDone(id, done, today.value) }
    }

    fun delete(task: Task) {
        viewModelScope.launch { repo.delete(task.id) }
    }

    fun restore(task: Task) {
        viewModelScope.launch { repo.restore(task) }
    }
}
