package app.todo.ui

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.todo.data.SchemeColors
import app.todo.data.ThemeChoice
import app.todo.data.ThemeMode
import app.todo.data.ThemeSpec
import app.todo.data.Themes

// The sister of the Budget app's look (gradient banner, soft tiles, rounded cards, notice cards), in ToDo's own
// indigo into teal ("Classic", the default), so the two never get mixed up. Since 1.4 the user can pick another colour
// theme in Settings, Appearance. The colours live in data/Themes.kt (pure, unit tested); here they become Compose
// colours and reach every screen through MaterialTheme.colorScheme and [LocalBrand].

/**
 * The theme's brand colours that are not Material roles: the banner gradient's two stops, and whether the app is
 * drawing dark right now (which may differ from the phone's setting). Read it with `LocalBrand.current`.
 */
@Immutable
data class Brand(val bannerStart: Color, val bannerEnd: Color, val dark: Boolean) {
    val gradient: Brush = Brush.linearGradient(listOf(bannerStart, bannerEnd))
}

private fun brandOf(spec: ThemeSpec, dark: Boolean) = Brand(Color(spec.bannerStart), Color(spec.bannerEnd), dark)

/** The current theme's brand colours; [ToDoTheme] provides them. Defaults to Classic (e.g. in previews). */
val LocalBrand = staticCompositionLocalOf { brandOf(Themes.CLASSIC, dark = false) }

/** The banner gradient of the current theme (Classic: indigo into teal). */
val HeaderGradient: Brush
    @Composable @ReadOnlyComposable get() = LocalBrand.current.gradient

/** Sits behind the status bar once the banner has scrolled away, so the white status icons stay readable. */
@Composable
fun StatusBarScrim(visible: Boolean, modifier: Modifier = Modifier) {
    if (visible) Spacer(modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(LocalBrand.current.bannerStart))
}

/** Text on the banner: white, and the muted white for secondary lines (at least 4.5:1 on every theme but Classic's teal end). */
val OnBanner = Color(Themes.ON_BANNER)
val OnBannerMuted = Color.White.copy(alpha = 0.85f)

/** Every role of [this] as a Compose colour scheme. Classic gives back exactly the scheme ToDo always had. */
fun SchemeColors.toColorScheme(dark: Boolean): ColorScheme {
    val c = { v: Int -> Color(v) }
    return if (dark) darkColorScheme(
        primary = c(primary), onPrimary = c(onPrimary), primaryContainer = c(primaryContainer), onPrimaryContainer = c(onPrimaryContainer),
        inversePrimary = c(inversePrimary),
        secondary = c(secondary), onSecondary = c(onSecondary), secondaryContainer = c(secondaryContainer), onSecondaryContainer = c(onSecondaryContainer),
        tertiary = c(tertiary), onTertiary = c(onTertiary), tertiaryContainer = c(tertiaryContainer), onTertiaryContainer = c(onTertiaryContainer),
        background = c(background), onBackground = c(onBackground), surface = c(surface), onSurface = c(onSurface),
        surfaceVariant = c(surfaceVariant), onSurfaceVariant = c(onSurfaceVariant), surfaceTint = c(surfaceTint),
        inverseSurface = c(inverseSurface), inverseOnSurface = c(inverseOnSurface),
        error = c(error), onError = c(onError), errorContainer = c(errorContainer), onErrorContainer = c(onErrorContainer),
        outline = c(outline), outlineVariant = c(outlineVariant), scrim = c(scrim),
        surfaceBright = c(surfaceBright), surfaceDim = c(surfaceDim),
        surfaceContainerLowest = c(surfaceContainerLowest), surfaceContainerLow = c(surfaceContainerLow), surfaceContainer = c(surfaceContainer),
        surfaceContainerHigh = c(surfaceContainerHigh), surfaceContainerHighest = c(surfaceContainerHighest),
    ) else lightColorScheme(
        primary = c(primary), onPrimary = c(onPrimary), primaryContainer = c(primaryContainer), onPrimaryContainer = c(onPrimaryContainer),
        inversePrimary = c(inversePrimary),
        secondary = c(secondary), onSecondary = c(onSecondary), secondaryContainer = c(secondaryContainer), onSecondaryContainer = c(onSecondaryContainer),
        tertiary = c(tertiary), onTertiary = c(onTertiary), tertiaryContainer = c(tertiaryContainer), onTertiaryContainer = c(onTertiaryContainer),
        background = c(background), onBackground = c(onBackground), surface = c(surface), onSurface = c(onSurface),
        surfaceVariant = c(surfaceVariant), onSurfaceVariant = c(onSurfaceVariant), surfaceTint = c(surfaceTint),
        inverseSurface = c(inverseSurface), inverseOnSurface = c(inverseOnSurface),
        error = c(error), onError = c(onError), errorContainer = c(errorContainer), onErrorContainer = c(onErrorContainer),
        outline = c(outline), outlineVariant = c(outlineVariant), scrim = c(scrim),
        surfaceBright = c(surfaceBright), surfaceDim = c(surfaceDim),
        surfaceContainerLowest = c(surfaceContainerLowest), surfaceContainerLow = c(surfaceContainerLow), surfaceContainer = c(surfaceContainer),
        surfaceContainerHigh = c(surfaceContainerHigh), surfaceContainerHighest = c(surfaceContainerHighest),
    )
}

