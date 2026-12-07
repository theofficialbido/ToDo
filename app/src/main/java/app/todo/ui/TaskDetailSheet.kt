package com.bido.todo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.todo.data.StudyPlan
import com.bido.todo.data.TaskItem
import com.bido.todo.data.findLinks
import com.bido.todo.data.formatMinutes
import com.bido.todo.data.kindLabel
import com.bido.todo.data.linkUrl
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Overdue = Color(0xFFD64545)
private val FullDate = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")

/** A link to show, with what in the plan points at it (e.g. "R01, R02 · Command line basics"). */
private data class DetailLink(val link: String, val label: String?)

/** Everything about one task: what to do, its plan context, material and links. Edit opens the task sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailSheet(
    item: TaskItem,
    plan: StudyPlan?,
    today: Long,
    onDismiss: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
) {
    val task = item.task
    val planItem = remember(plan, task.planItemId) { plan?.items?.firstOrNull { it.id == task.planItemId } }
    val milestone = remember(plan, task.planItemId) {
        task.planItemId?.removePrefix("ms-")?.takeIf { task.isMilestone }?.let { id -> plan?.milestones?.firstOrNull { it.id == id } }
    }
    val phase = remember(plan, task.phaseId) { plan?.phases?.firstOrNull { it.id == task.phaseId } }
    val material = remember(plan, task.refs) { task.refList.mapNotNull { plan?.references?.get(it) } }

    // What the plan says to do; ordinary tasks just have their title.
    val todo = planItem?.text ?: milestone?.doneWhen ?: task.title
    val links = remember(todo, material) {
        val fromText = findLinks(todo).map { DetailLink(it, null) }
        val fromRefs = material.filter { it.link.isNotBlank() }.groupBy { it.link.trim() }.map { (link, refs) ->
            DetailLink(link, refs.joinToString(", ") { it.code } + " · " + refs.joinToString(", ") { it.topic })
        }
        (fromText + fromRefs).distinctBy { linkUrl(it.link).trimEnd('/').lowercase() }
    }
    val uriHandler = LocalUriHandler.current
    val overdue = !task.done && task.dueDay < today

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Checkbox(
                    checked = task.done,
                    onCheckedChange = onToggle,
                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.secondary),
                )
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f).padding(top = 8.dp),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.categoryName?.let { CategoryTag(it, task.categoryId ?: 0L) }
                task.kind?.let { InfoPill(if (task.isMilestone) "Milestone" else kindLabel(it)) }
                task.plannedMinutes?.takeIf { it > 0 }?.let { InfoPill(formatMinutes(it)) }
                task.weekNo?.let { InfoPill("Week $it") }
            }

            Column {
                Text(
                    "Due ${LocalDate.ofEpochDay(task.dueDay).format(FullDate)}",
                    fontWeight = FontWeight.SemiBold,
                    color = if (overdue) Overdue else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (task.done && task.completedDay != null) {
                        "Finished ${LocalDate.ofEpochDay(task.completedDay).format(FullDate)}"
                    } else dueLabel(task.dueDay, today),
                    fontSize = 13.sp,
                    color = if (overdue) Overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (planItem != null || milestone != null) {
                Section(if (milestone != null) "Done when" else "What to do") { Body(todo) }
            }

            if (links.isNotEmpty()) {
                Section("Links") {
                    links.forEach { l ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
                                .clickable { runCatching { uriHandler.openUri(linkUrl(l.link)) } }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(l.link, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                l.label?.let {
                                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open link",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 8.dp).size(20.dp),
                            )
                        }
                    }
                }
            }

            if (material.isNotEmpty()) {
                Section("Material") {
                    material.forEach { ref ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                        ) {
                            Text("${ref.code} · ${ref.topic}", fontWeight = FontWeight.SemiBold)
                            Text(
                                ref.material,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            if (ref.hours > 0) {
                                Text(
                                    formatMinutes((ref.hours * 60).toInt()),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (phase != null) {
                Section("Phase: ${phase.id} ${phase.name}") {
                    Labeled("Goal", phase.goal)
                    Labeled("Hands-on", phase.handsOn)
                    Labeled("Proof of work", phase.proofOfWork)
                    Labeled("If you get stuck", phase.fallback)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Button(onClick = onEdit, modifier = Modifier.weight(1f).height(52.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Edit task", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(onClick = { onToggle(!task.done) }, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text(if (task.done) "Mark not done" else "Mark done")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun Body(text: String) {
    Text(text, fontSize = 15.sp)
}

@Composable
private fun Labeled(label: String, text: String) {
    if (text.isBlank()) return
    Column {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, fontSize = 14.sp)
    }
}

@Composable
private fun InfoPill(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
