package app.todo.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.todo.data.ThemeChoice
import app.todo.data.ThemeMode
import app.todo.data.ThemeSpec
import app.todo.data.Themes
import app.todo.notify.Reminders
import app.todo.sync.SyncSettings
import app.todo.sync.UpdateCheck
import app.todo.sync.UpdateSource
import app.todo.sync.Updater
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

/** Which bottom sheet or dialog of Settings is open. */
private enum class SettingsSheet { CUSTOM_THEME, MORNING_TIME, EVENING_TIME, CONNECTION }

/** The hours offered for each reminder (unchanged from 1.3). */
private val MorningHours = listOf(6, 7, 8, 9, 12, 18, 20)
private val EveningHours = listOf(18, 19, 20, 21, 22, 23)

/**
 * Settings, as short grouped lists laid out like the Budget app's: Appearance, Tasks and study plan, Reminders,
 * Laptop sync and updates, Privacy, About. Each row has an icon, a title and its current value under it; rows with a
 * chevron open a sheet or dialog with the rarely used detail (custom colours, reminder times, the connection).
 */
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val installed = remember { Updater.installedVersion(ctx) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val theme by vm.theme.collectAsState()
    val reminderOn by vm.reminderEnabled.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    val eveningOn by vm.eveningEnabled.collectAsState()
    val eveningHour by vm.eveningHour.collectAsState()
    val sync by vm.sync.collectAsState()
    val syncing by vm.syncing.collectAsState()
    var sheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }

    val blocked = { scope.launch { snackbar.showSnackbar("Notifications are blocked for this app in Android settings.") }; Unit }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setReminder(true, reminderHour) else blocked()
    }
    val eveningPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setEvening(true, eveningHour) else blocked()
    }

    val scroll = rememberScrollState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(
            Modifier
                .padding(bottom = pad.calculateBottomPadding())
                .imePadding()
                .verticalScroll(scroll),
        ) {
            GradientHeader(title = "Settings", subtitle = "${themeSummary(theme)} · ToDo ${installed.second}", onBack = onBack)

            Column(
                Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = Spacing.xs, bottom = Spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                // ---- Appearance ----------------------------------------------------------------------------------
                SectionTitle("Appearance")
                AppCard { AppearanceCard(vm, theme, onCustom = { sheet = SettingsSheet.CUSTOM_THEME }) }

                // ---- Tasks and study plan ------------------------------------------------------------------------
                SectionTitle("Tasks and study plan")
                AppCard { TasksCard(vm, onBack) }

                // ---- Reminders -----------------------------------------------------------------------------------
                SectionTitle("Reminders")
                AppCard {
                    Column(Modifier.padding(vertical = Spacing.xs)) {
                        SettingSwitchRow(
                            Icons.Rounded.Notifications, "Daily reminder",
                            if (reminderOn) "Every morning at ${hourText(reminderHour)} · what's due today" else "Off",
                            reminderOn,
                            infoTitle = "Daily reminder",
                            info = "A morning notification listing what is due today and anything overdue. On Thursdays it also " +
                                "reminds you to review the week. Worked out on the phone, so it works without the laptop.",
                        ) { on ->
                            if (!on) vm.setReminder(false, reminderHour)
                            else if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.setReminder(true, reminderHour)
                        }
                        if (reminderOn) {
                            NavRow(Icons.Rounded.Schedule, "Morning time", "${hourText(reminderHour)} · or send a test") {
                                sheet = SettingsSheet.MORNING_TIME
                            }
                        }
                        RowDivider()
                        SettingSwitchRow(
                            Icons.Rounded.NightsStay, "Evening summary",
                            if (eveningOn) "At ${hourText(eveningHour)} · what still isn't done" else "Off",
                            eveningOn,
                            infoTitle = "Evening summary",
                            info = "At the end of the day, a notification listing what still isn't done. It stays quiet if " +
                                "nothing is left. Worked out on the phone, so it works without the laptop.",
                        ) { on ->
                            if (!on) vm.setEvening(false, eveningHour)
                            else if (Build.VERSION.SDK_INT >= 33) eveningPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.setEvening(true, eveningHour)
                        }
                        if (eveningOn) {
                            NavRow(Icons.Rounded.Schedule, "Evening time", "${hourText(eveningHour)} · or send a test") {
                                sheet = SettingsSheet.EVENING_TIME
                            }
                        }
                    }
                }

                // ---- Updates ---------------------------------------------------------------------------------------
                SectionTitle("Updates")
                AppCard { UpdatesCard(vm) }

                // ---- Laptop sync ------------------------------------------------------------------------------------
                SectionTitle("Laptop sync")
                AppCard { SyncCard(vm, sync, syncing, onConnection = { sheet = SettingsSheet.CONNECTION }) }

                // ---- Privacy -------------------------------------------------------------------------------------
                SectionTitle("Privacy")
                AppCard {
                    SettingRow(
                        Icons.Rounded.Lock, "Your tasks stay on this phone",
                        "No account, no cloud, no tracking. Android backup is off.",
                        modifier = Modifier.padding(vertical = Spacing.xs),
                    ) {
                        InfoButton(
                            "Your data",
                            "Tasks, categories and progress are stored on this phone only. Android backup is switched off, so " +
                                "nothing goes to Google and a new phone starts with an empty list. Laptop sync only sends a copy " +
                                "to BaseCamp on your own laptop over your Wi-Fi; it can't restore it to a phone. Update checks contact " +
                                "api.github.com and send no personal data.",
                        )
                    }
                }

                // ---- About ---------------------------------------------------------------------------------------
                SectionTitle("About")
                AppCard {
                    SettingRow(
                        Icons.Rounded.Info, "ToDo", "Version ${installed.second} · build ${installed.first}",
                        modifier = Modifier.padding(vertical = Spacing.xs),
                    )
                }
            }
        }
        StatusBarScrim(scroll.canScrollBackward)
    }

    when (sheet) {
        SettingsSheet.CUSTOM_THEME -> CustomThemeSheet(vm, theme, onDismiss = { sheet = null })
        SettingsSheet.MORNING_TIME -> ReminderTimeDialog(
            "Morning reminder", MorningHours, reminderHour,
            onPick = { vm.setReminder(reminderOn, it) },
            onTest = { if (Reminders.canNotify(ctx)) vm.sendTestReminder() else { sheet = null; blocked() } },
            onDismiss = { sheet = null },
        )
        SettingsSheet.EVENING_TIME -> ReminderTimeDialog(
            "Evening summary", EveningHours, eveningHour,
            onPick = { vm.setEvening(eveningOn, it) },
            onTest = { if (Reminders.canNotify(ctx)) vm.sendTestEvening() else { sheet = null; blocked() } },
            onDismiss = { sheet = null },
        )
        SettingsSheet.CONNECTION -> ConnectionSheet(vm, sync, syncing, onDismiss = { sheet = null })
        null -> {}
    }
}

