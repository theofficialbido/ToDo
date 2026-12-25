package app.todo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.todo.data.BulkSummary
import app.todo.data.Category
import app.todo.data.Task
import app.todo.data.TaskItem
import app.todo.data.TaskOrder
import app.todo.data.deleteMessage
import app.todo.data.deleteTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset

/**
 * Drag-to-reorder state for task rows in the main LazyColumn. While a row is dragged, [ids] is the live order of the
 * row's section and the row follows the finger through [delta], a pixel offset from its slot; every swap shifts [delta]
 * by the distance the slot moved so the row stays under the finger. A row only swaps with rows due the same day, since
 * the order never changes a deadline. [onDrop] gets the dragged day's ids in their new order.
 */
internal class TaskDrag(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val onDrop: (List<Long>) -> Unit,
) {
    var sectionKey by mutableStateOf<String?>(null)
    var ids by mutableStateOf<List<Long>>(emptyList())
    var dragging by mutableStateOf<Long?>(null)
    var delta by mutableFloatStateOf(0f)
    private var days: Map<Long, Long> = emptyMap()
    private var before: List<Long> = emptyList()
    private var lastEndMs = 0L
    private var settleToken = 0

    /** True just after a drop, so lifting the finger is not also taken as a tap. */
    fun justDropped() = System.currentTimeMillis() - lastEndMs < 500

    /** [items] in the live order while this section is being dragged (or just was), else as given. */
    fun arranged(section: String, items: List<TaskItem>): List<TaskItem> {
        if (sectionKey != section) return items
        val byId = items.associateBy { it.task.id }
        val live = ids.mapNotNull { byId[it] }
        // If the data changed under the drag (a task was added or removed), fall back to the stored order.
        return if (live.size == items.size) live else items
    }

    fun start(section: String, items: List<TaskItem>, id: Long) {
        settleToken++
        sectionKey = section
        ids = items.map { it.task.id }
        days = items.associate { it.task.id to it.task.dueDay }
        before = ids
        dragging = id
        delta = 0f
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun drag(dy: Float) {
        val id = dragging ?: return
        delta += dy
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        val center = me.offset + me.size / 2f + delta
        val day = days[id]
        val target = info.visibleItemsInfo.firstOrNull {
            val key = it.key
            key != id && key is Long && days[key] == day && center >= it.offset && center <= it.offset + it.size
        }
        if (target != null) {
            val to = ids.indexOf(target.key as Long)
            val from = ids.indexOf(id)
            if (to >= 0 && from >= 0 && to != from) {
                ids = TaskOrder.move(ids, from, to)
                delta -= if (to > from) (target.offset + target.size - (me.offset + me.size)).toFloat() else (target.offset - me.offset).toFloat()
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        val edge = 96f
        val step = when {
            center < info.viewportStartOffset + edge -> -28f
            center > info.viewportEndOffset - edge -> 28f
            else -> 0f
        }
        if (step != 0f) scope.launch { delta += list.scrollBy(step) }
    }

    fun end() {
        val id = dragging ?: return
        dragging = null
        delta = 0f
        lastEndMs = System.currentTimeMillis()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (ids != before) onDrop(ids.filter { days[it] == days[id] })
        // Keep showing the dropped order until the saved one arrives from the database, so the row never flickers back.
        val token = ++settleToken
        scope.launch {
            delay(600)
            if (token == settleToken && dragging == null) sectionKey = null
        }
    }
}

/** Everything a task row needs from the screen. */
internal class RowEnv(
    val selecting: Boolean,
    val selected: Set<Long>,
    val reorderMode: Boolean,
    val drag: TaskDrag,
    val onToggle: (Long, Boolean) -> Unit,
    val onEdit: (Task) -> Unit,
    val onSwipeDone: (Task) -> Unit,
    val onSwipeDelete: (Task) -> Unit,
    val onSelect: (Long) -> Unit,
    /** (section as shown, task id, -1 up / +1 down) */
    val onMove: (List<TaskItem>, Long, Int) -> Unit,
)

/** The drag handle: drag from here at once (the rest of a row needs a long press to select, or to drag in Reorder mode). */
@Composable
internal fun DragHandle(description: String, drag: TaskDrag, section: String, items: List<TaskItem>, id: Long, modifier: Modifier = Modifier) {
    // The gesture outlives recompositions, so it reads the section and rows as they are when a drag starts.
    val latestSection by rememberUpdatedState(section)
    val latestItems by rememberUpdatedState(items)
    Icon(
        Icons.Filled.DragHandle, description,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .size(40.dp)
            .padding(8.dp)
            .pointerInput(id) {
                detectDragGestures(
                    onDragStart = { drag.start(latestSection, latestItems, id) },
                    onDrag = { change, amount -> change.consume(); drag.drag(amount.y) },
                    onDragEnd = { drag.end() },
                    onDragCancel = { drag.end() },
                )
            },
    )
}

internal fun moveActions(canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit) = buildList {
    if (canUp) add(CustomAccessibilityAction("Move up") { onUp(); true })
    if (canDown) add(CustomAccessibilityAction("Move down") { onDown(); true })
}

@Composable
internal fun UpDownButtons(title: String, canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit) {
    Row {
        IconButton(onClick = onUp, enabled = canUp, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.KeyboardArrowUp, "Move $title up")
        }
        IconButton(onClick = onDown, enabled = canDown, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.KeyboardArrowDown, "Move $title down")
        }
    }
}

// ---- selection bar and bulk dialogs --------------------------------------------------------------------------

@Composable
private fun BarButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(onClick = onClick).padding(vertical = 8.dp).heightIn(min = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null)
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** The bottom bar while tasks are selected: count, Select all, and Complete / Move / Delete. */
@Composable
internal fun SelectionBar(
    count: Int,
    allDone: Boolean,
    categories: List<Category>,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onToggleDone: () -> Unit,
    onMoveDay: (offsetFromToday: Int) -> Unit,
    onPickDate: () -> Unit,
    onMoveCategory: (Category?) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Cancel selection") }
                Text(
                    "$count selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onSelectAll) { Text("Select all") }
            }
            Row(Modifier.fillMaxWidth()) {
                BarButton(
                    if (allDone) Icons.Filled.Replay else Icons.Filled.CheckCircle,
                    if (allDone) "Reopen" else "Complete",
                    Modifier.weight(1f), onToggleDone,
                )
                Box(Modifier.weight(1f)) {
                    BarButton(Icons.Filled.Event, "Move", Modifier.fillMaxWidth()) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        Text("Due date", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                        DropdownMenuItem(text = { Text("Today") }, onClick = { menu = false; onMoveDay(0) })
                        DropdownMenuItem(text = { Text("Tomorrow") }, onClick = { menu = false; onMoveDay(1) })
                        DropdownMenuItem(text = { Text("Next week") }, onClick = { menu = false; onMoveDay(7) })
                        DropdownMenuItem(text = { Text("Pick a date...") }, onClick = { menu = false; onPickDate() })
                        HorizontalDivider()
                        Text("Category", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                        DropdownMenuItem(text = { Text("No category") }, onClick = { menu = false; onMoveCategory(null) })
                        categories.forEach { c ->
                            DropdownMenuItem(text = { Text(c.name) }, onClick = { menu = false; onMoveCategory(c) })
                        }
                    }
                }
                BarButton(Icons.Filled.Delete, "Delete", Modifier.weight(1f), onDelete)
            }
        }
    }
}

