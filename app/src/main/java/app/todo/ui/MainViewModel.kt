package app.todo.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.todo.data.BannerStats
import app.todo.data.Category
import app.todo.data.CategoryOrder
import app.todo.data.deletedMessage
import app.todo.data.doneMessage
import app.todo.data.movedCategoryMessage
import app.todo.data.movedDateMessage
import app.todo.data.PlanImportException
import app.todo.data.PlanPdfParser
import app.todo.data.PlanProgress
import app.todo.data.ReplaceOutcome
import app.todo.data.Repository
import app.todo.data.StudyPlan
import app.todo.data.Task
import app.todo.data.TaskGroups
import app.todo.data.ThemeChoice
import app.todo.data.ThemeMode
import app.todo.data.ThemePrefs
import app.todo.data.Themes
import app.todo.data.computePlanProgress
import app.todo.data.computeStats
import app.todo.data.groupTasks
import app.todo.sync.LaptopSync
import app.todo.sync.PushResult
import app.todo.sync.SyncPrefs
import app.todo.sync.SyncSettings
import app.todo.sync.UpdateCheck
import app.todo.sync.UpdateInfo
import app.todo.sync.UpdatePrefs
import app.todo.sync.UpdateSource
import app.todo.sync.Updater
import app.todo.notify.ReminderPrefs
import app.todo.notify.Reminders
import app.todo.widget.TodoWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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

    // ---- appearance: mode and colour theme (Settings, Appearance) ----------------------------------------------

    private val _theme = MutableStateFlow(ThemePrefs.load(app))
    /** The chosen mode, colour theme and custom colours; MainActivity hands it to ToDoTheme, so changes show at once. */
    val theme: StateFlow<ThemeChoice> = _theme

    private fun saveTheme(t: ThemeChoice, redrawWidget: Boolean = false) {
        val app = getApplication<Application>()
        _theme.value = t
        ThemePrefs.save(app, t)
        if (redrawWidget) TodoWidget.refresh(app)
    }

    fun setThemeMode(mode: ThemeMode) = saveTheme(_theme.value.copy(mode = mode))

    /** Picks a preset; this also turns wallpaper colours off, since a picked theme is what you want to see. */
    fun setThemePreset(id: String) = saveTheme(_theme.value.copy(preset = id, dynamicColor = false), redrawWidget = true)

    /** The Custom theme's accent and banner stops (0 = from the accent). Selects Custom. */
    fun setCustomTheme(accent: Int, bannerStart: Int, bannerEnd: Int) = saveTheme(
        _theme.value.copy(preset = Themes.CUSTOM, accent = accent, bannerStart = bannerStart, bannerEnd = bannerEnd, dynamicColor = false),
        redrawWidget = true,
    )

    /** Wallpaper colours (Android 12 and later); the widget keeps the picked theme. */
    fun setDynamicColor(on: Boolean) = saveTheme(_theme.value.copy(dynamicColor = on))

    /** Epoch day of today, re-checked every minute so the screen rolls over at midnight. */
    val today: StateFlow<Long> = flow {
        while (true) {
            emit(LocalDate.now().toEpochDay())
            delay(60_000)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LocalDate.now().toEpochDay())

    val groups: StateFlow<TaskGroups> = combine(repo.orderedTasks, today) { items, t -> groupTasks(items, t) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskGroups.Empty)

    val stats: StateFlow<BannerStats> = combine(repo.tasks, today, repo.allTimeDone) { items, t, all ->
        computeStats(items.map { it.task }, t, all)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BannerStats(0, 0, 0))

    val categories: StateFlow<List<Category>> = repo.orderedCategories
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
    private val _eveningEnabled = MutableStateFlow(ReminderPrefs.eveningEnabled(app))
    val eveningEnabled: StateFlow<Boolean> = _eveningEnabled
    private val _eveningHour = MutableStateFlow(ReminderPrefs.eveningHour(app))
    val eveningHour: StateFlow<Int> = _eveningHour

    val planOfferHidden: StateFlow<Boolean> = repo.planOfferHidden
    fun hidePlanOffer() = repo.hidePlanOffer()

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

    fun setAutoDiscover(on: Boolean) {
        val app = getApplication<Application>()
        SyncPrefs.saveAutoDiscover(app, on)
        _sync.value = SyncPrefs.load(app)
        LaptopSync.schedule(app)
        if (_sync.value.enabled) syncNow()
    }

    fun syncNow() {
        viewModelScope.launch { pushNow() }
    }

    /**
     * Sends the snapshot unless a sync is already running. Returns once it is done. If the laptop can't be reached, a
     * background sync takes over and goes through once the phone is back on Wi-Fi with the laptop, even if the app is
     * closed by then (as the Budget app does after a save).
     */
    private suspend fun pushNow() {
        if (_syncing.value) {
            pushAgain = true // a change landed mid-sync; send it once this one is done
            return
        }
        val app = getApplication<Application>()
        _syncing.value = true
        try {
            do {
                pushAgain = false
                val result = LaptopSync.push(app)
                if (result is PushResult.Failed && result.retry) LaptopSync.requestSoon(app)
                _sync.value = SyncPrefs.load(app)
            } while (pushAgain && result !is PushResult.Failed)
        } finally {
            _syncing.value = false
        }
    }

    private var pushAgain = false

    /**
     * Called every time the app comes to the foreground: syncs with the laptop if that is on, and checks for an update
     * when one is due (GitHub: at most once a day; laptop: each time, as before).
     */
    fun onOpen() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val s = SyncPrefs.load(app)
            if (s.enabled && s.configured) pushNow()
            val source = UpdatePrefs.source(app)
            val wanted = if (source == UpdateSource.GITHUB) UpdatePrefs.auto(app) && UpdatePrefs.due(app) else s.enabled && s.configured
            if (wanted) checkForUpdateNow(force = false)
        }
    }

    @OptIn(FlowPreview::class)
    private fun startAutoSync() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            // Push shortly after the list stops changing. The first emission is just the list loading, and
            // opening the app already syncs (onOpen), so it is skipped.
            repo.tasks.drop(1).debounce(4_000).collect {
                TodoWidget.refresh(app)
                val s = SyncPrefs.load(app)
                if (s.enabled && s.configured) pushNow()
            }
        }
    }

    // ---- app updates -----------------------------------------------------------------------------------------

    // A release an earlier background check found shows straight away, before any new check.
    private val _update = MutableStateFlow<UpdateCheck?>(Updater.pending(app))
    val update: StateFlow<UpdateCheck?> = _update
    private val _checkingUpdate = MutableStateFlow(false)
    val checkingUpdate: StateFlow<Boolean> = _checkingUpdate

    /** Download progress 0..1 while an update downloads, -1 when its size is unknown, null otherwise. */
    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress

    private val _updateSource = MutableStateFlow(UpdatePrefs.source(app))
    val updateSource: StateFlow<UpdateSource> = _updateSource
    private val _autoUpdate = MutableStateFlow(UpdatePrefs.auto(app))
    val autoUpdate: StateFlow<Boolean> = _autoUpdate
    private val _lastChecked = MutableStateFlow(UpdatePrefs.lastChecked(app))
    val lastChecked: StateFlow<Long> = _lastChecked
    private val _skipped = MutableStateFlow(UpdatePrefs.skipped(app))
    /** The in-app "update available" prompt was closed with Later; it comes back the next time the app opens. */
    private val _promptDismissed = MutableStateFlow(false)

    /** The update to offer in the in-app prompt, or null when there is none, it was skipped or "Later" was tapped. */
    val updatePrompt: StateFlow<UpdateInfo?> = combine(_update, _skipped, _promptDismissed) { u, skipped, dismissed ->
        (u as? UpdateCheck.Available)?.info?.takeIf { it.versionName != skipped && !dismissed }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** One-off messages for the snackbar, such as an install that failed. */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    /** Asks the chosen source (GitHub, or the laptop) whether there is a newer build of this app. */
    fun checkForUpdate() {
        viewModelScope.launch { checkForUpdateNow(force = true) }
    }

    private suspend fun checkForUpdateNow(force: Boolean) {
        _checkingUpdate.value = true
        try {
            val result = Updater.check(getApplication(), force)
            _update.value = result
            _lastChecked.value = UpdatePrefs.lastChecked(getApplication())
            if (result is UpdateCheck.Available) _promptDismissed.value = false
        } finally {
            _checkingUpdate.value = false
        }
    }

    /** Downloads the new build, checks its signature and opens Android's installer; the install keeps every task. */
    fun installUpdate() {
        val info = (_update.value as? UpdateCheck.Available)?.info
        viewModelScope.launch {
            _checkingUpdate.value = true
            _downloadProgress.value = -1f
            try {
                Updater.downloadAndInstall(getApplication(), info) { _downloadProgress.value = it }?.let { _messages.tryEmit(it) }
            } finally {
                _downloadProgress.value = null
                _checkingUpdate.value = false
            }
        }
    }

    fun postponeUpdate() { _promptDismissed.value = true }

    fun skipUpdate() {
        val info = (_update.value as? UpdateCheck.Available)?.info ?: return
        UpdatePrefs.skip(getApplication(), info.versionName)
        _skipped.value = info.versionName
    }

    fun setAutoUpdate(on: Boolean) {
        UpdatePrefs.setAuto(getApplication(), on)
        _autoUpdate.value = on
        Updater.scheduleChecks(getApplication())
    }

    fun setUpdateSource(source: UpdateSource) {
        UpdatePrefs.setSource(getApplication(), source)
        _updateSource.value = source
        _update.value = if (source == UpdateSource.GITHUB) Updater.pending(getApplication()) else null
        Updater.scheduleChecks(getApplication())
    }

    // ---- sample data -----------------------------------------------------------------------------------------

    val sampleActive: StateFlow<Boolean> = repo.sampleActive
    val hasTasks: StateFlow<Boolean> = repo.tasks.map { it.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Fills an empty list with invented tasks (marked so [clearSampleData] removes exactly those). */
    fun loadSampleData() {
        viewModelScope.launch {
            val ok = runCatching { repo.loadSample(today.value) }.getOrDefault(false)
            _messages.tryEmit(if (ok) "Sample data loaded. Clear it any time in Settings." else "Sample data can only be loaded into an empty list.")
        }
    }

    fun clearSampleData() {
        viewModelScope.launch {
            runCatching { repo.clearSample() }
            _messages.tryEmit("Sample data cleared")
        }
    }

    init {
        startAutoSync()
        LaptopSync.schedule(app)
        viewModelScope.launch { _plan.value = runCatching { repo.plan() }.getOrNull() }
        Updater.scheduleChecks(app)
        Reminders.ensureScheduled(app) // keeps the schedules alive after app updates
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

    fun setEvening(enabled: Boolean, hour: Int) {
        val app = getApplication<Application>()
        ReminderPrefs.saveEvening(app, enabled, hour)
        _eveningEnabled.value = enabled
        _eveningHour.value = hour
        Reminders.applyEvening(app)
    }

    fun sendTestEvening() {
        val app = getApplication<Application>()
        viewModelScope.launch { Reminders.postEvening(app, always = true) }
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

    // ---- selection, bulk actions, ordering -------------------------------------------------------------------

    /** What a bulk action did: the message for the snackbar and the rows Undo puts back (empty = nothing to undo). */
    data class BulkOutcome(val message: String, val undo: List<Task>)

    // Held here, not in the screen, so a selection survives rotation.
    private val _selection = MutableStateFlow<Set<Long>>(emptySet())
    val selection: StateFlow<Set<Long>> = _selection

    fun toggleSelected(id: Long) {
        _selection.value = _selection.value.let { if (id in it) it - id else it + id }
    }

    fun selectAll(ids: Collection<Long>) { _selection.value = ids.toSet() }

    fun clearSelection() { _selection.value = emptySet() }

    /** Finishes (or reopens) tasks in one go, one Undo for all. [onDone] gets what to show. */
    fun setDoneMany(ids: Collection<Long>, done: Boolean, onDone: (BulkOutcome) -> Unit) {
        viewModelScope.launch {
            val prior = repo.setDoneMany(ids, done, today.value)
            onDone(BulkOutcome(doneMessage(prior.size, ids.size - prior.size, done), prior))
        }
    }

    fun deleteMany(ids: Collection<Long>, onDone: (BulkOutcome) -> Unit) {
        viewModelScope.launch {
            val rows = repo.deleteMany(ids)
            onDone(BulkOutcome(deletedMessage(rows.size), rows))
        }
    }

    fun moveToDay(ids: Collection<Long>, day: Long, label: String, onDone: (BulkOutcome) -> Unit) {
        viewModelScope.launch {
            val prior = repo.moveToDay(ids, day)
            onDone(BulkOutcome(movedDateMessage(ids.size, label), prior))
        }
    }

    fun moveToCategory(ids: Collection<Long>, category: Category?, onDone: (BulkOutcome) -> Unit) {
        viewModelScope.launch {
            val prior = repo.moveToCategory(ids, category?.id)
            onDone(BulkOutcome(movedCategoryMessage(ids.size, category?.name), prior))
        }
    }

    /** Undo for any of the actions above (and for a single swipe). */
    fun undo(rows: List<Task>) {
        viewModelScope.launch { repo.restoreAll(rows) }
    }

    /** Saves a new order for tasks due the same day, given as the ids in the order wanted. */
    fun reorderTasks(ids: List<Long>) {
        viewModelScope.launch { repo.reorderTasks(ids) }
    }

    /** Moves a category chip [delta] places (-1 earlier, +1 later) and saves the order. */
    fun moveCategory(id: Long, delta: Int) {
        repo.setCategoryOrder(CategoryOrder.moved(categories.value, id, delta))
    }

    fun setCategoryOrder(ids: List<Long>) = repo.setCategoryOrder(ids)
}