/** Whether [choice] draws dark right now. */
@Composable
fun isDarkFor(choice: ThemeChoice): Boolean = when (choice.mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Wallpaper colours can be used (Android 12 and later). */
val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Spacing on a 4/8 dp grid. Screens use [Spacing.screen] at the sides and [Spacing.md] between cards. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** Side margin of everything below the banner. */
    val screen = 16.dp
}

/** Corner radii: cards 20, tiles and fields 14, chips 12, banner bottom 32 (ToDo's own, rounder than Budget's). */
object Corners {
    val card = 20.dp
    val tile = 14.dp
    val chip = 12.dp
    val banner = 32.dp
}

/**
 * The app's theme: [choice] (mode, colour theme, custom colours, wallpaper colours) from Settings, Appearance.
 * Light or Dark from the user also wins over the phone's setting for code that asks `isSystemInDarkTheme()`, because
 * the configuration seen inside is switched to match.
 */
@Composable
fun ToDoTheme(choice: ThemeChoice = ThemeChoice(), content: @Composable () -> Unit) {
    val dark = isDarkFor(choice)
    val spec = remember(choice.preset, choice.accent, choice.bannerStart, choice.bannerEnd) { Themes.resolve(choice) }
    val context = LocalContext.current
    val useDynamic = choice.dynamicColor && dynamicColorAvailable
    val scheme = if (useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        remember(spec, dark) { spec.scheme(dark).toColorScheme(dark) }
    }
    val brand = if (useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // the banner follows the wallpaper too: a gradient made from its main colour, darkened until text on it reads
        val wallpaperPrimary = dynamicLightColorScheme(context).primary.toArgb()
        remember(wallpaperPrimary, dark) { brandOf(Themes.derive("wallpaper", "Wallpaper", wallpaperPrimary), dark) }
    } else {
        remember(spec, dark) { brandOf(spec, dark) }
    }

    val config = LocalConfiguration.current
    val themedConfig = remember(config, dark) {
        Configuration(config).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
    }
    CompositionLocalProvider(LocalConfiguration provides themedConfig, LocalBrand provides brand) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

// ToDo's meaning colours: the same in every theme, so done, a warning and overdue always look the same. They follow
// the mode the app draws in (which may be forced Light or Dark in Settings).

/** Green for "done" and "on track", readable in both modes. */
@Composable
fun goodColor(): Color = Color(if (LocalBrand.current.dark) Themes.DONE.second else Themes.DONE.first)

@Composable
fun warnColor(): Color = Color(if (LocalBrand.current.dark) Themes.WARN.second else Themes.WARN.first)

@Composable
fun badColor(): Color = Color(if (LocalBrand.current.dark) Themes.OVERDUE.second else Themes.OVERDUE.first)

/**
 * The gradient banner at the top of a screen. With [onBack] it shows a back arrow beside the title;
 * [actions] go on the right as round translucent buttons; [content] is whatever the screen shows inside it.
 */
@Composable
fun GradientHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(HeaderGradient, RoundedCornerShape(bottomStart = Corners.banner, bottomEnd = Corners.banner))
            .statusBarsPadding()
            .padding(start = if (onBack != null) Spacing.xs else Spacing.lg, end = Spacing.md, top = Spacing.md, bottom = 20.dp),
    ) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = OnBanner)
                }
            }
            Column(Modifier.weight(1f).padding(start = if (onBack != null) Spacing.xs else 0.dp)) {
                Text(
                    title, color = OnBanner, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                )
                subtitle?.let {
                    Text(it, color = OnBannerMuted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), content = actions)
        }
        Column(Modifier.padding(start = if (onBack != null) Spacing.md else 0.dp, end = Spacing.xs), content = content)
    }
}

/** A round translucent button on the banner (48 dp touch target). */
@Composable
fun HeaderAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.background(Color.White.copy(alpha = 0.16f), CircleShape)) {
        Icon(icon, contentDescription = description, tint = OnBanner)
    }
}

/** The plain card every list item and setting sits on. */
@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(Corners.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

/** An icon in a soft circle of its own colour: the badge on settings rows and notice cards. */
@Composable
fun TonalIcon(icon: ImageVector, tint: Color, size: Dp = 40.dp, iconSize: Dp = 22.dp, contentDescription: String? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** A tinted card for things that want attention, such as an update waiting to be installed. */
@Composable
fun NoticeCard(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        shape = RoundedCornerShape(Corners.card),
        colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.13f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.md, bottom = Spacing.md), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(tint.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f), content = content)
        }
    }
}

/** A small coloured pill, e.g. "You have the latest version". */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = Spacing.xs),
    )
}

/** The title above a group of cards: titleMedium, 8 dp above, announced as a heading. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.padding(top = Spacing.sm).semantics { heading() },
    )
}

/** A setting with a title, an optional explanation, and a switch on the right. */
@Composable
fun SwitchRow(title: String, explanation: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            explanation?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.padding(start = Spacing.md))
    }
}
