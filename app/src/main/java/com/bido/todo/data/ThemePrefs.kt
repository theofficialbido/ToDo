package com.bido.todo.data

import android.content.Context

/**
 * Settings, Appearance: the mode, colour theme, custom colours and wallpaper colours, kept in their own small
 * preferences file ("appearance") so the app and the widget can both read them.
 */
object ThemePrefs {
    // ---- appearance (1.4) ---------------------------------------------------------------------------------------
    private const val FILE = "appearance"
    private const val KEY_MODE = "theme_mode"                 // ThemeMode name: SYSTEM, LIGHT, DARK
    private const val KEY_PRESET = "theme_preset"             // a preset id, or "custom"
    private const val KEY_ACCENT = "theme_accent"             // the Custom accent, 0xAARRGGBB
    private const val KEY_BANNER_START = "theme_banner_start" // Custom banner stops, 0 = from the accent
    private const val KEY_BANNER_END = "theme_banner_end"
    private const val KEY_DYNAMIC = "theme_dynamic_color"     // use wallpaper colours (Android 12+)

    fun load(context: Context): ThemeChoice {
        val p = prefs(context)
        val d = ThemeChoice()
        return ThemeChoice(
            mode = runCatching { ThemeMode.valueOf(p.getString(KEY_MODE, null) ?: d.mode.name) }.getOrDefault(d.mode),
            preset = p.getString(KEY_PRESET, null) ?: d.preset,
            accent = p.getInt(KEY_ACCENT, d.accent),
            bannerStart = p.getInt(KEY_BANNER_START, d.bannerStart),
            bannerEnd = p.getInt(KEY_BANNER_END, d.bannerEnd),
            dynamicColor = p.getBoolean(KEY_DYNAMIC, d.dynamicColor),
        )
    }

    fun save(context: Context, t: ThemeChoice) {
        prefs(context).edit()
            .putString(KEY_MODE, t.mode.name)
            .putString(KEY_PRESET, t.preset)
            .putInt(KEY_ACCENT, t.accent)
            .putInt(KEY_BANNER_START, t.bannerStart)
            .putInt(KEY_BANNER_END, t.bannerEnd)
            .putBoolean(KEY_DYNAMIC, t.dynamicColor)
            .apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
