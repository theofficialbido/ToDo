package app.todo.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.todo.data.tasksWord
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val RangeFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

/** Returns a function that opens the system file picker for a PDF and hands the choice to the view model. */
@Composable
fun rememberPlanPdfPicker(vm: MainViewModel): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.readPlanPdf(uri)
    }
    return { launcher.launch(arrayOf("application/pdf")) }
}

/** Progress, preview/confirm, error and result dialogs for importing a plan PDF. Shown from any screen. */
@Composable
fun PlanImportDialogs(vm: MainViewModel) {
    val importing by vm.importing.collectAsState()
    val preview by vm.importPreview.collectAsState()
    val error by vm.importError.collectAsState()
    val result by vm.importResult.collectAsState()

    if (importing) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Reading your plan") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Text("This only takes a moment.")
                }
            },
        )
        return
    }

    preview?.let { p ->
        val plan = p.plan
        val hours = plan.items.sumOf { it.minutes } / 60
        AlertDialog(
            onDismissRequest = vm::dismissImport,
            title = { Text("Import this plan?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(plan.title, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${LocalDate.parse(plan.start).format(RangeFmt)} to ${LocalDate.parse(plan.end).format(RangeFmt)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${plan.items.size} activities, $hours h planned, ${plan.milestones.size} milestones, " +
                            "${plan.phases.size} phases, ${plan.references.size} references.",
                    )
                    if (p.replacing) {
                        Text(
                            "This replaces your current plan. " +
                                (if (p.openPlanTasks == 1) "1 unfinished plan task" else "${p.openPlanTasks} unfinished plan tasks") +
                                " will be removed. " +
                                (if (p.donePlanTasks == 1) "1 finished one stays in your list as a completed task. "
                                else "${p.donePlanTasks} finished ones stay in your list as completed tasks. ") +
                                "Your own tasks are not touched.",
                            fontSize = 13.sp,
                        )
                    }
                    if (p.warnings.isNotEmpty()) {
                        Text("Heads-up:", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                        p.warnings.take(5).forEach { Text("- $it", fontSize = 12.sp) }
                        if (p.warnings.size > 5) Text("- and ${p.warnings.size - 5} more", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::confirmImport) { Text("Import") } },
            dismissButton = { TextButton(onClick = vm::dismissImport) { Text("Cancel") } },
        )
        return
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = vm::dismissImport,
            title = { Text("Could not import") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = vm::dismissImport) { Text("OK") } },
        )
        return
    }

    result?.let { r ->
        AlertDialog(
            onDismissRequest = vm::dismissImport,
            title = { Text("Plan imported") },
            text = {
                Text(
                    "Added ${tasksWord(r.added)}." +
                        if (r.removedOpen > 0 || r.keptDone > 0)
                            " Removed ${r.removedOpen} unfinished ${if (r.removedOpen == 1) "task" else "tasks"} of the old plan; " +
                                "${r.keptDone} finished ${if (r.keptDone == 1) "one was" else "ones were"} kept."
                        else ""
                )
            },
            confirmButton = { TextButton(onClick = vm::dismissImport) { Text("OK") } },
        )
    }
}