@Composable
internal fun BulkDeleteDialog(summary: BulkSummary, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(summary.deleteTitle()) },
        text = { Text(summary.deleteMessage()) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Picks a due day for the selected tasks. Works in UTC midnight millis, like the task sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveDateDialog(initialDay: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initialDay * 86_400_000L)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val day = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                if (day != null) onPick(day) else onDismiss()
            }) { Text("Move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state = state) }
}

// ---- category order ------------------------------------------------------------------------------------------

private val CategoryRowHeight = 56.dp

/** A sheet to put the category chips in the order wanted: drag the handle, or use the arrows (also actions for screen readers). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryOrderSheet(categories: List<Category>, onOrder: (List<Long>) -> Unit, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var order by remember { mutableStateOf(categories.map { it.id }) }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var delta by remember { mutableFloatStateOf(0f) }
    val byId = categories.associateBy { it.id }
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { CategoryRowHeight.toPx() }

    fun moveBy(id: Long, d: Int) {
        val from = order.indexOf(id)
        val next = TaskOrder.move(order, from, from + d)
        if (next != order) {
            order = next
            onOrder(next)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text("Order of categories", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
            Text(
                "Drag the handle, or use the arrows. New categories go to the end.",
                Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(order, key = { it }) { id ->
                    val c = byId[id] ?: return@items
                    val index = order.indexOf(id)
                    val isDragged = dragging == id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(CategoryRowHeight)
                            .padding(horizontal = 16.dp)
                            .semantics {
                                customActions = moveActions(index > 0, index < order.lastIndex, { moveBy(id, -1) }, { moveBy(id, 1) })
                            }
                            .then(
                                if (isDragged) {
                                    Modifier.zIndex(1f).graphicsLayer { translationY = delta; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 16f }
                                } else Modifier.animateItem(),
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CategoryTag(c.name, c.id, Modifier.weight(1f, fill = false))
                        Spacer(Modifier.weight(1f))
                        UpDownButtons(c.name, index > 0, index < order.lastIndex, { moveBy(id, -1) }, { moveBy(id, 1) })
                        Icon(
                            Icons.Filled.DragHandle, "Reorder ${c.name}: drag, or use the arrows",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(40.dp)
                                .padding(8.dp)
                                .pointerInput(id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragging = id; delta = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            delta += amount.y
                                            // Rows are a fixed height, so crossing half a row means swapping with the neighbour.
                                            val from = order.indexOf(id)
                                            val step = when {
                                                delta > rowPx / 2 && from < order.lastIndex -> 1
                                                delta < -rowPx / 2 && from > 0 -> -1
                                                else -> 0
                                            }
                                            if (step != 0) {
                                                order = TaskOrder.move(order, from, from + step)
                                                delta -= step * rowPx
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        },
                                        onDragEnd = { dragging = null; delta = 0f; onOrder(order) },
                                        onDragCancel = { dragging = null; delta = 0f; onOrder(order) },
                                    )
                                },
                        )
                    }
                }
            }
        }
    }
}
