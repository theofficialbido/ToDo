package com.bido.todo.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.bido.todo.data.Themes
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Classic theme must look exactly as ToDo did before themes existed. The schemes below are copied verbatim from
 * Theme.kt as it was in 1.3; every role of the Compose colour scheme Classic now produces is compared with them.
 */
class ClassicThemeTest {
    private val legacyLight = lightColorScheme(
        primary = Color(0xFF4553C4),
        secondary = Color(0xFF00897B),
        tertiary = Color(0xFFB26A00),
        background = Color(0xFFF6F7FB),
        surface = Color.White,
        surfaceVariant = Color(0xFFE8EAF6),
        onSurfaceVariant = Color(0xFF5F6477),
    )

    private val legacyDark = darkColorScheme(
        primary = Color(0xFF9FA8F0),
        onPrimary = Color(0xFF10131A),
        secondary = Color(0xFF4DB6AC),
        tertiary = Color(0xFFF5BF6B),
        background = Color(0xFF10131A),
        surface = Color(0xFF1B1F2A),
        surfaceVariant = Color(0xFF2A2F3E),
        onSurfaceVariant = Color(0xFFA6ABBD),
    )

    @Test fun classicLightIsUnchanged() {
        assertEquals(legacyLight.toString(), Themes.CLASSIC.light.toColorScheme(dark = false).toString())
    }

    @Test fun classicDarkIsUnchanged() {
        assertEquals(legacyDark.toString(), Themes.CLASSIC.dark.toColorScheme(dark = true).toString())
    }

    @Test fun classicBannerIsIndigoIntoTeal() {
        assertEquals(Color(0xFF4553C4), Color(Themes.CLASSIC.bannerStart))
        assertEquals(Color(0xFF00897B), Color(Themes.CLASSIC.bannerEnd))
    }
}
