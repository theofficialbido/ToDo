package com.bido.todo.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bido.todo.sync.UpdateCheck
import com.bido.todo.sync.Updater
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

/** Laptop sync, app updates and reminders, laid out like the Budget app's Settings. */
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val installed = remember { Updater.installedVersion(ctx) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val reminderOn by vm.reminderEnabled.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    val eveningOn by vm.eveningEnabled.collectAsState()
    val eveningHour by vm.eveningHour.collectAsState()
    val blocked = { scope.launch { snackbar.showSnackbar("Notifications are blocked for this app in Android settings.") }; Unit }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setReminder(true, reminderHour) else blocked()
    }
    val eveningPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setEvening(true, eveningHour) else blocked()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(
            Modifier
                .padding(bottom = pad.calculateBottomPadding())
                .verticalScroll(rememberScrollState())
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GradientHeader(title = "Settings", subtitle = "ToDo ${installed.second}", onBack = onBack)

            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Laptop")
                SyncCard(vm)

                SectionTitle("App updates")
                UpdatesCard(vm, installed)

                SectionTitle("Reminders")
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
                    eveningEnabled = eveningOn,
                    eveningHour = eveningHour,
                    onEveningToggle = { on ->
                        if (!on) vm.setEvening(false, eveningHour)
                        else if (Build.VERSION.SDK_INT >= 33) eveningPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else vm.setEvening(true, eveningHour)
                    },
                    onEveningHour = { vm.setEvening(eveningOn, it) },
                    onEveningTest = { vm.sendTestEvening() },
                )
            }
        }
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
    val valid = code.isNotBlank() && portNumber != null && (host.isNotBlank() || s.autoDiscover)

    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SwitchRow(
                "Sync with the laptop",
                "Sends your progress to BaseCamp on your laptop over the same Wi-Fi, never to a server. " +
                    "Everything works on the phone without it.",
                s.enabled,
                enabled = valid || s.enabled,
            ) { on -> if (valid || !on) vm.saveSync(on, host, portNumber ?: s.port, code) }
            SwitchRow(
                "Find the laptop automatically",
                "Looks for BaseCamp on whatever Wi-Fi you're on, so a new network or IP address doesn't stop syncing. " +
                    "Works when phone and laptop share a network that allows it.",
                s.autoDiscover,
            ) { vm.setAutoDiscover(it) }
            OutlinedTextField(
                value = host,
                onValueChange = { host = it.trim() },
                label = { Text(if (s.autoDiscover) "Backup address (e.g. 192.168.1.23)" else "Laptop address (e.g. 192.168.1.23)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.trim().uppercase().take(24) },
                    label = { Text("BaseCamp code") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.6f),
                )
            }
            Text(
                "The same code as in the Budget app. BaseCamp shows it in its Settings.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { vm.saveSync(s.enabled, host, portNumber ?: s.port, code); if (!s.enabled) vm.syncNow() },
                enabled = valid && !syncing,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save and test connection") }
            val status = syncStatusText(s.lastStatus, s.lastSyncMillis, syncing)
            Text(
                status,
                fontSize = 13.sp,
                color = if (!syncing && s.lastStatus.isNotEmpty() && !s.lastStatus.startsWith("Synced")) badColor()
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Synced 42 tasks at 13 Oct 09:12", the last error, or "Not synced yet". */
internal fun syncStatusText(lastStatus: String, lastSyncMillis: Long, syncing: Boolean): String = when {
    syncing -> "Syncing…"
    lastStatus.startsWith("Synced") && lastSyncMillis > 0 ->
        "$lastStatus at " + java.time.Instant.ofEpochMilli(lastSyncMillis)
            .atZone(java.time.ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
    lastStatus.isNotEmpty() -> lastStatus
    else -> "Not synced yet"
}

@Composable
private fun UpdatesCard(vm: MainViewModel, installed: Pair<Long, String>) {
    val ctx = LocalContext.current
    val update by vm.update.collectAsState()
    val checking by vm.checkingUpdate.collectAsState()
    // Re-read the "install unknown apps" permission when coming back from Android's settings screen.
    var canInstall by remember { mutableStateOf(Updater.canInstall(ctx)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) canInstall = Updater.canInstall(ctx) }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Installed: ${installed.second} (build ${installed.first})", fontWeight = FontWeight.SemiBold)
            Text(
                "Updates come from your laptop and install over this app, so your tasks, plan and settings are kept.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (val u = update) {
                is UpdateCheck.Available -> Pill("Update available: ${u.info.versionName} (build ${u.info.versionCode})", MaterialTheme.colorScheme.primary)
                is UpdateCheck.UpToDate -> Pill("You have the latest version", goodColor())
                is UpdateCheck.Failed -> Text(u.message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                null -> {}
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.checkForUpdate() }, enabled = !checking) { Text(if (checking) "Working…" else "Check for update") }
                if (update is UpdateCheck.Available) {
                    Button(
                        onClick = { if (canInstall) vm.installUpdate() else Updater.openInstallPermissionSettings(ctx) },
                        enabled = !checking,
                    ) { Text(if (canInstall) "Download and install" else "Allow installs, then tap again") }
                }
            }
        }
    }
}

@Composable
private fun ReminderCard(
    enabled: Boolean,
    hour: Int,
    onToggle: (Boolean) -> Unit,
    onHour: (Int) -> Unit,
    onTest: () -> Unit,
    eveningEnabled: Boolean,
    eveningHour: Int,
    onEveningToggle: (Boolean) -> Unit,
    onEveningHour: (Int) -> Unit,
    onEveningTest: () -> Unit,
) {
    AppCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Worked out on the phone, so they work without the laptop.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            SwitchRow(
                "Daily reminder",
                "A morning notification listing what is due today. On Thursdays it also reminds you to review the week.",
                enabled,
                onChange = onToggle,
            )
            if (enabled) ReminderTime(listOf(6, 7, 8, 9, 12, 18, 20), hour, onHour, onTest)
            Spacer(Modifier.height(12.dp))
            SwitchRow(
                "Evening summary",
                "At the end of the day, a notification listing what still isn't done. Stays quiet if nothing is left.",
                eveningEnabled,
                onChange = onEveningToggle,
            )
            if (eveningEnabled) ReminderTime(listOf(18, 19, 20, 21, 22, 23), eveningHour, onEveningHour, onEveningTest)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderTime(hours: List<Int>, hour: Int, onHour: (Int) -> Unit, onTest: () -> Unit) {
    Text("Time", fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        hours.forEach { h ->
            FilterChip(selected = hour == h, onClick = { onHour(h) }, label = { Text("%02d:00".format(h)) })
        }
    }
    TextButton(onClick = onTest) { Text("Send a test notification") }
}
