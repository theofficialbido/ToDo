package com.bido.todo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import com.bido.todo.data.formatMinutes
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
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.todo.data.BannerStats
import com.bido.todo.data.Task
import com.bido.todo.data.TaskItem
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Overdue = Color(0xFFD64545)

@Composable
fun MainScreen(vm: MainViewModel) {
    var showPlan by remember { mutableStateOf(false) }
    if (showPlan) {
        BackHandler { showPlan = false }
        PlanScreen(vm, onBack = { showPlan = false })
    } else {
        TaskListScreen(vm, onOpenPlan = { showPlan = true })
    }
    PlanImportDialogs(vm)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskListScreen(vm: MainViewModel, onOpenPlan: () -> Unit) {
    val groups by vm.groups.collectAsState()
    val plan by vm.plan.collectAsState()
    val planLoaded by vm.planLoaded.collectAsState()
    val loading by vm.loading.collectAsState()
    val isExample by vm.planIsExample.collectAsState()
    val pickPdf = rememberPlanPdfPicker(vm)
    val stats by vm.stats.collectAsState()
    val categories by vm.categories.collectAsState()
    val today by vm.today.collectAsState()

    var showAdd by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Task?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }
    var showCompleted by remember { mutableStateOf(false) }
    var showLater by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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

    val onDelete: (Task) -> Unit = { task ->
        vm.delete(task)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Task deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) vm.restore(task)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New task") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "banner") { Banner(stats, today, onOpenPlan) }

            if (planLoaded == false && plan != null) {
                item(key = "plan-card") {
                    PlanOfferCard(
                        title = plan!!.title,
                        taskCount = plan!!.items.size + plan!!.milestones.size,
                        isExample = isExample,
                        loading = loading,
                        onImport = pickPdf,
                        onLoad = {
                            vm.loadPlan { added ->
                                scope.launch {
                                    snackbar.showSnackbar(
                                        if (added >= 0) "Study plan loaded: $added tasks" else "Could not load the study plan",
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
                            FilterChip(selected = activeFilter == null, onClick = { filter = null }, label = { Text("All") })
                        }
                        items(categories, key = { it.id }) { c ->
                            FilterChip(
                                selected = activeFilter == c.name,
                                onClick = { filter = if (activeFilter == c.name) null else c.name },
                                label = { Text(c.name) },
                            )
                        }
                    }
                }
            }

            if (nothingAtAll) {
                item(key = "empty") {
                    EmptyState("Nothing to do yet", "Tap \"New task\" to add your first one.")
                }
            } else if (nothingShown) {
                item(key = "empty-filter") { EmptyState("Nothing here", "No tasks in this category.") }
            } else if (overdue.isEmpty() && todayTasks.isEmpty() && upcoming.isEmpty()) {
                item(key = "all-clear") {
                    EmptyState("All clear", "No open tasks. Enjoy the free time!")
                }
            }

            taskSection("Overdue", overdue, today, Overdue, onToggle = vm::setDone, onDelete = onDelete, onEdit = { viewing = it.id })
            taskSection("Today", todayTasks, today, null, onToggle = vm::setDone, onDelete = onDelete, onEdit = { viewing = it.id })
            taskSection("Upcoming", upcoming, today, null, onToggle = vm::setDone, onDelete = onDelete, onEdit = { viewing = it.id })

            if (later.isNotEmpty()) {
                item(key = "h-Later") {
                    CollapsibleHeader("Later (${later.size})", showLater) { showLater = !showLater }
                }
                if (showLater) {
                    taskRows(later, today, false, onToggle = vm::setDone, onDelete = onDelete, onEdit = { viewing = it.id })
                }
            }

            if (completed.isNotEmpty()) {
                item(key = "h-Completed") {
                    CollapsibleHeader("Completed (${completed.size})", showCompleted) { showCompleted = !showCompleted }
                }
                if (showCompleted) {
                    taskRows(completed, today, false, onToggle = vm::setDone, onDelete = onDelete, onEdit = { viewing = it.id })
                }
            }
        }
    }

    if (showAdd) {
        TaskSheet(
            existing = null,
            categories = categories,
            today = today,
            onDismiss = { showAdd = false },
            onSave = { title, day, catId, newCat ->
                vm.addTask(title, day, catId, newCat)
                showAdd = false
            },
        )
    }
    viewing?.let { id ->
        // Looked up live so ticking it off or editing it shows straight away; gone (deleted) closes the view.
        val item = (groups.overdue + groups.today + groups.upcoming + groups.later + groups.completed)
            .firstOrNull { it.task.id == id }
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
                    editing = item.task
                },
            )
        }
    }
    // Edit is opened from the details view, so closing it goes back there.
    editing?.let { task ->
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
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Task) -> Unit,
    onEdit: (Task) -> Unit,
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
    taskRows(items, today, accent != null, onToggle, onDelete, onEdit)
}

@OptIn(ExperimentalFoundationApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.taskRows(
    items: List<TaskItem>,
    today: Long,
    overdue: Boolean,
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Task) -> Unit,
    onEdit: (Task) -> Unit,
) {
    items(items, key = { it.task.id }) { item ->
        TaskRow(
            item = item,
            today = today,
            overdue = overdue,
            onToggle = { onToggle(item.task.id, it) },
            onDelete = { onDelete(item.task) },
            onEdit = { onEdit(item.task) },
            modifier = Modifier.animateItem(),
        )
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String) {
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
    }
}

@Composable
private fun Banner(stats: BannerStats, today: Long, onOpenPlan: () -> Unit) {
    val date = LocalDate.ofEpochDay(today).format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
    val hour = remember(today) { LocalTime.now().hour }
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
    val progress = if (stats.dueToday == 0) 0f else minOf(stats.doneToday, stats.dueToday) / stats.dueToday.toFloat()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(Color(0xFF4553C4), Color(0xFF00897B))),
                RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(greeting, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(date, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
            }
            IconButton(
                onClick = onOpenPlan,
                modifier = Modifier.background(Color.White.copy(alpha = 0.16f), CircleShape),
            ) {
                Icon(Icons.Filled.School, contentDescription = "Study plan", tint = Color.White)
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

@Composable
private fun PlanOfferCard(
    title: String,
    taskCount: Int,
    isExample: Boolean,
    loading: Boolean,
    onImport: () -> Unit,
    onLoad: () -> Unit,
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onLoad, enabled = !loading) {
                    Text(if (loading) "Loading..." else if (isExample) "Load example" else "Load study plan")
                }
                OutlinedButton(onClick = onImport, enabled = !loading) { Text("Import my PDF") }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskRow(
    item: TaskItem,
    today: Long,
    overdue: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = {
            if (it == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else false
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        modifier = modifier.padding(horizontal = 16.dp),
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(Overdue, RoundedCornerShape(18.dp)).padding(end = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = Color.White) }
        },
    ) {
        val task = item.task
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit),
        ) {
            Row(
                Modifier.padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = task.done,
                    onCheckedChange = {
                        if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggle(it)
                    },
                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.secondary),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title,
                        fontSize = 16.sp,
                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    val extras = buildList {
                        add(dueLabel(task.dueDay, today))
                        if (task.isPlan && (task.plannedMinutes ?: 0) > 0) add(formatMinutes(task.plannedMinutes!!))
                        task.refList.takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" ")) }
                    }
                    Text(
                        extras.joinToString("  ·  "),
                        fontSize = 12.sp,
                        color = if (overdue && !task.done) Overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item.categoryName?.let {
                    CategoryTag(it, task.categoryId ?: 0L, Modifier.widthIn(max = 132.dp).padding(start = 6.dp))
                }
            }
        }
    }
}
