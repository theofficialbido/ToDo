package app.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThemesTest {
    private fun hex(c: Int) = Themes.hex(c)

    private fun assertContrast(what: String, fg: Int, bg: Int, min: Double) {
        val r = Themes.contrast(fg, bg)
        assertTrue("$what: ${hex(fg)} on ${hex(bg)} is ${"%.2f".format(r)}:1, needs $min", r >= min - 1e-9)
    }

    /** Every pair of roles the app draws text with, in one mode. */
    private fun checkScheme(name: String, s: SchemeColors, classic: Boolean = false) {
        s.textSurfaces.forEach { bg ->
            assertContrast("$name onSurface", s.onSurface, bg, 4.5)
            assertContrast("$name onBackground", s.onBackground, bg, 4.5)
            assertContrast("$name onSurfaceVariant", s.onSurfaceVariant, bg, 4.5)
        }
        listOf(s.background, s.surface, s.surfaceContainerLow).forEach { bg ->
            assertContrast("$name primary as text", s.primary, bg, 4.5)
            assertContrast("$name error as text", s.error, bg, 4.5)
        }
        assertContrast("$name onPrimary", s.onPrimary, s.primary, 4.5)
        assertContrast("$name onPrimaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
        // Classic's teal with white on it is 4.3:1, as it always was (it fills ticked checkboxes; no text sits on it)
        assertContrast("$name onSecondary", s.onSecondary, s.secondary, if (classic) 4.3 else 4.5)
        assertContrast("$name onSecondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5)
        assertContrast("$name onTertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer, 4.5)
        assertContrast("$name onErrorContainer", s.onErrorContainer, s.errorContainer, 4.5)
        assertContrast("$name onSurfaceVariant on surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, 4.5)
        assertContrast("$name inverseOnSurface", s.inverseOnSurface, s.inverseSurface, 4.5)
        assertContrast("$name inversePrimary (snackbar action)", s.inversePrimary, s.inverseSurface, 4.5)
    }

    /** Every line of text the app draws on the banner, at both ends of the gradient. */
    private fun checkBanner(t: ThemeSpec) {
        listOf(t.bannerStart, t.bannerEnd).forEach { stop ->
            assertContrast("${t.id} banner text", Themes.ON_BANNER, stop, 4.5)
            assertContrast("${t.id} banner muted text", Themes.over(Themes.ON_BANNER, Themes.ON_BANNER_MUTED_ALPHA, stop), stop, 4.5)
            val tile = Themes.over(Themes.ON_BANNER, Themes.BANNER_TILE_ALPHA, stop)
            assertContrast("${t.id} banner tile figure", Themes.ON_BANNER, tile, 4.5)
            assertContrast("${t.id} banner tile label", Themes.over(Themes.ON_BANNER, Themes.BANNER_TILE_LABEL_ALPHA, tile), tile, 4.5)
        }
        // the light primary is the text colour of the widget's white "+ New task" button
        assertContrast("${t.id} accent on white", t.light.primary, 0xFFFFFFFF.toInt(), 4.5)
    }

    @Test fun everyPresetIsReadableInLightAndDark() {
        assertEquals(8, Themes.PRESETS.size)
        Themes.PRESETS.forEach { t ->
            checkScheme("${t.id} light", t.light, classic = t.id == "classic")
            checkScheme("${t.id} dark", t.dark, classic = t.id == "classic")
            if (t.id != "classic") checkBanner(t)
            println("${t.name}: accent ${hex(t.accent)} banner ${hex(t.bannerStart)}→${hex(t.bannerEnd)} " +
                "light primary ${hex(t.light.primary)} secondary ${hex(t.light.secondary)} bg ${hex(t.light.background)} · " +
                "dark primary ${hex(t.dark.primary)} bg ${hex(t.dark.background)} surface ${hex(t.dark.surface)}")
        }
    }

    @Test fun presetIdsAreUniqueAndClassicIsTheDefault() {
        assertEquals(Themes.PRESETS.size, Themes.PRESETS.map { it.id }.toSet().size)
        assertEquals("classic", Themes.PRESETS.first().id)
        assertEquals(Themes.CLASSIC, Themes.resolve(ThemeChoice()))
        assertEquals(Themes.CLASSIC, Themes.resolve(ThemeChoice(preset = "gone")))
    }

    /** Classic is ToDo's look from before themes existed, unchanged (the full scheme is compared in ClassicThemeTest). */
    @Test fun classicIsExactlyTheOriginalLook() {
        val c = Themes.CLASSIC
        assertEquals("#4553C4", hex(c.bannerStart))
        assertEquals("#00897B", hex(c.bannerEnd))
        assertEquals("#4553C4", hex(c.light.primary))
        assertEquals("#00897B", hex(c.light.secondary))
        assertEquals("#B26A00", hex(c.light.tertiary))
        assertEquals("#F6F7FB", hex(c.light.background))
        assertEquals("#FFFFFF", hex(c.light.surface))
        assertEquals("#E8EAF6", hex(c.light.surfaceVariant))
        assertEquals("#5F6477", hex(c.light.onSurfaceVariant))
        assertEquals("#9FA8F0", hex(c.dark.primary))
        assertEquals("#10131A", hex(c.dark.onPrimary))
        assertEquals("#4DB6AC", hex(c.dark.secondary))
        assertEquals("#F5BF6B", hex(c.dark.tertiary))
        assertEquals("#10131A", hex(c.dark.background))
        assertEquals("#1B1F2A", hex(c.dark.surface))
        assertEquals("#2A2F3E", hex(c.dark.surfaceVariant))
        assertEquals("#A6ABBD", hex(c.dark.onSurfaceVariant))
        // White on the indigo end is comfortably readable; the teal end is 4.3:1, as it always was. Kept on purpose:
        // Classic must look exactly as before. Every other theme meets 4.5:1 at both ends.
        assertTrue(Themes.contrast(Themes.ON_BANNER, c.bannerStart) >= 4.5)
        assertTrue(Themes.contrast(Themes.ON_BANNER, c.bannerEnd) >= 4.3)
    }

    /** Accents stay clearly apart from done green and overdue red, so neither is mistaken for the theme colour. */
    @Test fun accentsStayDistinguishableFromMeaningColours() {
        Themes.PRESETS.forEach { t ->
            for ((name, pair) in listOf("done" to Themes.DONE, "overdue" to Themes.OVERDUE)) {
                val dl = Themes.deltaE(t.light.primary, pair.first)
                val dd = Themes.deltaE(t.dark.primary, pair.second)
                assertTrue("${t.id} light primary vs $name ΔE $dl", dl >= 15)
                assertTrue("${t.id} dark primary vs $name ΔE $dd", dd >= 15)
            }
            val dw = Themes.deltaE(t.light.primary, Themes.WARN.first)
            assertTrue("${t.id} light primary vs warning amber ΔE $dw", dw >= 15)
        }
    }

    @Test fun midnightIsBlackInDark() {
        val m = Themes.preset("midnight")!!
        assertEquals("#000000", hex(m.dark.background))
        assertTrue(Themes.luminance(m.dark.surface) < 0.005)
    }

    @Test fun customThemesAreReadableForEverySwatchAndHue() {
        assertEquals(16, Themes.SWATCHES.size)
        val accents = Themes.SWATCHES + (0 until 360 step 15).flatMap { h ->
            listOf(Themes.fromHsl(h.toFloat(), 0.7f, 0.45f), Themes.fromHsl(h.toFloat(), 1f, 0.75f), Themes.fromHsl(h.toFloat(), 0.9f, 0.2f))
        } + listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF808080.toInt())
        accents.forEach { a ->
            val t = Themes.custom(a)
            checkScheme("custom ${hex(a)} light", t.light)
            checkScheme("custom ${hex(a)} dark", t.dark)
            checkBanner(t)
        }
        // pale or neon banner stops are darkened until text on them is readable
        checkBanner(Themes.custom(0xFF1565C0.toInt(), 0xFFFFFF00.toInt(), 0xFFB3E5FC.toInt()))
    }

    @Test fun customAccentIsMovedOffDoneAndOverdueHues() {
        val green = Themes.fromHsl(Themes.hue(Themes.DONE.first), 0.6f, 0.35f)
        val moved = Themes.distinctFromStatus(green)
        val gap = kotlin.math.abs(Themes.hue(moved) - Themes.hue(Themes.DONE.first))
        assertTrue("moved by $gap", gap >= Themes.MIN_STATUS_HUE_GAP - 1)
        val red = Themes.fromHsl(5f, 0.6f, 0.45f)
        val movedRed = Themes.hue(Themes.distinctFromStatus(red))
        assertTrue("red moved to $movedRed", movedRed >= Themes.MIN_STATUS_HUE_GAP - 1 && movedRed < 180)
        val blue = 0xFF1565C0.toInt()
        assertEquals(blue, Themes.distinctFromStatus(blue))
        val grey = 0xFF808080.toInt()
        assertEquals(grey, Themes.distinctFromStatus(grey))
    }

    @Test fun contrastMatchesWcagReferenceValues() {
        assertEquals(21.0, Themes.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, Themes.contrast(0xFF777777.toInt(), 0xFF777777.toInt()), 0.0001)
        assertEquals(4.48, Themes.contrast(0xFF777777.toInt(), 0xFFFFFFFF.toInt()), 0.01)
    }

    @Test fun hslRoundTrips() {
        listOf(0xFF4553C4, 0xFF00897B, 0xFFD64545, 0xFF808080, 0xFFFFCC80).map { it.toInt() }.forEach { c ->
            val hsl = Themes.toHsl(c)
            val back = Themes.fromHsl(hsl[0], hsl[1], hsl[2])
            assertTrue("${hex(c)} → ${hex(back)}", Themes.deltaE(c, back) < 1.0)
        }
    }

    @Test fun ensureContrastOnlyChangesWhatFails() {
        val ok = 0xFF4553C4.toInt()
        assertEquals(ok, Themes.ensureContrast(ok, 0xFFFFFFFF.toInt(), 4.5))
        val pale = 0xFF9FA8F0.toInt()
        val fixed = Themes.ensureContrast(pale, 0xFFFFFFFF.toInt(), 4.5)
        assertTrue(Themes.contrast(fixed, 0xFFFFFFFF.toInt()) >= 4.5)
        assertTrue(Themes.contrast(fixed, 0xFFFFFFFF.toInt()) < 5.0)   // just enough, not black
        val dark = Themes.ensureContrast(0xFF203040.toInt(), 0xFF101418.toInt(), 4.5)
        assertTrue(Themes.contrast(dark, 0xFF101418.toInt()) >= 4.5)
    }

    @Test fun widgetFollowsThePresetOrTheClosestOneForCustom() {
        assertEquals("ocean", Themes.nearestPreset(0xFF0B6BA8.toInt()).id)
        assertEquals("graphite", Themes.nearestPreset(0xFF808080.toInt()).id)
        assertEquals("classic", Themes.widgetPreset(ThemeChoice()).id)
        assertEquals("plum", Themes.widgetPreset(ThemeChoice(preset = "plum")).id)
        assertEquals("ocean", Themes.widgetPreset(ThemeChoice(preset = Themes.CUSTOM, accent = 0xFF0B6BA8.toInt())).id)
    }

    /** Each widget background drawable has exactly its preset's banner stops (they are written out by hand). */
    @Test fun widgetBackgroundsMatchThePresets() {
        val dir = listOf(File("src/main/res/drawable"), File("app/src/main/res/drawable")).first { it.isDirectory }
        Themes.PRESETS.forEach { t ->
            val name = if (t.id == "classic") "widget_bg.xml" else "widget_bg_${t.id}.xml"
            val xml = File(dir, name).readText()
            assertTrue("$name start", xml.contains("android:startColor=\"${hex(t.bannerStart)}\"", ignoreCase = true))
            assertTrue("$name end", xml.contains("android:endColor=\"${hex(t.bannerEnd)}\"", ignoreCase = true))
        }
    }

    @Test fun aGreyCustomAccentGivesAGreyBannerAndSurfaces() {
        val t = Themes.custom(0xFF4E4E4E.toInt())
        listOf(t.bannerStart, t.bannerEnd, t.light.background, t.light.surfaceContainerHighest, t.dark.background, t.dark.surface).forEach {
            assertTrue("${Themes.hex(it)} should be grey", Themes.toHsl(it)[1] < 0.05f)
        }
    }
}
