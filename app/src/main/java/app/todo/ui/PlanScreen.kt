package app.todo.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.todo.data.MilestoneState
import app.todo.data.PhaseProgress
import app.todo.data.PlanProgress
import app.todo.data.formatMinutes
import app.todo.data.tasksWord
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DayFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
private val ShortFmt = DateTimeFormatter.ofPattern("d MMM")

/** Side margin for section titles below the banner, which itself runs edge to edge. */
private val Side = Modifier.padding(horizontal = 16.dp)

private fun day(epoch: Long): String = LocalDate.ofEpochDay(epoch).format(DayFmt)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(vm: MainViewModel, onBack: () -> Unit) {
    val progress by vm.planProgress.collectAsState()
    val plan by vm.plan.collectAsState()
    val loaded by vm.planLoaded.collectAsState()
    val loading by vm.loading.collectAsState()
    val today by vm.today.collectAsState()
    val isExample by vm.planIsExample.collectAsState()
    val importing by vm.importing.collectAsState()
    val pickPdf = rememberPlanPdfPicker(vm)

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showShift by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            state = listState,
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
                                            snackbar.showSnackbar(if (added >= 0) "Study plan loaded: ${tasksWord(added)}" else "Could not load the plan")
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
                item { SectionTitle("Phases", Side) }
                items(p.phases, key = { it.id }) { PhaseCard(it, today) }
                item { SectionTitle("Milestones", Side) }
                items(p.milestones, key = { it.id }) { MilestoneRow(it, today) }
            }

            item { SectionTitle("Your plan", Side) }
            item {
                PlanSourceCard(
                    title = plan?.title,
                    isExample = isExample,
                    busy = importing,
                    onImport = pickPdf,
                )
            }
        }
        StatusBarScrim(listState.canScrollBackward)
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
                        if (result.moved == 0) {
                            snackbar.showSnackbar("No unfinished plan tasks to move")
                            return@launch
                        }
                        val r = snackbar.showSnackbar(
                            "Moved ${tasksWord(result.moved)} by $weeks week${if (weeks == 1) "" else "s"}",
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
    GradientHeader(title = "Study plan", subtitle = "Your goals, week by week", onBack = onBack) {
        if (progress != null) {
            val daysToExam = progress.examDay?.let { it - today }
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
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
                color = if (behind) badColor() else goodColor(),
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
                    color = if (ph.finished) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant,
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
            Bar(ph.fraction, if (ph.finished) goodColor() else MaterialTheme.colorScheme.primary)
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
                tint = if (m.done) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(Modifier.weight(1f)) {
                Text("${m.id}  ·  ${day(m.due)}", fontWeight = FontWeight.SemiBold, color = if (overdue) badColor() else MaterialTheme.colorScheme.onSurface)
                Text(m.doneWhen, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
