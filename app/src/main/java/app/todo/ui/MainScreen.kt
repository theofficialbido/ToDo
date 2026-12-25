package app.todo.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import app.todo.data.COMPLETED_SHOWN
import app.todo.data.tasksWord
import app.todo.notify.ReminderPrefs
import app.todo.notify.Reminders
import app.todo.sync.UpdateCheck
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import app.todo.data.formatMinutes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.todo.sync.Updater
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material3.TextButton
import app.todo.data.TaskOrder
import app.todo.data.allDone
import app.todo.data.bulkSummary
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.todo.data.BannerStats
import app.todo.data.Task
import app.todo.data.TaskItem
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Overdue = Color(0xFFD64545)

private enum class Screen { TASKS, PLAN, SETTINGS }

/** [openRequest] comes from the widget and the launcher shortcut: "task" opens the New task sheet. */
@Composable
fun MainScreen(vm: MainViewModel, openRequest: String?, onHandled: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.TASKS) }
    var newTask by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openRequest) {
        if (openRequest == "task") {
            screen = Screen.TASKS
            newTask = true
        }
        if (openRequest != null) onHandled()
    }
    BackHandler(enabled = screen != Screen.TASKS) { screen = Screen.TASKS }
    // Keeps each screen's own state (filter, open sections, scroll) while another one is showing.
    val screens = rememberSaveableStateHolder()
    screens.SaveableStateProvider(screen) {
        when (screen) {
            Screen.TASKS -> TaskListScreen(
                vm,
                onOpenPlan = { screen = Screen.PLAN },
                onOpenSettings = { screen = Screen.SETTINGS },
                showAdd = newTask,
                onShowAdd = { newTask = it },
            )
            Screen.PLAN -> PlanScreen(vm, onBack = { screen = Screen.TASKS })
            Screen.SETTINGS -> SettingsScreen(vm, onBack = { screen = Screen.TASKS })
        }
    }
    PlanImportDialogs(vm)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskListScreen(
    vm: MainViewModel,
    onOpenPlan: () -> Unit,
    onOpenSettings: () -> Unit,
    showAdd: Boolean,
    onShowAdd: (Boolean) -> Unit,
) {
    val groups by vm.groups.collectAsState()
    val plan by vm.plan.collectAsState()
    val planLoaded by vm.planLoaded.collectAsState()
    val loading by vm.loading.collectAsState()
    val isExample by vm.planIsExample.collectAsState()
    val pickPdf = rememberPlanPdfPicker(vm)
    val stats by vm.stats.collectAsState()
    val categories by vm.categories.collectAsState()
    val today by vm.today.collectAsState()
    val update by vm.update.collectAsState()
    val updatePrompt by vm.updatePrompt.collectAsState()
    val downloadProgress by vm.downloadProgress.collectAsState()
    val sync by vm.sync.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val selection by vm.selection.collectAsState()
    val hasTasks by vm.hasTasks.collectAsState()
    val planOfferHidden by vm.planOfferHidden.collectAsState()

    var viewing by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    var showLater by rememberSaveable { mutableStateOf(false) }
    var reorderMode by rememberSaveable { mutableStateOf(false) }
    var reorderingCategories by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // A filter on a category that no longer exists would hide everything.
    val activeFilter = filter?.takeIf { f -> categories.any { it.name == f } }
    fun List<TaskItem>.filtered() = if (activeFilter == null) this else filter { it.categoryName == activeFilter }

    val overdue = groups.overdue.filtered()
    val todayTasks = groups.today.filtered()
    val upcoming = groups.upcoming.filtered()
    val later = groups.later.filtered()
    val completed = groups.completed.filtered()
    val nothingAtAll = groups.overdue.isEmpty() && groups.today.isEmpty() &&
        groups.upcoming.isEmpty() && groups.later.isEmpty() && groups.completed.isEmpty()
    val nothingShown = overdue.isEmpty() && todayTasks.isEmpty() && upcoming.isEmpty() &&
        later.isEmpty() && completed.isEmpty()

    val allItems = groups.overdue + groups.today + groups.upcoming + groups.later + groups.completed
    // Selected ids that no longer exist (deleted, or the list changed) are dropped so the bar never counts ghosts.
    val selectedTasks = allItems.map { it.task }.filter { it.id in selection }
    val selectedIds = selectedTasks.map { it.id }
    val selecting = selectedTasks.isNotEmpty()
    LaunchedEffect(selectedIds.size, selection.size) { if (selection.size != selectedIds.size) vm.selectAll(selectedIds) }
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val drag = remember { TaskDrag(listState, scope, haptics) { ids -> vm.reorderTasks(ids) } }

    /** Shows the result of an action with one Undo that puts every row back as it was, in a single transaction. */
    val showOutcome: (MainViewModel.BulkOutcome) -> Unit = { outcome ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (outcome.undo.isEmpty()) {
                snackbar.showSnackbar(outcome.message, duration = SnackbarDuration.Short)
            } else {
                val result = snackbar.showSnackbar(outcome.message, actionLabel = "Undo", duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) vm.undo(outcome.undo)
            }
        }
    }
    val onDelete: (Task) -> Unit = { task -> vm.deleteMany(listOf(task.id), showOutcome) }
    val onSwipeDone: (Task) -> Unit = { task ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        vm.setDoneMany(listOf(task.id), !task.done, showOutcome)
    }
    val env = RowEnv(
        selecting = selecting, selected = selection, reorderMode = reorderMode, drag = drag,
        onToggle = vm::setDone,
        onEdit = { viewing = it.id },
        onSwipeDone = onSwipeDone, onSwipeDelete = onDelete,
        onSelect = { vm.toggleSelected(it) },
        onMove = { section, id, delta ->
            TaskOrder.movedInDay(section, id, delta)?.let {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                vm.reorderTasks(it)
            }
        },
    )
    BackHandler(enabled = selecting) { vm.clearSelection() }
    BackHandler(enabled = reorderMode && !selecting) { reorderMode = false }
    val anyReorderable = listOf(overdue, todayTasks, upcoming, later).any { sec ->
        sec.groupBy { it.task.dueDay }.any { it.value.size > 1 }
    }
    LaunchedEffect(anyReorderable) { if (!anyReorderable) reorderMode = false }

    updatePrompt?.let { info ->
        val ctx = LocalContext.current
        val downloading = downloadProgress != null
        AlertDialog(
            onDismissRequest = { if (!downloading) vm.postponeUpdate() },
            title = { Text("Version ${info.versionName} is available") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(info.notes.trim().ifEmpty { "A new version of ToDo is ready. Your tasks are kept." })
                    if (downloading) {
                        Spacer(Modifier.height(12.dp))
                        val p = downloadProgress ?: -1f
                        if (p >= 0f) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !downloading,
                    onClick = {
                        if (Updater.canInstall(ctx)) vm.installUpdate()
                        else {
                            scope.launch { snackbar.showSnackbar("Allow ToDo to install apps in the next screen, then tap Update again.") }
                            Updater.openInstallPermissionSettings(ctx)
                        }
                    },
                ) { Text(if (downloading) "Downloading…" else "Update") }
            },
            dismissButton = {
                Row {
                    TextButton(enabled = !downloading, onClick = { vm.skipUpdate() }) { Text("Skip this version") }
                    TextButton(enabled = !downloading, onClick = { vm.postponeUpdate() }) { Text("Later") }
                }
            },
        )
    }

    val bad = badColor()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (selecting) {
                SelectionBar(
                    count = selectedTasks.size,
                    allDone = allDone(selectedTasks),
                    categories = categories,
                    onClose = { vm.clearSelection() },
                    onSelectAll = { vm.selectAll(visibleIds(overdue, todayTasks, upcoming, later, completed, showLater, showCompleted)) },
                    onToggleDone = { vm.setDoneMany(selectedIds, !allDone(selectedTasks), showOutcome); vm.clearSelection() },
                    onMoveDay = { offset ->
                        val label = when (offset) { 0 -> "today"; 1 -> "tomorrow"; else -> "next week" }
                        vm.moveToDay(selectedIds, today + offset, label, showOutcome); vm.clearSelection()
                    },
                    onPickDate = { pickingDate = true },
                    onMoveCategory = { c -> vm.moveToCategory(selectedIds, c, showOutcome); vm.clearSelection() },
                    onDelete = { confirmDelete = true },
                )
            }
        },
        floatingActionButton = {
            if (!selecting) ExtendedFloatingActionButton(
                onClick = { onShowAdd(true) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New task") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        // Pull down to sync with the laptop, as in the Budget app.
        val refresh = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = syncing,
            onRefresh = { if (sync.enabled && sync.configured) vm.syncNow() else onOpenSettings() },
            state = refresh,
            modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()),
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = refresh, isRefreshing = syncing,
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
                )
            },
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "banner") { Banner(stats, today, onOpenPlan, onOpenSettings) }

            (update as? UpdateCheck.Available)?.let { available ->
                item(key = "update") {
                    NoticeCard(
                        Icons.Filled.SystemUpdate,
                        MaterialTheme.colorScheme.secondary,
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clickable(onClick = onOpenSettings),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Update available (${available.info.versionName})", fontWeight = FontWeight.SemiBold)
                                Text("Your tasks are kept.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = onOpenSettings) { Text("Install") }
                        }
                    }
                }
            }

            if (sync.enabled) {
                item(key = "sync") {
                    SyncRow(sync.lastStatus, sync.lastSyncMillis, syncing, Modifier.padding(horizontal = 16.dp)) { vm.syncNow() }
                }
            }

            if (planLoaded == false && plan != null && !planOfferHidden) {
                item(key = "plan-card") {
                    PlanOfferCard(
                        title = plan!!.title,
                        taskCount = plan!!.items.size + plan!!.milestones.size,
                        isExample = isExample,
                        loading = loading,
                        onImport = pickPdf,
                        onNotNow = vm::hidePlanOffer,
                        onLoad = {
                            vm.loadPlan { added ->
                                scope.launch {
                                    snackbar.showSnackbar(
                                        if (added >= 0) "Study plan loaded: ${tasksWord(added)}" else "Could not load the study plan",
                                    )
                                }
                            }
                        },
                    )
                }
            }

            if (categories.isNotEmpty() && !nothingAtAll) {
                item(key = "filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = activeFilter == null,
                                onClick = { filter = null; vm.clearSelection() },
                                label = { Text("All") },
                            )
                        }
                        items(categories, key = { it.id }) { c ->
                            FilterChip(
                                selected = activeFilter == c.name,
                                onClick = { filter = if (activeFilter == c.name) null else c.name; vm.clearSelection() },
                                label = { Text(c.name) },
                            )
                        }
                        if (categories.size > 1) {
                            item {
                                AssistChip(
                                    onClick = { reorderingCategories = true },
                                    label = { Text("Reorder") },
                                    leadingIcon = { Icon(Icons.Filled.SwapVert, contentDescription = null) },
                                )
                            }
                        }
                    }
                }
            }

            if (anyReorderable && !selecting) {
                item(key = "reorder-toggle") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { reorderMode = !reorderMode }) {
                            Icon(if (reorderMode) Icons.Filled.Check else Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (reorderMode) "Done reordering" else "Reorder tasks")
                        }
                    }
                }
            }

            if (nothingAtAll) {
                // hasTasks starts as true, so nothing flashes while the database is still being read
                if (!hasTasks) item(key = "empty") {
                    EmptyState(
                        "Nothing to do yet", "Tap \"New task\" to add your first one.",
                        actionLabel = "Try with sample data", onAction = { vm.loadSampleData() },
                    )
                }
            } else if (nothingShown) {
                item(key = "empty-filter") { EmptyState("Nothing here", "No tasks in this category.") }
            } else if (overdue.isEmpty() && todayTasks.isEmpty() && upcoming.isEmpty()) {
                item(key = "all-clear") {
                    EmptyState("All clear", if (later.isEmpty()) "No open tasks. Enjoy the free time!" else "Nothing due in the next 7 days.")
                }
            }

            taskSection("Overdue", overdue, today, bad, env)
            taskSection("Today", todayTasks, today, null, env)
            taskSection("Upcoming", upcoming, today, null, env)

            if (later.isNotEmpty()) {
                item(key = "h-Later") {
                    CollapsibleHeader("Later (${later.size})", showLater) { showLater = !showLater }
                }
                if (showLater) {
                    taskRows("Later", later, today, false, env)
                }
            }

            if (completed.isNotEmpty()) {
                item(key = "h-Completed") {
                    val count = if (groups.completed.size >= COMPLETED_SHOWN) "latest ${completed.size}" else "${completed.size}"
                    CollapsibleHeader("Completed ($count)", showCompleted) { showCompleted = !showCompleted }
                }
                if (showCompleted) {
                    taskRows("Completed", completed, today, false, env)
                }
            }
        }
        StatusBarScrim(listState.canScrollBackward, Modifier.align(Alignment.TopCenter))
        }
    }

    AskForReminderOnce(vm)

    if (confirmDelete && selecting) {
        BulkDeleteDialog(
            summary = bulkSummary(selectedTasks),
            onConfirm = { confirmDelete = false; vm.deleteMany(selectedIds, showOutcome); vm.clearSelection() },
            onDismiss = { confirmDelete = false },
        )
    }
    if (pickingDate && selecting) {
        MoveDateDialog(
            initialDay = selectedTasks.first().dueDay,
            onPick = { day ->
                pickingDate = false
                val label = when (day) {
                    today -> "today"
                    today + 1 -> "tomorrow"
                    else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE, d MMM"))
                }
                vm.moveToDay(selectedIds, day, label, showOutcome)
                vm.clearSelection()
            },
            onDismiss = { pickingDate = false },
        )
    }
    if (reorderingCategories) {
        CategoryOrderSheet(categories, onOrder = { vm.setCategoryOrder(it) }, onDismiss = { reorderingCategories = false })
    }

    if (showAdd) {
        TaskSheet(
            existing = null,
            categories = categories,
            today = today,
            onDismiss = { onShowAdd(false) },
            onSave = { title, day, catId, newCat ->
                vm.addTask(title, day, catId, newCat)
                onShowAdd(false)
            },
        )
    }
    viewing?.let { id ->
        // Looked up live so ticking it off or editing it shows straight away; gone (deleted) closes the view.
        val item = allItems.firstOrNull { it.task.id == id }
        if (item == null) {
            LaunchedEffect(id) { viewing = null }
        } else {
            TaskDetailSheet(
                item = item,
                plan = plan,
                today = today,
                onDismiss = { viewing = null },
                onToggle = { vm.setDone(id, it) },
                onEdit = {
                    viewing = null
                    editing = item.task.id
                },
            )
        }
    }
    // Edit is opened from the details view, so closing it goes back there. Kept by id, so it survives rotation.
    editing?.let { id ->
        val task = allItems.firstOrNull { it.task.id == id }?.task
        if (task == null) {
            LaunchedEffect(id) { editing = null }
            return@let
        }
        TaskSheet(
            existing = task,
            categories = categories,
            today = today,
            onDismiss = { editing = null; viewing = task.id },
            onSave = { title, day, catId, newCat ->
                vm.updateTask(task.id, title, day, catId, newCat)
                editing = null
                viewing = task.id
            },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.taskSection(
    title: String,
    items: List<TaskItem>,
    today: Long,
    accent: Color?,
    env: RowEnv,
) {
    if (items.isEmpty()) return
    item(key = "h-$title") {
        Text(
            "$title (${items.size})",
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent ?: MaterialTheme.colorScheme.onBackground,
        )
    }
    taskRows(title, items, today, accent != null, env)
}

/** Ids of every task row currently on screen, for Select all (collapsed sections are not on screen). */
private fun visibleIds(
    overdue: List<TaskItem>, today: List<TaskItem>, upcoming: List<TaskItem>, later: List<TaskItem>, completed: List<TaskItem>,
    showLater: Boolean, showCompleted: Boolean,
): List<Long> = (overdue + today + upcoming + (if (showLater) later else emptyList()) + (if (showCompleted) completed else emptyList()))
    .map { it.task.id }

private fun androidx.compose.foundation.lazy.LazyListScope.taskRows(
    section: String,
    items: List<TaskItem>,
    today: Long,
    overdue: Boolean,
    env: RowEnv,
) {
    val shown = env.drag.arranged(section, items)
    items(shown, key = { it.task.id }) { item ->
        val id = item.task.id
        val open = !item.task.done
        val dragged = env.drag.dragging == id
        TaskRow(
            item = item,
            today = today,
            overdue = overdue,
            env = env,
            section = section,
            sectionItems = shown,
            canUp = open && TaskOrder.canMove(shown, id, -1),
            canDown = open && TaskOrder.canMove(shown, id, 1),
            reorderable = open && TaskOrder.isReorderable(shown, id),
            modifier = if (dragged) {
                Modifier.zIndex(1f).graphicsLayer { translationY = env.drag.delta; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 16f }
            } else {
                Modifier.animateItem()
            },
        )
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        )
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (actionLabel != null) {
            OutlinedButton(onClick = onAction, modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp)) { Text(actionLabel) }
        }
    }
}

