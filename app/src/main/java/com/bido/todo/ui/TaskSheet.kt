package com.bido.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.sp
import com.bido.todo.data.Category
import com.bido.todo.data.PlanReference
import com.bido.todo.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Add a task (existing == null) or edit one. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskSheet(
    existing: Task?,
    categories: List<Category>,
    references: Map<String, PlanReference>,
    today: Long,
    onDismiss: () -> Unit,
    onSave: (title: String, dueDay: Long, categoryId: Long?, newCategory: String) -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var dueDay by remember { mutableLongStateOf(existing?.dueDay ?: today) }
    var categoryId by remember { mutableStateOf(existing?.categoryId) }
    var newCategory by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { if (existing == null) focus.requestFocus() }

    val typed = newCategory.trim()
    val sameAsExisting = categories.firstOrNull { it.name.equals(typed, ignoreCase = true) }
    val canSave = title.isNotBlank()
    fun save() { if (canSave) onSave(title, dueDay, categoryId, newCategory) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (existing == null) "New task" else "Edit task",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("What needs doing?") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )

            val material = existing?.refList?.mapNotNull { references[it] } ?: emptyList()
            if (material.isNotEmpty()) {
                val uriHandler = LocalUriHandler.current
                Text("Material", style = MaterialTheme.typography.titleSmall)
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
                        if (ref.link.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    val url = if (ref.link.startsWith("http")) ref.link else "https://${ref.link}"
                                    runCatching { uriHandler.openUri(url) }
                                },
                            ) { Text("Open ${ref.link}") }
                        }
                    }
                }
            }

            Text("Due", style = MaterialTheme.typography.titleSmall)
            val quick = listOf("Today" to today, "Tomorrow" to today + 1, "Next week" to today + 7)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quick.forEach { (label, day) ->
                    FilterChip(selected = dueDay == day, onClick = { dueDay = day }, label = { Text(label) })
                }
                val custom = quick.none { it.second == dueDay }
                FilterChip(
                    selected = custom,
                    onClick = { showPicker = true },
                    leadingIcon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null) },
                    label = {
                        Text(if (custom) LocalDate.ofEpochDay(dueDay).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")) else "Pick date")
                    },
                )
            }

            Text("Job / subject", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = categoryId == null && typed.isEmpty(),
                    onClick = { categoryId = null; newCategory = "" },
                    label = { Text("None") },
                )
                categories.forEach { c ->
                    FilterChip(
                        selected = categoryId == c.id && typed.isEmpty(),
                        onClick = { categoryId = c.id; newCategory = "" },
                        label = { Text(c.name) },
                    )
                }
            }
            OutlinedTextField(
                value = newCategory,
                onValueChange = { newCategory = it },
                label = { Text("Or add a new one (e.g. Physics 101)") },
                supportingText = {
                    if (typed.isNotEmpty()) {
                        Text(
                            if (sameAsExisting != null) "Uses existing \"${sameAsExisting.name}\""
                            else "New category \"$typed\" will be saved for next time",
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(onClick = { save() }, enabled = canSave, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (existing == null) "Add task" else "Save changes")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showPicker) {
        // The picker works in UTC midnight millis, so convert to/from a plain date.
        val state = rememberDatePickerState(initialSelectedDateMillis = dueDay * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dueDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}
