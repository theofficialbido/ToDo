package app.todo.data

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Light, dark, or whatever the phone is set to. */
enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/**
 * What the user chose in Settings, Appearance. [accent], [bannerStart] and [bannerEnd] are only used by the Custom theme;
 * a banner stop of 0 means "work it out from the accent". [dynamicColor] (Android 12 and later) takes the Material
 * colours from the wallpaper instead.
 */
data class ThemeChoice(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val preset: String = Themes.DEFAULT,
    val accent: Int = Themes.DEFAULT_CUSTOM_ACCENT,
    val bannerStart: Int = 0,
    val bannerEnd: Int = 0,
    val dynamicColor: Boolean = false,
)

/** One mode's Material colours as 0xAARRGGBB: every role of a Material 3 colour scheme. */
data class SchemeColors(
    val primary: Int, val onPrimary: Int, val primaryContainer: Int, val onPrimaryContainer: Int, val inversePrimary: Int,
    val secondary: Int, val onSecondary: Int, val secondaryContainer: Int, val onSecondaryContainer: Int,
    val tertiary: Int, val onTertiary: Int, val tertiaryContainer: Int, val onTertiaryContainer: Int,
    val background: Int, val onBackground: Int, val surface: Int, val onSurface: Int,
    val surfaceVariant: Int, val onSurfaceVariant: Int, val surfaceTint: Int,
    val inverseSurface: Int, val inverseOnSurface: Int,
    val error: Int, val onError: Int, val errorContainer: Int, val onErrorContainer: Int,
    val outline: Int, val outlineVariant: Int, val scrim: Int,
    val surfaceBright: Int, val surfaceDim: Int,
    val surfaceContainerLowest: Int, val surfaceContainerLow: Int, val surfaceContainer: Int,
    val surfaceContainerHigh: Int, val surfaceContainerHighest: Int,
) {
    /** Every surface body text can sit on. */
    val textSurfaces: List<Int>
        get() = listOf(background, surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh)
}

/**
 * A whole colour theme: its banner gradient (two stops; white text on it, and the app's muted whites, stay at least
 * 4.5:1 for every theme except Classic, which is kept exactly as it always was), the accent shown on its preview card,
 * and the light and dark Material colours.
 */
data class ThemeSpec(
    val id: String, val name: String, val accent: Int, val bannerStart: Int, val bannerEnd: Int,
    val light: SchemeColors, val dark: SchemeColors,
) {
    fun scheme(dark: Boolean) = if (dark) this.dark else light
}

/**
 * The colour themes and the pure colour maths behind them: contrast ratios (WCAG 2), HSL, tones (CIE L*), and deriving a
 * full, readable scheme from one accent colour. No Android or Compose here, so it is unit tested on the JVM.
 *
 * ToDo's meaning colours are not part of a theme: done/on-track green, overdue red, the amber warning and each
 * category's colour stay the same in every theme, so they always mean the same thing. Accents are kept apart from
 * the green and the red.
 */
object Themes {
    const val DEFAULT = "classic"
    const val CUSTOM = "custom"
    const val DEFAULT_CUSTOM_ACCENT = 0xFF0B6BA8.toInt()

    /** Text on the banner: white, and white at 80 % (the faintest the app uses, e.g. the date under the greeting). */
    const val ON_BANNER = 0xFFFFFFFF.toInt()
    const val ON_BANNER_MUTED_ALPHA = 0.80f
    /** The translucent white tiles on the banner (the counters), with their 90 % white labels. */
    const val BANNER_TILE_ALPHA = 0.16f
    const val BANNER_TILE_LABEL_ALPHA = 0.90f

    /** ToDo's meaning colours (light, dark): done / on track, overdue, warning. The same in every theme. */
    val DONE = 0xFF2E9E6B.toInt() to 0xFF81C784.toInt()
    val OVERDUE = 0xFFD64545.toInt() to 0xFFEF9A9A.toInt()
    val WARN = 0xFFB26A00.toInt() to 0xFFFFCC80.toInt()

