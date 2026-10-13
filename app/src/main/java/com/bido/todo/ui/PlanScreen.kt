package com.bido.todo.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.todo.data.MilestoneState
import com.bido.todo.data.PhaseProgress
import com.bido.todo.data.PlanProgress
import com.bido.todo.data.formatMinutes
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Good = Color(0xFF2E9E6B)
private val Warn = Color(0xFFD64545)
private val DayFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
private val ShortFmt = DateTimeFormatter.ofPattern("d MMM")

private fun day(epoch: Long): String = LocalDate.ofEpochDay(epoch).format(DayFmt)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(vm: MainViewModel, onBack: () -> Unit) {
    val progress by vm.planProgress.collectAsState()
    val plan by vm.plan.collectAsState()
    val loaded by vm.planLoaded.collectAsState()
    val loading by vm.loading.collectAsState()
    val today by vm.today.collectAsState()
    val reminderOn by vm.reminderEnabled.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    val isExample by vm.planIsExample.collectAsState()
    val importing by vm.importing.collectAsState()
    val pickPdf = rememberPlanPdfPicker(vm)

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showShift by remember { mutableStateOf(false) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setReminder(true, reminderHour)
        else scope.launch { snackbar.showSnackbar("Notifications are blocked for this app in Android settings.") }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                PlanHeader(progress, today, onBack)
            }

            val p = progress
            if (p == null) {
                item {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (loaded == false) "The study plan has not been loaded yet." else "Loading...",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (loaded == false && plan != null) {
                            Button(
                                onClick = {
                                    vm.loadPlan { added ->
                                        scope.launch {
                                            snackbar.showSnackbar(if (added >= 0) "Study plan loaded: $added tasks" else "Could not load the plan")
                                        }
                                    }
                                },
                                enabled = !loading,
                                modifier = Modifier.padding(top = 12.dp),
                            ) { Text(if (loading) "Loading..." else "Load study plan") }
                        }
                    }
                }
            } else {
                item { StatusCard(p, onBehind = { showShift = true }) }
                item { WeekCard(p) }
                item { SectionTitle("Phases") }
                items(p.phases, key = { it.id }) { PhaseCard(it, today) }
                item { SectionTitle("Milestones") }
                items(p.milestones, key = { it.id }) { MilestoneRow(it, today) }
            }

            item { SectionTitle("Your plan") }
            item {
                PlanSourceCard(
                    title = plan?.title,
                    isExample = isExample,
                    busy = importing,
                    onImport = pickPdf,
                )
            }

            item { SectionTitle("Laptop sync") }
            item { SyncCard(vm) }

            item { SectionTitle("Reminders") }
            item {
                ReminderCard(
                    enabled = reminderOn,
                    hour = reminderHour,
                    onToggle = { on ->
                        if (!on) vm.setReminder(false, reminderHour)
                        else if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else vm.setReminder(true, reminderHour)
                    },
                    onHour = { vm.setReminder(reminderOn, it) },
                    onTest = { vm.sendTestReminder() },
                )
            }
        }
    }

    val p = progress
    if (showShift && p != null) {
        ShiftDialog(
            examDay = p.examDay,
            overdue = p.overdueTasks,
            onDismiss = { showShift = false },
            onConfirm = { weeks ->
                showShift = false
                vm.shiftPlan(weeks) { result ->
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val r = snackbar.showSnackbar(
                            "Moved ${result.moved} tasks by $weeks week${if (weeks == 1) "" else "s"}",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Long,
                        )
                        if (r == SnackbarResult.ActionPerformed) vm.undoShift(result)
                    }
                }
            },
        )
    }
}

@Composable
private fun PlanHeader(progress: PlanProgress?, today: Long, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(Color(0xFF4553C4), Color(0xFF00897B))),
                RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
            )
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.padding(start = 4.dp)) {
                Text("Study plan", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Security+ and portfolio", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            }
        }
        if (progress != null) {
            val daysToExam = progress.examDay?.let { it - today }
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HeaderTile(
                    label = if (daysToExam != null && daysToExam < 0) "Days since exam date" else "Days to exam",
                    value = daysToExam?.let { kotlin.math.abs(it).toString() } ?: "-",
                    modifier = Modifier.weight(1f),
                )
                HeaderTile("Tasks done", "${progress.doneTasks}/${progress.totalTasks}", Modifier.weight(1f))
                HeaderTile(
                    "Hours done",
                    "${progress.doneMinutes / 60}/${progress.plannedMinutes / 60}",
                    Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeaderTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SyncCard(vm: MainViewModel) {
    val s by vm.sync.collectAsState()
    val syncing by vm.syncing.collectAsState()
    var host by remember(s.host) { mutableStateOf(s.host) }
    var port by remember(s.port) { mutableStateOf(s.port.toString()) }
    var code by remember(s.code) { mutableStateOf(s.code) }
    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val valid = host.isNotBlank() && code.isNotBlank() && portNumber != null

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Send progress to my laptop", fontWeight = FontWeight.SemiBold)
                    Text(
                        "The BaseCamp Windows app shows this address and a pairing code. Both devices must be on the " +
                            "same Wi-Fi. Data goes straight to the laptop, never to a server.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = s.enabled,
                    onCheckedChange = { on -> if (valid || !on) vm.saveSync(on, host, portNumber ?: s.port, code) },
                    enabled = valid || s.enabled,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            OutlinedTextField(
                value = host,
                onValueChange = { host = it.trim() },
                label = { Text("Laptop address (e.g. 192.168.1.23)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.trim().uppercase().take(16) },
                    label = { Text("Pairing code") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f),
                )
            }
            val status = when {
                syncing -> "Syncing..."
                s.lastStatus.isNotEmpty() && s.lastSyncMillis > 0 && s.lastStatus.startsWith("Synced") ->
                    "${s.lastStatus} at " + java.time.Instant.ofEpochMilli(s.lastSyncMillis)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
                s.lastStatus.isNotEmpty() -> s.lastStatus
                else -> "Not synced yet."
            }
            Text(
                status,
                fontSize = 13.sp,
                color = if (!syncing && s.lastStatus.isNotEmpty() && !s.lastStatus.startsWith("Synced")) Warn
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.saveSync(s.enabled, host, portNumber ?: s.port, code); if (!s.enabled) vm.syncNow() },
                    enabled = valid && !syncing,
                ) { Text("Save and sync now") }
            }
        }
    }
}

@Composable
private fun PlanSourceCard(title: String?, isExample: Boolean, busy: Boolean, onImport: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (isExample) "Example plan" else "Imported plan",
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (isExample) {
                    "\"${title ?: "Study plan"}\" ships with the app so you can see how it works. " +
                        "To use your own, choose your plan as a PDF and the app builds your dated tasks from it."
                } else {
                    "\"${title ?: "Study plan"}\" was imported from your PDF. Choosing another PDF replaces it: " +
                        "unfinished plan tasks are swapped, finished ones stay in your list."
                },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            Button(onClick = onImport, enabled = !busy) { Text("Import my plan (PDF)") }
        }
    }
}