@Composable
private fun Banner(stats: BannerStats, today: Long, onOpenPlan: () -> Unit, onOpenSettings: () -> Unit) {
    val date = LocalDate.ofEpochDay(today).format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
    val hour = LocalTime.now().hour
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
    val progress = if (stats.dueToday == 0) 0f else minOf(stats.doneToday, stats.dueToday) / stats.dueToday.toFloat()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(HeaderGradient, RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(greeting, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(date, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeaderAction(Icons.Filled.School, "Study plan", onOpenPlan)
                HeaderAction(Icons.Filled.Settings, "Settings", onOpenSettings)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatTile("Tasks today", stats.dueToday, Modifier.weight(1f))
            StatTile("Finished today", stats.doneToday, Modifier.weight(1f))
            StatTile("All-time done", stats.allTimeDone, Modifier.weight(1f))
        }

        if (stats.dueToday > 0) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(8.dp).clip(CircleShape),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.25f),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

/** Whether the last sync worked and when, with a Sync now button. The same row as on the Budget app's home screen. */
@Composable
private fun SyncRow(status: String, lastSync: Long, syncing: Boolean, modifier: Modifier = Modifier, onSync: () -> Unit) {
    val ok = status.startsWith("Synced")
    val dot = when {
        syncing -> MaterialTheme.colorScheme.outline
        ok -> goodColor()
        status.isBlank() -> warnColor()
        else -> badColor()
    }
    AppCard(modifier.animateContentSize()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.size(12.dp))
            Text(
                syncStatusText(status, lastSync, syncing),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSync, enabled = !syncing) { Text("Sync now") }
        }
    }
}