/** 8 -> "08:00", as the reminder chips always showed it. */
private fun hourText(hour: Int) = "%02d:00".format(hour)

/** "Dark · Ocean", "System · Wallpaper colours". */
private fun themeSummary(t: ThemeChoice): String {
    val name = when {
        t.dynamicColor && dynamicColorAvailable -> "Wallpaper colours"
        t.preset == Themes.CUSTOM -> "Custom"
        else -> (Themes.preset(t.preset) ?: Themes.CLASSIC).name
    }
    return "${t.mode.label} · $name"
}

// ---- appearance -------------------------------------------------------------------------------------------------

/** Mode (System, Light, Dark), the colour themes as preview cards, Custom, and wallpaper colours on Android 12+. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceCard(vm: MainViewModel, theme: ThemeChoice, onCustom: () -> Unit) {
    val usingWallpaper = theme.dynamicColor && dynamicColorAvailable
    Column(Modifier.padding(vertical = Spacing.xs)) {
        SettingRow(Icons.Rounded.Contrast, "Mode", "${theme.mode.label}${if (theme.mode == ThemeMode.SYSTEM) " · follows the phone" else ""}")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Spacing.md).padding(bottom = Spacing.sm)) {
            ThemeMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = theme.mode == mode, onClick = { vm.setThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(mode.label, maxLines = 1) }
            }
        }
        RowDivider()
        SettingRow(
            Icons.Rounded.Palette, "Colour theme",
            if (usingWallpaper) "Wallpaper colours are on. Pick a theme to use it instead."
            else "${(if (theme.preset == Themes.CUSTOM) "Custom" else (Themes.preset(theme.preset) ?: Themes.CLASSIC).name)} · every screen and the widget",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Themes.PRESETS.forEach { p ->
                ThemeCard(p, selected = !usingWallpaper && theme.preset == p.id) { vm.setThemePreset(p.id) }
            }
            val custom = Themes.custom(theme.accent, theme.bannerStart, theme.bannerEnd)
            ThemeCard(custom, selected = !usingWallpaper && theme.preset == Themes.CUSTOM, label = "Custom") {
                if (theme.preset != Themes.CUSTOM || usingWallpaper) vm.setCustomTheme(theme.accent, theme.bannerStart, theme.bannerEnd)
                onCustom()
            }
        }
        if (theme.preset == Themes.CUSTOM && !usingWallpaper) {
            RowDivider()
            NavRow(
                Icons.Rounded.Tune, "Custom colours",
                "Accent ${Themes.hex(Themes.custom(theme.accent).accent)} · " +
                    if (theme.bannerStart == 0) "banner from the accent" else "own banner colours",
                onClick = onCustom,
            )
        }
        if (dynamicColorAvailable) {
            RowDivider()
            SettingSwitchRow(
                Icons.Rounded.Wallpaper, "Use my wallpaper colours", if (usingWallpaper) "On · Android picks the colours" else "Off",
                theme.dynamicColor,
                infoTitle = "Wallpaper colours",
                info = "Android 12 and later can colour apps to match your wallpaper, and the banner follows. Done green, " +
                    "overdue red and each category's colour stay the same so they always mean the same thing. The widget " +
                    "keeps the theme picked above.",
            ) { vm.setDynamicColor(it) }
        }
    }
}

/** A small preview of a theme: its banner gradient with an accent dot, and its name. Selected shows a check mark. */
@Composable
private fun ThemeCard(spec: ThemeSpec, selected: Boolean, label: String = spec.name, onClick: () -> Unit) {
    val scheme = spec.scheme(LocalBrand.current.dark)
    Column(
        Modifier
            .width(88.dp)
            .clip(RoundedCornerShape(Corners.tile))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(Corners.tile),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "$label theme"; stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(Corners.chip))
                .background(Brush.linearGradient(listOf(Color(spec.bannerStart), Color(spec.bannerEnd)))),
        ) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(Spacing.sm).size(16.dp).clip(CircleShape)
                    .background(Color(scheme.primary)).border(1.5.dp, Color.White, CircleShape),
            )
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(Spacing.xs).size(20.dp).clip(CircleShape).background(Color.White),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Color(spec.bannerStart)) }
            }
        }
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else null,
            modifier = Modifier.padding(top = Spacing.xs, bottom = Spacing.xxs),
        )
    }
}

