package com.bido.todo.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bido.todo.data.BannerStats
import com.bido.todo.data.Category
import com.bido.todo.data.PlanImportException
import com.bido.todo.data.PlanPdfParser
import com.bido.todo.data.PlanProgress
import com.bido.todo.data.ReplaceOutcome
import com.bido.todo.data.Repository
import com.bido.todo.data.StudyPlan
import com.bido.todo.data.Task
import com.bido.todo.data.TaskGroups
import com.bido.todo.data.computePlanProgress
import com.bido.todo.data.computeStats
import com.bido.todo.data.groupTasks
import com.bido.todo.sync.LaptopSync
import com.bido.todo.sync.SyncPrefs
import com.bido.todo.sync.SyncSettings
import com.bido.todo.notify.ReminderPrefs
import com.bido.todo.notify.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A parsed PDF waiting for the user's OK, with what replacing the current plan would remove. */
data class ImportPreview(
    val plan: StudyPlan,
    val warnings: List<String>,
    val openPlanTasks: Int,
    val donePlanTasks: Int,
) {
    val replacing: Boolean get() = openPlanTasks + donePlanTasks > 0
}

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

    // ---- importing a plan from a PDF -------------------------------------------------------------------------

    /** True while the bundled example plan is in use (no PDF has been imported). */
    private val _planIsExample = MutableStateFlow(!repo.isPlanImported())
    val planIsExample: StateFlow<Boolean> = _planIsExample

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    private val _importPreview = MutableStateFlow<ImportPreview?>(null)
    val importPreview: StateFlow<ImportPreview?> = _importPreview

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError

    private val _importResult = MutableStateFlow<ReplaceOutcome?>(null)
    val importResult: StateFlow<ReplaceOutcome?> = _importResult

    /** Reads and parses the chosen PDF, then shows a preview to confirm. Nothing changes until [confirmImport]. */
    fun readPlanPdf(uri: Uri) {
        if (_importing.value) return
        viewModelScope.launch {
            _importing.value = true
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val bytes = readLimited(uri)
                    PlanPdfParser.parse(bytes)
                }
                val (open, done) = repo.planTaskCounts()
                _importPreview.value = ImportPreview(parsed.plan, parsed.warnings, open, done)
            } catch (e: PlanImportException) {
                _importError.value = e.message ?: "Could not import this PDF."
            } catch (e: Exception) {
                _importError.value = "Could not read this file. Pick a different PDF."
            } finally {
                _importing.value = false
            }
        }
    }

    private fun readLimited(uri: Uri): ByteArray {
        val limit = 30 * 1024 * 1024
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw PlanImportException("Could not open that file.")
        input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > limit) throw PlanImportException("This PDF is too large (limit 30 MB).")
            }
            return out.toByteArray()
        }
    }

    fun confirmImport() {
        val preview = _importPreview.value ?: return
        _importPreview.value = null
        viewModelScope.launch {
            _importing.value = true
            try {
                val outcome = repo.replacePlan(preview.plan)
                _plan.value = preview.plan
                _planIsExample.value = false
                _importResult.value = outcome
            } catch (e: Exception) {
                _importError.value = "The plan could not be saved. Nothing was changed."
            } finally {
                _importing.value = false
            }
        }
    }

    fun dismissImport() {
        _importPreview.value = null
        _importError.value = null
        _importResult.value = null
    }

    // ---- laptop sync -------------------------------------------------------------------------------------------

    private val _sync = MutableStateFlow(SyncPrefs.load(app))
    val sync: StateFlow<SyncSettings> = _sync

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    fun saveSync(enabled: Boolean, host: String, port: Int, code: String) {
        val app = getApplication<Application>()
        SyncPrefs.saveConnection(app, enabled, host, port, code)
        _sync.value = SyncPrefs.load(app)
        LaptopSync.schedule(app)
        if (enabled) syncNow()
    }

    fun syncNow() {
        if (_syncing.value) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _syncing.value = true
            LaptopSync.push(app)
            _sync.value = SyncPrefs.load(app)
            _syncing.value = false
        }
    }

    /** Called every time the app comes to the foreground (cold start or back from the background). */
    fun syncOnOpen() {
        val s = SyncPrefs.load(getApplication())
        if (s.enabled && s.configured) syncNow()
    }

    @OptIn(FlowPreview::class)
    private fun startAutoSync() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            // Push shortly after the list stops changing. The first emission is just the list loading, and
            // opening the app already syncs (syncOnOpen), so it is skipped.
            repo.tasks.drop(1).debounce(4_000).collect {
                val s = SyncPrefs.load(app)
                if (s.enabled && s.configured && !_syncing.value) {
                    _syncing.value = true
                    LaptopSync.push(app)
                    _sync.value = SyncPrefs.load(app)
                    _syncing.value = false
                }
            }
        }
    }

    init {
        startAutoSync()
        LaptopSync.schedule(app)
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