/** Ask once whether to send the daily reminders (Android 13 and later also need the permission). */
@Composable
private fun AskForReminderOnce(vm: MainViewModel) {
    val ctx = LocalContext.current
    val reminderOn by vm.reminderEnabled.collectAsState()
    val hour by vm.reminderHour.collectAsState()
    val eveningHour by vm.eveningHour.collectAsState()
    var ask by remember { mutableStateOf(!ReminderPrefs.asked(ctx) && !reminderOn) }
    val turnOn = {
        vm.setReminder(true, hour)
        vm.setEvening(true, eveningHour)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) turnOn()
        ask = false
    }
    if (!ask) return
    AlertDialog(
        onDismissRequest = { ReminderPrefs.markAsked(ctx); ask = false },
        title = { Text("Daily reminders?") },
        text = {
            Text(
                "At %02d:00 the app can list what's due today, and at %02d:00 what's still not done, so nothing slips. You can change the times or switch either off in Settings.".format(hour, eveningHour),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                ReminderPrefs.markAsked(ctx)
                if (Reminders.canNotify(ctx)) {
                    turnOn()
                    ask = false
                } else {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }) { Text("Allow") }
        },
        dismissButton = {
            TextButton(onClick = { ReminderPrefs.markAsked(ctx); ask = false }) { Text("Not now") }
        },
    )
}