@Composable
private fun StatusCard(p: PlanProgress, onBehind: () -> Unit) {
    val behind = p.overdueTasks > 0
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (behind) "Behind: ${p.overdueTasks} overdue task${if (p.overdueTasks == 1) "" else "s"}" else "On track",
                color = if (behind) Warn else Good,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            Text(
                if (behind) "Follow the plan's rule: shift, do not squeeze. Move every unfinished task later by whole weeks."
                else "Nothing is overdue. Keep ticking tasks as you finish them.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            OutlinedButton(onClick = onBehind, modifier = Modifier.padding(top = 12.dp)) { Text("Behind? Shift the plan") }
        }
    }
}

@Composable
private fun WeekCard(p: PlanProgress) {
    val frac = if (p.weekPlannedMinutes > 0) p.weekDoneMinutes / p.weekPlannedMinutes.toFloat() else 0f
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("This week (Sat to Fri)", fontWeight = FontWeight.SemiBold)
            Text(
                if (p.weekPlannedMinutes == 0) "No plan hours scheduled this week."
                else "${formatMinutes(p.weekDoneMinutes).ifEmpty { "0h" }} done of ${formatMinutes(p.weekPlannedMinutes)} planned",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            Bar(frac, MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        strokeCap = StrokeCap.Round,
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
}

@Composable
private fun PhaseCard(ph: PhaseProgress, today: Long) {
    val status = when {
        ph.finished -> "Done"
        ph.start != null && ph.end != null && today in ph.start..ph.end -> "In progress"
        ph.start != null && today < ph.start -> "Starts ${LocalDate.ofEpochDay(ph.start).format(ShortFmt)}"
        else -> if (ph.started) "In progress" else "Not started"
    }
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ph.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    status,
                    fontSize = 12.sp,
                    color = if (ph.finished) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (ph.start != null && ph.end != null) {
                Text(
                    "${LocalDate.ofEpochDay(ph.start).format(ShortFmt)} - ${LocalDate.ofEpochDay(ph.end).format(ShortFmt)}" +
                        "  ·  ${ph.doneTasks}/${ph.totalTasks} tasks  ·  ${ph.doneMinutes / 60}/${ph.plannedMinutes / 60} h",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }
            Bar(ph.fraction, if (ph.finished) Good else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MilestoneRow(m: MilestoneState, today: Long) {
    val overdue = !m.done && m.due < today
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(
                if (m.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (m.done) "Done" else "Not done",
                tint = if (m.done) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(Modifier.weight(1f)) {
                Text("${m.id}  ·  ${day(m.due)}", fontWeight = FontWeight.SemiBold, color = if (overdue) Warn else MaterialTheme.colorScheme.onSurface)
                Text(m.doneWhen, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCard(enabled: Boolean, hour: Int, onToggle: (Boolean) -> Unit, onHour: (Int) -> Unit, onTest: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Daily reminder", fontWeight = FontWeight.SemiBold)
                    Text(
                        "A morning notification listing what is due today. On Thursdays it also reminds you to review the week.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle, modifier = Modifier.padding(start = 12.dp))
            }
            if (enabled) {
                Text("Time", fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(6, 7, 8, 9, 12, 18, 20).forEach { h ->
                        FilterChip(selected = hour == h, onClick = { onHour(h) }, label = { Text("%02d:00".format(h)) })
                    }
                }
                TextButton(onClick = onTest) { Text("Send a test notification") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShiftDialog(examDay: Long?, overdue: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var weeks by remember { mutableIntStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Shift the plan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Every unfinished plan task moves later by the weeks you choose. Finished tasks stay where they are, " +
                        "and anything that would still land in the past is moved to today. Your own tasks are not touched."
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..4).forEach { w ->
                        FilterChip(selected = weeks == w, onClick = { weeks = w }, label = { Text("$w week${if (w == 1) "" else "s"}") })
                    }
                }
                if (examDay != null) {
                    Text("Exam: ${day(examDay)} -> ${day(examDay + 7L * weeks)}", fontWeight = FontWeight.SemiBold)
                }
                if (overdue > 0) Text("$overdue overdue task${if (overdue == 1) "" else "s"} will be rescheduled.", fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(weeks) }) { Text("Shift") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
