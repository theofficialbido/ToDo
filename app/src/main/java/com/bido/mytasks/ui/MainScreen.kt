package com.bido.mytasks.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.mytasks.data.BannerStats
import com.bido.mytasks.data.TaskItem
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateFmt = DateTimeFormatter.ofPattern("EEE, d MMM")

@Composable
fun MainScreen(vm: MainViewModel) {
    val groups by vm.groups.collectAsState()
    val stats by vm.stats.collectAsState()
    val categories by vm.categories.collectAsState()
    val today by vm.today.collectAsState()
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, containerColor = MaterialTheme.colorScheme.primary) {
                Icon(Icons.Filled.Add, contentDescription = "Add task", tint = Color.White)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Banner(stats, today) }

            val empty = groups.overdue.isEmpty() && groups.today.isEmpty() &&
                groups.upcoming.isEmpty() && groups.completed.isEmpty()
            if (empty) {
                item {
                    Text(
                        "No tasks yet. Tap + to add your first one.",
                        modifier = Modifier.padding(24.dp),
                        color = Color.Gray,
                    )
                }
            }

            section("Overdue", groups.overdue, today, vm, overdue = true)
            section("Today", groups.today, today, vm)
            section("Upcoming", groups.upcoming, today, vm)
            section("Completed", groups.completed, today, vm)
        }
    }

    if (showAdd) {
        AddTaskSheet(
            categories = categories,
            today = today,
            onDismiss = { showAdd = false },
            onSave = { title, day, catId, newCat ->
                vm.addTask(title, day, catId, newCat)
                showAdd = false
            },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String,
    items: List<TaskItem>,
    today: Long,
    vm: MainViewModel,
    overdue: Boolean = false,
) {
    if (items.isEmpty()) return
    item(key = "h-$title") {
        Text(
            "$title (${items.size})",
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (overdue) Color(0xFFC62828) else MaterialTheme.colorScheme.onBackground,
        )
    }
    items(items, key = { it.task.id }) { item ->
        TaskRow(
            item = item,
            overdue = overdue,
            onToggle = { vm.setDone(item.task.id, it) },
            onDelete = { vm.delete(item.task.id) },
        )
    }
}

@Composable
private fun Banner(stats: BannerStats, today: Long) {
    val date = LocalDate.ofEpochDay(today).format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(Color(0xFF3F51B5), Color(0xFF00897B))),
                RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Column {
            Text(date, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Stat("Tasks today", stats.dueToday)
                Stat("Finished today", stats.doneToday)
                Stat("All-time done", stats.allTimeDone)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskRow(item: TaskItem, overdue: Boolean, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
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
        modifier = Modifier.padding(horizontal = 16.dp),
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(Color(0xFFC62828), RoundedCornerShape(16.dp)).padding(end = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = Color.White) }
        },
    ) {
        val task = item.task
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = task.done, onCheckedChange = onToggle)
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title,
                        fontSize = 16.sp,
                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        color = if (task.done) Color.Gray else Color.Unspecified,
                    )
                    Text(
                        "Due " + LocalDate.ofEpochDay(task.dueDay).format(DateFmt),
                        fontSize = 12.sp,
                        color = if (overdue) Color(0xFFC62828) else Color.Gray,
                    )
                }
                item.categoryName?.let { SuggestionChip(onClick = {}, label = { Text(it) }) }
            }
        }
    }
}