@Composable
private fun StatTile(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value.toString(), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CollapsibleHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (expanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanOfferCard(
    title: String,
    taskCount: Int,
    isExample: Boolean,
    loading: Boolean,
    onImport: () -> Unit,
    onLoad: () -> Unit,
    onNotNow: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (isExample) "Study plan: example" else "Study plan ready",
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
            )
            Text(
                if (isExample) {
                    "\"$title\" is an example plan that comes with the app ($taskCount dated tasks). " +
                        "Load it to see how it works, or import your own plan from a PDF."
                } else {
                    "\"$title\": add $taskCount dated tasks (activities and milestones) from the plan. " +
                        "You can shift them later if you fall behind."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onLoad, enabled = !loading) {
                    Text(if (loading) "Loading..." else if (isExample) "Load example" else "Load study plan")
                }
                OutlinedButton(onClick = onImport, enabled = !loading) { Text("Import my PDF") }
                TextButton(onClick = onNotNow, enabled = !loading) { Text("Not now") }
            }
        }
    }
}

internal fun dueLabel(dueDay: Long, today: Long): String {
    val diff = dueDay - today
    val date = LocalDate.ofEpochDay(dueDay)
    return when {
        diff == 0L -> "Today"
        diff == 1L -> "Tomorrow"
        diff == -1L -> "Yesterday"
        diff < -1L -> "${-diff} days overdue"
        diff < 7L -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM"))
    }
}