/** Names for the Custom swatches, in the order of [Themes.SWATCHES], so each is announced by name. */
private val SwatchNames = listOf(
    "Indigo", "Blue", "Sky", "Cyan", "Teal", "Violet", "Purple", "Orchid",
    "Raspberry", "Pink", "Burnt orange", "Ochre", "Moss", "Cocoa", "Slate", "Charcoal",
)

/** Custom theme: an accent from the palette or the hue slider, and the banner either from the accent or two own colours. */
@Composable
private fun CustomThemeSheet(vm: MainViewModel, theme: ThemeChoice, onDismiss: () -> Unit) {
    var accent by remember { mutableStateOf(theme.accent) }
    var start by remember { mutableStateOf(theme.bannerStart) }
    var end by remember { mutableStateOf(theme.bannerEnd) }
    var hue by remember { mutableFloatStateOf(Themes.hue(theme.accent)) }
    fun apply() = vm.setCustomTheme(accent, start, end)
    val spec = remember(accent, start, end) { Themes.custom(accent, start, end) }

    SettingsSheetFrame("Custom colours", onDismiss) {
        // live preview: the banner as the main screen shows it
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Corners.card))
                .background(Brush.linearGradient(listOf(Color(spec.bannerStart), Color(spec.bannerEnd))))
                .padding(Spacing.lg),
        ) {
            Text("Good morning", color = OnBanner, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("3 of 5 done today", color = Color.White.copy(alpha = Themes.ON_BANNER_MUTED_ALPHA), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(Spacing.sm))
            Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = Spacing.md, vertical = Spacing.xs)) {
                Text("+ New task", color = Color(spec.light.primary), style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(
            "Colours are adjusted where needed so text stays readable, and kept apart from done green and overdue red.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FieldLabel("Accent")
        SwatchGrid(selected = accent) { accent = it; hue = Themes.hue(it); apply() }
        FieldLabel("Or any hue")
        Slider(
            value = hue, valueRange = 0f..359f,
            onValueChange = { hue = it; accent = Themes.fromHsl(it, 0.7f, 0.40f) },
            onValueChangeFinished = { apply() },
            modifier = Modifier.semantics { contentDescription = "Accent hue" },
        )

        FieldLabel("Banner")
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(
                selected = start == 0, onClick = { start = 0; end = 0; apply() }, label = { Text("From the accent") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = start != 0,
                onClick = { if (start == 0) { start = spec.bannerStart; end = spec.bannerEnd; apply() } },
                label = { Text("Choose two colours") }, modifier = Modifier.heightIn(min = 48.dp),
            )
        }
        if (start != 0) {
            FieldLabel("Banner start")
            SwatchGrid(selected = start) { start = it; apply() }
            FieldLabel("Banner end")
            SwatchGrid(selected = if (end == 0) spec.bannerEnd else end) { end = it; apply() }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
    }
}

/** The 16 curated swatches; the selected one has a check mark, not only a ring. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchGrid(selected: Int, onPick: (Int) -> Unit) {
    FlowRow(Modifier.selectableGroup()) {
        Themes.SWATCHES.forEachIndexed { i, c ->
            val isSelected = (selected and 0xFFFFFF) == (c and 0xFFFFFF)
            Box(
                Modifier.size(48.dp).selectable(isSelected, role = Role.RadioButton) { onPick(c) }
                    .semantics { contentDescription = SwatchNames.getOrElse(i) { Themes.hex(c) } },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                        .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { if (isSelected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Color.White) }
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---- tasks and study plan ---------------------------------------------------------------------------------------

/** How many categories there are, which plan is loaded, and importing your own plan from a PDF. */
@Composable
private fun TasksCard(vm: MainViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsState()
    val plan by vm.plan.collectAsState()
    val planLoaded by vm.planLoaded.collectAsState()
    val planIsExample by vm.planIsExample.collectAsState()
    val importing by vm.importing.collectAsState()
    val pickPdf = rememberPlanPdfPicker(vm)
    Column(Modifier.padding(vertical = Spacing.xs)) {
        NavRow(
            Icons.Rounded.Category, "Categories",
            when (categories.size) {
                0 -> "None yet. Type a new one when you add a task."
                1 -> "1 category · filter by it on the task list"
                else -> "${categories.size} categories · filter by them on the task list"
            },
            onClickLabel = "Go to the task list", onClick = onBack,
        )
        RowDivider()
        SettingRow(
            Icons.Rounded.School, "Study plan",
            when {
                planLoaded == false -> "Not loaded. Load the example or import your own."
                planIsExample -> "The example plan" + (plan?.title?.let { " · $it" } ?: "")
                else -> plan?.title ?: "Your imported plan"
            },
        )
        NavRow(
            Icons.Rounded.UploadFile, "Import my plan (PDF)",
            if (importing) "Reading…" else "Builds dated tasks and milestones from your PDF, on this phone",
            chevron = false, onClick = { if (!importing) pickPdf() },
        )
        RowDivider()
        val sampleActive by vm.sampleActive.collectAsState()
        val hasTasks by vm.hasTasks.collectAsState()
        var confirmClear by rememberSaveable { mutableStateOf(false) }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Clear sample data?") },
                text = { Text("Removes the invented tasks and categories, including any you edited or ticked off. Your own tasks stay.") },
                confirmButton = {
                    TextButton(onClick = { confirmClear = false; vm.clearSampleData() }) {
                        Text("Clear", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
            )
        }
        NavRow(
            if (sampleActive) Icons.Rounded.Delete else Icons.Rounded.AutoAwesome,
            if (sampleActive) "Clear sample data" else "Load sample data",
            when {
                sampleActive -> "Removes the invented tasks and categories. Your own tasks stay."
                hasTasks -> "Only available when your task list is empty"
                else -> "Fills the list with invented tasks and the example plan, to look around"
            },
            chevron = false,
            onClick = { if (sampleActive) confirmClear = true else if (!hasTasks) vm.loadSampleData() },
        )
    }
}

// ---- laptop sync -------------------------------------------------------------------------------------------------

/** Sync on or off with its last result, and the connection (in a sheet). */
@Composable
private fun SyncCard(vm: MainViewModel, s: SyncSettings, syncing: Boolean, onConnection: () -> Unit) {
    val status = syncStatusText(s.lastStatus, s.lastSyncMillis, syncing)
    val failed = !syncing && s.lastStatus.isNotEmpty() && !s.lastStatus.startsWith("Synced")
    Column(Modifier.padding(vertical = Spacing.xs)) {
        SettingSwitchRow(
            Icons.Rounded.CloudSync, "Sync with the laptop",
            when {
                !s.enabled -> if (s.configured) "Off" else "Off · set up the connection first"
                failed -> "On"
                else -> "On · $status"
            },
            s.enabled,
            warning = if (s.enabled && failed) status else null,
            infoTitle = "Laptop sync",
            info = "Sends your progress to BaseCamp on your laptop over the same Wi-Fi, never to a server. Everything works " +
                "on the phone without it. Uses the same BaseCamp code as the BudgetSync app.",
        ) { on ->
            when {
                !on -> vm.saveSync(false, s.host, s.port, s.code)
                s.configured -> vm.saveSync(true, s.host, s.port, s.code)
                else -> onConnection()
            }
        }
        RowDivider()
        NavRow(
            Icons.Rounded.Router, "Connection",
            buildString {
                append(
                    if (s.autoDiscover) "Found automatically" + if (s.host.isNotBlank()) " · backup ${s.host}" else ""
                    else if (s.host.isNotBlank()) "${s.host}:${s.port}" else "No address yet",
                )
                if (s.code.isBlank()) append(" · no code set")
            },
            onClick = onConnection,
        )
    }
}

// ---- updates ----------------------------------------------------------------------------------------------------

/** The current version, automatic checks, "Check now" with its result, the last check, and where updates come from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdatesCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    val update by vm.update.collectAsState()
    val checking by vm.checkingUpdate.collectAsState()
    val progress by vm.downloadProgress.collectAsState()
    val auto by vm.autoUpdate.collectAsState()
    val source by vm.updateSource.collectAsState()
    val lastChecked by vm.lastChecked.collectAsState()
    val installed = remember { Updater.installedVersion(ctx) }
    // Re-read the "install unknown apps" permission when coming back from Android's settings screen.
    var canInstall by remember { mutableStateOf(Updater.canInstall(ctx)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) canInstall = Updater.canInstall(ctx) }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val github = source == UpdateSource.GITHUB
    val lastText = if (lastChecked > 0) {
        "Last checked " + java.time.Instant.ofEpochMilli(lastChecked).atZone(java.time.ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
    } else "Not checked yet"

    Column(Modifier.padding(vertical = Spacing.xs)) {
        SettingRow(
            Icons.Rounded.SystemUpdate, "ToDo ${installed.second}",
            when (val u = update) {
                is UpdateCheck.Available -> "Version ${u.info.versionName} is available"
                is UpdateCheck.UpToDate -> "You're up to date"
                is UpdateCheck.Failed -> "Installed: ${installed.second} (build ${installed.first})"
                null -> "Installed: ${installed.second} (build ${installed.first})"
            } + " · $lastText",
            warning = (update as? UpdateCheck.Failed)?.message,
        ) {
            InfoButton(
                "App updates",
                if (github) "ToDo looks for a newer release on GitHub and installs it over this app, so your tasks, plan and " +
                    "settings are kept. Only api.github.com is contacted and no personal data is sent. The download is checked " +
                    "to be signed with the same key as this app before Android is asked to install it."
                else "Updates come from your laptop (BaseCamp) and install over this app, so your tasks, plan and settings are kept.",
            )
        }
        RowDivider()
        SettingSwitchRow(
            Icons.Rounded.Schedule, "Check for updates automatically",
            if (!github) "Only for GitHub updates. The laptop is checked when the app opens."
            else if (auto) "About once a day, when you're online" else "Off",
            auto,
        ) { vm.setAutoUpdate(it) }
        RowDivider()
        SettingSwitchRow(
            Icons.Rounded.Router, "Get updates from my laptop instead",
            if (github) "Off · updates come from GitHub" else "On · updates come from BaseCamp (set up laptop sync below)",
            !github,
        ) { vm.setUpdateSource(if (it) UpdateSource.LAPTOP else UpdateSource.GITHUB) }
        FlowRow(
            Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            OutlinedButton(onClick = { vm.checkForUpdate() }, enabled = !checking, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (checking && progress == null) "Checking…" else "Check now")
            }
            if (update is UpdateCheck.Available) {
                Button(
                    onClick = { if (canInstall) vm.installUpdate() else Updater.openInstallPermissionSettings(ctx) },
                    enabled = !checking, modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        when {
                            progress != null -> if ((progress ?: -1f) >= 0f) "Downloading ${((progress ?: 0f) * 100).toInt()}%" else "Downloading…"
                            canInstall -> "Download and install"
                            else -> "Allow installs, then tap again"
                        },
                    )
                }
            }
        }
        if (!canInstall && update is UpdateCheck.Available) {
            Text(
                "Android needs your OK once before an app can install updates. The button opens that setting for ToDo.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm),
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

/** Where to find BaseCamp: automatically on the Wi-Fi, a (backup) address and port, and the code; then save and test. */
@Composable
private fun ConnectionSheet(vm: MainViewModel, s: SyncSettings, syncing: Boolean, onDismiss: () -> Unit) {
    var host by rememberSaveable(s.host) { mutableStateOf(s.host) }
    var port by rememberSaveable(s.port) { mutableStateOf(s.port.toString()) }
    // not saveable on purpose: the pairing code stays out of saved instance state
    var code by remember(s.code) { mutableStateOf(s.code) }
    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val valid = code.isNotBlank() && portNumber != null && (host.isNotBlank() || s.autoDiscover)

    SettingsSheetFrame("Connection to BaseCamp", onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            SettingSwitchRow(
                Icons.Rounded.Wifi, "Find the laptop automatically",
                "Looks for BaseCamp on whatever Wi-Fi you're on, so a new network or IP address doesn't stop syncing.",
                s.autoDiscover, inset = false,
            ) { vm.setAutoDiscover(it) }
        }
        OutlinedTextField(
            value = host,
            onValueChange = { host = it.trim() },
            label = { Text(if (s.autoDiscover) "Backup address (your laptop's IP)" else "Laptop address (your laptop's IP)") },
            singleLine = true,
            shape = RoundedCornerShape(Corners.tile),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter(Char::isDigit).take(5) },
                label = { Text("Port") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(Corners.tile),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.trim().uppercase().take(24) },
                label = { Text("BaseCamp code") },
                singleLine = true,
                shape = RoundedCornerShape(Corners.tile),
                modifier = Modifier.weight(1.6f),
            )
        }
        Text(
            "The same code as in the BudgetSync app. BaseCamp shows it in its Settings." +
                if (!s.enabled) " Then turn on Sync with the laptop." else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { vm.saveSync(s.enabled, host, portNumber ?: s.port, code); if (!s.enabled) vm.syncNow() },
            enabled = valid && !syncing,
            shape = RoundedCornerShape(Corners.tile),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(if (syncing) "Working…" else "Save and test connection") }
        val failed = !syncing && s.lastStatus.isNotEmpty() && !s.lastStatus.startsWith("Synced")
        Text(
            syncStatusText(s.lastStatus, s.lastSyncMillis, syncing),
            style = MaterialTheme.typography.bodySmall,
            color = if (failed) badColor() else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- sheets and dialogs -----------------------------------------------------------------------------------------

/** A bottom sheet with a title that scrolls and stays above the keyboard and navigation bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheetFrame(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl)
                .navigationBarsPadding()
                .padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

/** The hour of a reminder, and a test notification. */
@Composable
private fun ReminderTimeDialog(
    title: String, hours: List<Int>, hour: Int, onPick: (Int) -> Unit, onTest: () -> Unit, onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                hours.forEach { h ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(hour == h, role = Role.RadioButton) { onPick(h); onDismiss() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = hour == h, onClick = null)
                        Text(hourText(h), Modifier.padding(start = Spacing.md), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onTest) { Text("Send a test notification") } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---- rows -------------------------------------------------------------------------------------------------------

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(horizontal = Spacing.md), color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * One setting: a tonal icon on the left, a title with its current value or a one-line summary under it, and an
 * optional control on the right. The value sits under the title, not beside it, so large fonts on narrow phones fit.
 */
@Composable
private fun SettingRow(
    icon: ImageVector, title: String, description: String?, modifier: Modifier = Modifier, inset: Boolean = true,
    warning: String? = null, trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp)
            .then(if (inset) Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm) else Modifier.padding(vertical = Spacing.sm)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TonalIcon(icon, MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            warning?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = badColor())
                    Spacer(Modifier.width(Spacing.xs))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = badColor())
                }
            }
        }
        trailing()
    }
}

/** A row that opens a sheet or dialog (with a chevron) or runs an action (without one). The whole row is the button. */
@Composable
private fun NavRow(
    icon: ImageVector, title: String, value: String?, warning: String? = null, chevron: Boolean = true,
    onClickLabel: String? = null, onClick: () -> Unit,
) {
    SettingRow(
        icon, title, value, warning = warning,
        modifier = Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick),
    ) {
        if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A setting with a switch on the right (the whole row toggles it) and, where the detail is really needed, an info button. */
@Composable
private fun SettingSwitchRow(
    icon: ImageVector, title: String, description: String?, checked: Boolean, warning: String? = null,
    infoTitle: String? = null, info: String? = null, inset: Boolean = true, onChange: (Boolean) -> Unit,
) {
    SettingRow(
        icon, title, description, inset = inset, warning = warning,
        modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
    ) {
        if (infoTitle != null && info != null) InfoButton(infoTitle, info)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A small info button that opens a dialog with the longer explanation. */
@Composable
private fun InfoButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Rounded.Info, contentDescription = "About $title", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        )
    }
}