    const val BODY_CONTRAST = 4.5
    const val BANNER_CONTRAST = 4.5

    // ---- contrast and colour spaces ---------------------------------------------------------------------------

    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF
    fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun linear(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    /** WCAG relative luminance, 0 (black) to 1 (white). Alpha is ignored. */
    fun luminance(c: Int): Double = 0.2126 * linear(r(c)) + 0.7152 * linear(g(c)) + 0.0722 * linear(b(c))

    /** WCAG contrast ratio, 1 to 21. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** [fg] at [alpha] drawn over [bg]. */
    fun over(fg: Int, alpha: Float, bg: Int): Int = rgb(
        (r(fg) * alpha + r(bg) * (1 - alpha)).roundToInt(),
        (g(fg) * alpha + g(bg) * (1 - alpha)).roundToInt(),
        (b(fg) * alpha + b(bg) * (1 - alpha)).roundToInt(),
    )

    /** Hue (0–360), saturation and lightness (0–1). */
    fun toHsl(c: Int): FloatArray {
        val rf = r(c) / 255f; val gf = g(c) / 255f; val bf = b(c) / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf))
        val l = (mx + mn) / 2
        if (mx == mn) return floatArrayOf(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2 - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            rf -> ((gf - bf) / d + (if (gf < bf) 6 else 0))
            gf -> ((bf - rf) / d + 2)
            else -> ((rf - gf) / d + 4)
        } * 60f
        return floatArrayOf(h, s, l)
    }

    fun fromHsl(h: Float, s: Float, l: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f / 360f
        val ss = s.coerceIn(0f, 1f); val ll = l.coerceIn(0f, 1f)
        if (ss == 0f) { val v = (ll * 255).roundToInt(); return rgb(v, v, v) }
        val q = if (ll < 0.5f) ll * (1 + ss) else ll + ss - ll * ss
        val p = 2 * ll - q
        fun hue(t0: Float): Float {
            var t = t0
            if (t < 0) t += 1f
            if (t > 1) t -= 1f
            return when {
                t < 1f / 6 -> p + (q - p) * 6 * t
                t < 1f / 2 -> q
                t < 2f / 3 -> p + (q - p) * (2f / 3 - t) * 6
                else -> p
            }
        }
        return rgb((hue(hh + 1f / 3) * 255).roundToInt(), (hue(hh) * 255).roundToInt(), (hue(hh - 1f / 3) * 255).roundToInt())
    }

    fun hue(c: Int): Float = toHsl(c)[0]

    private fun labF(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116

    /** CIE L* (perceived lightness, 0–100): the "tone" of Material's tonal palettes. */
    fun tone(c: Int): Double = 116 * labF(luminance(c)) - 16

    /** CIE L*a*b*, for telling colours apart. */
    fun lab(c: Int): DoubleArray {
        val rl = linear(r(c)); val gl = linear(g(c)); val bl = linear(b(c))
        val x = (0.4124 * rl + 0.3576 * gl + 0.1805 * bl) / 0.95047
        val y = 0.2126 * rl + 0.7152 * gl + 0.0722 * bl
        val z = (0.0193 * rl + 0.1192 * gl + 0.9505 * bl) / 1.08883
        return doubleArrayOf(116 * labF(y) - 16, 500 * (labF(x) - labF(y)), 200 * (labF(y) - labF(z)))
    }

    /** How different two colours look (CIE76 ΔE): about 2 is just noticeable, above 20 clearly different colours. */
    fun deltaE(a: Int, b: Int): Double {
        val la = lab(a); val lb = lab(b)
        return sqrt((la[0] - lb[0]).pow(2) + (la[1] - lb[1]).pow(2) + (la[2] - lb[2]).pow(2))
    }

    /** The colour of hue [h] and saturation [s] whose tone (L*) is [t]. */
    fun toneOf(h: Float, s: Float, t: Double): Int {
        var lo = 0f; var hi = 1f
        repeat(32) {
            val m = (lo + hi) / 2
            if (tone(fromHsl(h, s, m)) < t) lo = m else hi = m
        }
        return fromHsl(h, s, (lo + hi) / 2)
    }

    /**
     * [fg] made just dark enough (on light backgrounds) or light enough (on dark ones) to reach [min] contrast against
     * every colour in [bgs]; unchanged when it already does. Keeps the hue and saturation.
     */
    fun ensureContrast(fg: Int, bgs: List<Int>, min: Double): Int {
        if (bgs.all { contrast(fg, it) >= min }) return fg
        val (h, s, l) = toHsl(fg).let { Triple(it[0], it[1], it[2]) }
        val darken = bgs.map { luminance(it) }.average() > 0.18
        var lo = if (darken) 0f else l
        var hi = if (darken) l else 1f
        var best = if (darken) rgb(0, 0, 0) else rgb(255, 255, 255)
        repeat(32) {
            val m = (lo + hi) / 2
            val c = fromHsl(h, s, m)
            val ok = bgs.all { contrast(c, it) >= min }
            if (ok) { best = c; if (darken) lo = m else hi = m } else { if (darken) hi = m else lo = m }
        }
        return best
    }

    fun ensureContrast(fg: Int, bg: Int, min: Double) = ensureContrast(fg, listOf(bg), min)

    /**
     * Every line the app draws on the banner stays readable on [stop]: white titles, the 80 % white date and
     * subtitles, and the 90 % white labels on the translucent counter tiles.
     */
    fun bannerReadable(stop: Int): Boolean {
        val tile = over(ON_BANNER, BANNER_TILE_ALPHA, stop)
        return contrast(ON_BANNER, stop) >= BANNER_CONTRAST &&
            contrast(over(ON_BANNER, ON_BANNER_MUTED_ALPHA, stop), stop) >= BANNER_CONTRAST &&
            contrast(ON_BANNER, tile) >= BANNER_CONTRAST &&
            contrast(over(ON_BANNER, BANNER_TILE_LABEL_ALPHA, tile), tile) >= BANNER_CONTRAST
    }

    /** [stop] darkened just enough for [bannerReadable]. */
    fun readableBannerStop(stop: Int): Int {
        if (bannerReadable(stop)) return stop
        val hsl = toHsl(stop)
        var lo = 0f; var hi = hsl[2]; var best = fromHsl(hsl[0], hsl[1], 0f)
        repeat(32) {
            val m = (lo + hi) / 2
            val c = fromHsl(hsl[0], hsl[1], m)
            if (bannerReadable(c)) { best = c; lo = m } else hi = m
        }
        return best
    }

    private fun hueDistance(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return if (d > 180f) 360f - d else d }

    /**
     * A custom accent moved off the hues of done green and overdue red (by at most [MIN_STATUS_HUE_GAP] degrees), so
     * the accent never reads as "done" or "overdue". Greys are left alone.
     */
    fun distinctFromStatus(accent: Int): Int {
        val hsl = toHsl(accent)
        if (hsl[1] < 0.15f) return accent
        var h = hsl[0]
        for (status in listOf(hue(DONE.first), hue(OVERDUE.first))) {
            val d = hueDistance(h, status)
            if (d < MIN_STATUS_HUE_GAP) {
                val dir = if (((h - status + 540f) % 360f) - 180f >= 0) 1 else -1
                h = status + dir * MIN_STATUS_HUE_GAP
            }
        }
        return if (h == hsl[0]) accent else fromHsl(h, hsl[1], hsl[2])
    }
    const val MIN_STATUS_HUE_GAP = 20f

    // ---- deriving a scheme from one accent --------------------------------------------------------------------

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    // The roles every derived theme shares with Classic: ToDo's amber as tertiary, and Material's standard error red.
    private val LIGHT_TERTIARY = intArrayOf(WARN.first, WHITE, 0xFFFFE7C2.toInt(), 0xFF3D2600.toInt())
    private val DARK_TERTIARY = intArrayOf(0xFFF5BF6B.toInt(), 0xFF422C00.toInt(), 0xFF5C4100.toInt(), 0xFFFFDDB0.toInt())
    private val LIGHT_ERROR = intArrayOf(0xFFB3261E.toInt(), WHITE, 0xFFF9DEDC.toInt(), 0xFF410E0B.toInt())
    private val DARK_ERROR = intArrayOf(0xFFF2B8B5.toInt(), 0xFF601410.toInt(), 0xFF8C1D18.toInt(), 0xFFF9DEDC.toInt())

    /**
     * A full light and dark scheme from one [accent] (its hue and saturation make the tonal palette) and the banner's
     * [bannerStart]/[bannerEnd] (0 = derived from the accent). [neutral] keeps surfaces grey; [amoled] makes dark
     * surfaces black. Text roles are pushed to at least 4.5:1 on every surface they sit on, and the banner stops are
     * darkened until every line of text on them is too.
     */
    fun derive(
        id: String, name: String, accent: Int, bannerStart: Int = 0, bannerEnd: Int = 0,
        neutral: Boolean = false, amoled: Boolean = false,
    ): ThemeSpec {
        val hsl = toHsl(accent)
        // A grey accent stays grey: forcing saturation here turned #4E4E4E into a reddish banner and pink surfaces.
        val achromatic = hsl[1] < 0.08f
        val h = hsl[0]; val s = if (achromatic) 0f else max(hsl[1], 0.25f)
        val tint = if (achromatic) 0f else if (neutral) 0.05f else 0.20f
        val start = readableBannerStop(if (bannerStart != 0) bannerStart else toneOf(h, s, 36.0))
        val end = readableBannerStop(if (bannerEnd != 0) bannerEnd else toneOf(h + 18f, s, 26.0))
        val h2 = if (toHsl(end)[1] < 0.12f) h else hue(end)
        val s2 = if (achromatic && toHsl(end)[1] < 0.12f) 0f else max(toHsl(end)[1], 0.25f)

        val lBackground = toneOf(h, tint, 97.2)
        val lLow = toneOf(h, tint, 96.5); val lCont = toneOf(h, tint, 95.0)
        val lHigh = toneOf(h, tint, 93.5); val lHighest = toneOf(h, tint, 92.0)
        val lSurfaces = listOf(WHITE, lBackground, lLow, lCont, lHigh, lHighest)
        val lOnSurface = ensureContrast(toneOf(h, tint, 11.0), lSurfaces, 7.0)
        val lSurfaceVariant = toneOf(h, tint * 1.4f, 93.0)
        val lOnSurfaceVariant = ensureContrast(toneOf(h, tint * 0.8f, 42.0), lSurfaces + lSurfaceVariant, BODY_CONTRAST)
        val lPrimary = ensureContrast(accent, lSurfaces.take(4), BODY_CONTRAST)
        val lPrimaryContainer = toneOf(h, s * 0.55f, 90.0)
        val lSecondary = ensureContrast(toneOf(h2, s2, 35.0), lSurfaces.take(4), BODY_CONTRAST)
        val lSecondaryContainer = toneOf(h, s * 0.35f, 91.0)

        val dTint = tint * 0.8f
        val dBackground = if (amoled) BLACK else toneOf(h, dTint, 6.0)
        val dSurface = if (amoled) toneOf(h, dTint, 4.0) else toneOf(h, dTint, 11.0)
        val dLowest = if (amoled) BLACK else toneOf(h, dTint, 4.0)
        val dLow = toneOf(h, dTint, if (amoled) 6.0 else 9.5)
        val dCont = toneOf(h, dTint, if (amoled) 8.0 else 12.0)
        val dHigh = toneOf(h, dTint, if (amoled) 12.0 else 16.0)
        val dHighest = toneOf(h, dTint, if (amoled) 16.0 else 21.0)
        val dSurfaces = listOf(dSurface, dBackground, dLowest, dLow, dCont, dHigh, dHighest)
        val dOnSurface = ensureContrast(toneOf(h, tint * 0.5f, 92.0), dSurfaces, 7.0)
        val dSurfaceVariant = toneOf(h, dTint, if (amoled) 14.0 else 18.0)
        val dOnSurfaceVariant = ensureContrast(toneOf(h, tint * 0.6f, 72.0), dSurfaces + dSurfaceVariant, BODY_CONTRAST)
        val dPrimary = ensureContrast(toneOf(h, s, 80.0), dSurfaces.take(6), BODY_CONTRAST)
        val dPrimaryContainer = toneOf(h, s * 0.8f, 30.0)
        val dSecondary = ensureContrast(toneOf(h2, s2, 78.0), dSurfaces.take(5), BODY_CONTRAST)
        val dSecondaryContainer = toneOf(h, s * 0.3f, 28.0)

        // the inverse roles (snackbars): a dark surface in light mode, a light one in dark mode
        val lInverseSurface = toneOf(h, tint * 0.6f, 20.0)
        val dInverseSurface = toneOf(h, tint * 0.6f, 90.0)

        val light = SchemeColors(
            primary = lPrimary, onPrimary = WHITE,
            primaryContainer = lPrimaryContainer, onPrimaryContainer = ensureContrast(toneOf(h, s, 15.0), lPrimaryContainer, BODY_CONTRAST),
            inversePrimary = ensureContrast(toneOf(h, s, 80.0), lInverseSurface, BODY_CONTRAST),
            secondary = lSecondary, onSecondary = WHITE,
            secondaryContainer = lSecondaryContainer, onSecondaryContainer = ensureContrast(toneOf(h, s * 0.8f, 18.0), lSecondaryContainer, BODY_CONTRAST),
            tertiary = LIGHT_TERTIARY[0], onTertiary = LIGHT_TERTIARY[1], tertiaryContainer = LIGHT_TERTIARY[2], onTertiaryContainer = LIGHT_TERTIARY[3],
            background = lBackground, onBackground = lOnSurface, surface = WHITE, onSurface = lOnSurface,
            surfaceVariant = lSurfaceVariant, onSurfaceVariant = lOnSurfaceVariant, surfaceTint = lPrimary,
            inverseSurface = lInverseSurface, inverseOnSurface = toneOf(h, tint * 0.6f, 95.0),
            error = LIGHT_ERROR[0], onError = LIGHT_ERROR[1], errorContainer = LIGHT_ERROR[2], onErrorContainer = LIGHT_ERROR[3],
            outline = toneOf(h, tint * 0.6f, 57.0), outlineVariant = toneOf(h, tint, 90.0), scrim = BLACK,
            surfaceBright = lBackground, surfaceDim = toneOf(h, tint, 87.0),
            surfaceContainerLowest = WHITE, surfaceContainerLow = lLow, surfaceContainer = lCont,
            surfaceContainerHigh = lHigh, surfaceContainerHighest = lHighest,
        )
        val dark = SchemeColors(
            primary = dPrimary, onPrimary = ensureContrast(toneOf(h, s, 20.0), dPrimary, BODY_CONTRAST),
            primaryContainer = dPrimaryContainer, onPrimaryContainer = ensureContrast(toneOf(h, s * 0.6f, 90.0), dPrimaryContainer, BODY_CONTRAST),
            inversePrimary = ensureContrast(toneOf(h, s, 40.0), dInverseSurface, BODY_CONTRAST),
            secondary = dSecondary, onSecondary = ensureContrast(toneOf(h2, s2, 20.0), dSecondary, BODY_CONTRAST),
            secondaryContainer = dSecondaryContainer, onSecondaryContainer = ensureContrast(toneOf(h, s * 0.4f, 90.0), dSecondaryContainer, BODY_CONTRAST),
            tertiary = DARK_TERTIARY[0], onTertiary = DARK_TERTIARY[1], tertiaryContainer = DARK_TERTIARY[2], onTertiaryContainer = DARK_TERTIARY[3],
            background = dBackground, onBackground = dOnSurface, surface = dSurface, onSurface = dOnSurface,
            surfaceVariant = dSurfaceVariant, onSurfaceVariant = dOnSurfaceVariant, surfaceTint = dPrimary,
            inverseSurface = dInverseSurface, inverseOnSurface = toneOf(h, tint * 0.6f, 20.0),
            error = DARK_ERROR[0], onError = DARK_ERROR[1], errorContainer = DARK_ERROR[2], onErrorContainer = DARK_ERROR[3],
            outline = toneOf(h, tint * 0.6f, 56.0), outlineVariant = toneOf(h, dTint, if (amoled) 14.0 else 19.0), scrim = BLACK,
            surfaceBright = toneOf(h, dTint, 24.0), surfaceDim = dBackground,
            surfaceContainerLowest = dLowest, surfaceContainerLow = dLow, surfaceContainer = dCont,
            surfaceContainerHigh = dHigh, surfaceContainerHighest = dHighest,
        )
        return ThemeSpec(id, name, lPrimary, start, end, light, dark)
    }

    // ---- the presets --------------------------------------------------------------------------------------------

    private fun c(v: Long) = v.toInt()

    /**
     * ToDo's own indigo-into-teal look, exactly as it was before themes existed (1.3): the colours the app always set,
     * and Material's standard colours for every role it left alone. Hand-made, not derived, and the default.
     */
    val CLASSIC = ThemeSpec(
        id = "classic", name = "Classic", accent = c(0xFF4553C4), bannerStart = c(0xFF4553C4), bannerEnd = c(0xFF00897B),
        light = SchemeColors(
            primary = c(0xFF4553C4), onPrimary = WHITE, primaryContainer = c(0xFFEADDFF), onPrimaryContainer = c(0xFF21005D),
            inversePrimary = c(0xFFD0BCFF),
            secondary = c(0xFF00897B), onSecondary = WHITE, secondaryContainer = c(0xFFE8DEF8), onSecondaryContainer = c(0xFF1D192B),
            tertiary = c(0xFFB26A00), onTertiary = WHITE, tertiaryContainer = c(0xFFFFD8E4), onTertiaryContainer = c(0xFF31111D),
            background = c(0xFFF6F7FB), onBackground = c(0xFF1D1B20), surface = WHITE, onSurface = c(0xFF1D1B20),
            surfaceVariant = c(0xFFE8EAF6), onSurfaceVariant = c(0xFF5F6477), surfaceTint = c(0xFF4553C4),
            inverseSurface = c(0xFF322F35), inverseOnSurface = c(0xFFF5EFF7),
            error = c(0xFFB3261E), onError = WHITE, errorContainer = c(0xFFF9DEDC), onErrorContainer = c(0xFF410E0B),
            outline = c(0xFF79747E), outlineVariant = c(0xFFCAC4D0), scrim = BLACK,
            surfaceBright = c(0xFFFEF7FF), surfaceDim = c(0xFFDED8E1),
            surfaceContainerLowest = WHITE, surfaceContainerLow = c(0xFFF7F2FA), surfaceContainer = c(0xFFF3EDF7),
            surfaceContainerHigh = c(0xFFECE6F0), surfaceContainerHighest = c(0xFFE6E0E9),
        ),
        dark = SchemeColors(
            primary = c(0xFF9FA8F0), onPrimary = c(0xFF10131A), primaryContainer = c(0xFF4F378B), onPrimaryContainer = c(0xFFEADDFF),
            inversePrimary = c(0xFF6750A4),
            secondary = c(0xFF4DB6AC), onSecondary = c(0xFF332D41), secondaryContainer = c(0xFF4A4458), onSecondaryContainer = c(0xFFE8DEF8),
            tertiary = c(0xFFF5BF6B), onTertiary = c(0xFF492532), tertiaryContainer = c(0xFF633B48), onTertiaryContainer = c(0xFFFFD8E4),
            background = c(0xFF10131A), onBackground = c(0xFFE6E0E9), surface = c(0xFF1B1F2A), onSurface = c(0xFFE6E0E9),
            surfaceVariant = c(0xFF2A2F3E), onSurfaceVariant = c(0xFFA6ABBD), surfaceTint = c(0xFF9FA8F0),
            inverseSurface = c(0xFFE6E0E9), inverseOnSurface = c(0xFF322F35),
            error = c(0xFFF2B8B5), onError = c(0xFF601410), errorContainer = c(0xFF8C1D18), onErrorContainer = c(0xFFF9DEDC),
            outline = c(0xFF938F99), outlineVariant = c(0xFF49454F), scrim = BLACK,
            surfaceBright = c(0xFF3B383E), surfaceDim = c(0xFF141218),
            surfaceContainerLowest = c(0xFF0F0D13), surfaceContainerLow = c(0xFF1D1B20), surfaceContainer = c(0xFF211F26),
            surfaceContainerHigh = c(0xFF2B2930), surfaceContainerHighest = c(0xFF36343B),
        ),
    )

    val PRESETS: List<ThemeSpec> = listOf(
        CLASSIC,
        derive("ocean", "Ocean", c(0xFF0B6BA8), c(0xFF0B5A85), c(0xFF1B3F86)),
        derive("lagoon", "Lagoon", c(0xFF1B7A70), c(0xFF00605A), c(0xFF0B4560)),
        derive("plum", "Plum", c(0xFF7B4BB0), c(0xFF5E3592), c(0xFF3A2470)),
        derive("sunset", "Sunset", c(0xFFA8461A), c(0xFF8E3A1C), c(0xFF6E2048)),
        derive("rose", "Rose", c(0xFFAD2F6B), c(0xFF8A2A5C), c(0xFF55204E)),
        derive("graphite", "Graphite", c(0xFF3D5A80), c(0xFF3A4048), c(0xFF1F2328), neutral = true),
        derive("midnight", "Midnight", c(0xFF2468DC), c(0xFF262C66), c(0xFF0B1026), amoled = true),
    )

    fun preset(id: String): ThemeSpec? = PRESETS.firstOrNull { it.id == id }

    /** The curated accents offered for Custom: 16 that read well in both modes, none of them done green or overdue red. */
    val SWATCHES: List<Int> = listOf(
        0xFF4553C4, 0xFF1565C0, 0xFF0277BD, 0xFF00838F, 0xFF00796B, 0xFF5E35B1, 0xFF7B1FA2, 0xFF9C27B0,
        0xFFAD1457, 0xFFC2185B, 0xFFB4500F, 0xFF8D6E00, 0xFF5B6E1F, 0xFF6D4C41, 0xFF546E7A, 0xFF4E4E4E,
    ).map { it.toInt() }

    /** The theme to draw for [choice] (wallpaper colours are applied on top by the UI, which needs Android). */
    fun resolve(choice: ThemeChoice): ThemeSpec =
        if (choice.preset == CUSTOM) custom(choice.accent, choice.bannerStart, choice.bannerEnd)
        else preset(choice.preset) ?: CLASSIC

    /** The Custom theme for [accent] (moved off the done and overdue hues) and optional banner stops. */
    fun custom(accent: Int, bannerStart: Int = 0, bannerEnd: Int = 0): ThemeSpec =
        derive(CUSTOM, "Custom", distinctFromStatus(accent or (0xFF shl 24)), bannerStart, bannerEnd)

    /** The preset whose accent hue is closest to [accent], for places that can only show prebuilt colours (the widget). */
    fun nearestPreset(accent: Int): ThemeSpec {
        val hsl = toHsl(accent)
        if (hsl[1] < 0.15f) return preset("graphite")!!
        return PRESETS.filter { it.id != "graphite" }.minBy { hueDistance(hue(it.accent), hsl[0]) }
    }

    /** The preset the home-screen widget draws for [choice]: the chosen one, or the closest one for Custom. */
    fun widgetPreset(choice: ThemeChoice): ThemeSpec =
        if (choice.preset == CUSTOM) nearestPreset(custom(choice.accent).accent) else preset(choice.preset) ?: CLASSIC

    /** "#4553C4". */
    fun hex(c: Int): String = String.format("#%06X", c and 0xFFFFFF)
}