/** What a finished task says instead of its deadline. */
private fun finishedLabel(completedDay: Long?, today: Long): String = when {
    completedDay == null -> "Completed"
    completedDay == today -> "Finished today"
    completedDay == today - 1 -> "Finished yesterday"
    else -> "Finished " + LocalDate.ofEpochDay(completedDay).format(DateTimeFormatter.ofPattern("EEE, d MMM"))
}

private val SwipeDoneGreen = Color(0xFF2E9E6B)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun TaskRow(
    item: TaskItem,
    today: Long,
    overdue: Boolean,
    env: RowEnv,
    section: String,
    sectionItems: List<TaskItem>,
    canUp: Boolean,
    canDown: Boolean,
    reorderable: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val task = item.task
    val latest by rememberUpdatedState(task)
    val latestEnv by rememberUpdatedState(env)
    // Read by the reorder gesture, which must not restart when a swap changes the list under the finger.
    val latestSection by rememberUpdatedState(section)
    val latestItems by rememberUpdatedState(sectionItems)
    val selected = task.id in env.selected
    val swipeOn = !env.selecting && !env.reorderMode && env.drag.dragging == null

    // Plain remember, not the saveable rememberSwipeToDismissBoxState: the list would restore the swiped-away state
    // when Undo brings the row back under the same key.
    val density = LocalDensity.current
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val dismissState = remember(density) { SwipeToDismissBoxState(
        initialValue = SwipeToDismissBoxValue.Settled,
        density = density,
        positionalThreshold = threshold,
        confirmValueChange = {
            when (it) {
                // Swipe left completes, swipe right deletes: the same directions as the Budget app (the user's choice).
                // Complete / reopen: the row leaves this section anyway, so it snaps back instead of staying "dismissed".
                SwipeToDismissBoxValue.EndToStart -> { latestEnv.onSwipeDone(latest); false }
                SwipeToDismissBoxValue.StartToEnd -> { latestEnv.onSwipeDelete(latest); true }
                else -> false
            }
        },
    ) }
    val select = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        env.onSelect(task.id)
    }
    val moveUp = { env.onMove(sectionItems, task.id, -1) }
    val moveDown = { env.onMove(sectionItems, task.id, 1) }
    val actions = buildList {
        add(CustomAccessibilityAction(if (task.done) "Mark as not done" else "Mark as done") { env.onSwipeDone(task); true })
        add(CustomAccessibilityAction("Delete") { env.onSwipeDelete(task); true })
        add(CustomAccessibilityAction(if (selected) "Deselect" else "Select") { env.onSelect(task.id); true })
        if (!env.selecting) addAll(moveActions(canUp, canDown, moveUp, moveDown))
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = swipeOn,
        enableDismissFromEndToStart = swipeOn,
        modifier = modifier.padding(horizontal = 16.dp),
        backgroundContent = {
            // Colour is never the only cue: each side also has an icon and a word.
            val dir = dismissState.dismissDirection
            when (dir) {
                SwipeToDismissBoxValue.EndToStart -> SwipeBackground(
                    SwipeDoneGreen, if (task.done) Icons.Filled.Replay else Icons.Filled.CheckCircle,
                    if (task.done) "Reopen" else "Complete", Alignment.CenterEnd,
                )
                SwipeToDismissBoxValue.StartToEnd -> SwipeBackground(Overdue, Icons.Filled.Delete, "Delete", Alignment.CenterStart)
                else -> Box(Modifier.fillMaxSize())
            }
        },
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { customActions = actions }
                .combinedClickable(
                    onClick = {
                        if (env.drag.justDropped()) return@combinedClickable
                        if (env.selecting) env.onSelect(task.id) else env.onEdit(task)
                    },
                    onLongClickLabel = "Select",
                    // In Reorder mode a long press lifts the row instead (handled below).
                    onLongClick = if (env.reorderMode) null else select,
                )
                .then(
                    if (env.reorderMode && reorderable) {
                        Modifier.pointerInput(task.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { latestEnv.drag.start(latestSection, latestItems, task.id) },
                                onDrag = { change, amount -> change.consume(); latestEnv.drag.drag(amount.y) },
                                onDragEnd = { latestEnv.drag.end() },
                                onDragCancel = { latestEnv.drag.end() },
                            )
                        }
                    } else Modifier,
                ),
        ) {
            Row(
                Modifier.padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (env.selecting) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { env.onSelect(task.id) },
                        modifier = Modifier.semantics { contentDescription = "Select ${task.title}" },
                    )
                } else {
                    Checkbox(
                        checked = task.done,
                        onCheckedChange = {
                            if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            env.onToggle(task.id, it)
                        },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.secondary),
                        // on its own a screen reader would only say "checkbox"
                        modifier = Modifier.semantics { contentDescription = "Done: ${task.title}" },
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title,
                        fontSize = 16.sp,
                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    val extras = buildList {
                        add(if (task.done) finishedLabel(task.completedDay, today) else dueLabel(task.dueDay, today))
                        if (task.isPlan && (task.plannedMinutes ?: 0) > 0) add(formatMinutes(task.plannedMinutes!!))
                        task.refList.takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" ")) }
                    }
                    Text(
                        extras.joinToString("  ·  "),
                        fontSize = 12.sp,
                        color = if (overdue && !task.done) badColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item.categoryName?.let {
                    CategoryTag(it, task.categoryId ?: 0L, Modifier.widthIn(max = 132.dp).padding(start = 6.dp))
                }
                if (!env.selecting && reorderable) {
                    if (env.reorderMode) {
                        UpDownButtons(task.title, canUp, canDown, moveUp, moveDown)
                    } else {
                        DragHandle("Reorder ${task.title}: drag, or use the actions menu", env.drag, section, sectionItems, task.id)
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeBackground(color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, align: Alignment) {
    Box(
        Modifier.fillMaxSize().background(color, RoundedCornerShape(18.dp)).padding(horizontal = 20.dp),
        contentAlignment = align,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White)
            Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
