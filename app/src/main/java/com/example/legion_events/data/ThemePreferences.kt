/*
 * ThemePreferences.kt
 *
 * Purpose: Stores the device's chosen light or dark appearance and accessibility settings.
 * Role: Data layer in MVC; used by ThemeController.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.AccessibilitySettings
import com.example.legion_events.model.ControlSize
import com.example.legion_events.model.TextSize
import android.content.SharedPreferences

/** Preference key for the device's selected appearance. */
private const val DARK_THEME = "dark_theme"
/** Preference keys for the device's [AccessibilitySettings]; sizes are stored by enum name. */
private const val COLOR_BLIND = "color_blind"
private const val TEXT_SIZE = "text_size"
private const val CONTROL_SIZE = "control_size"

/**
 * Stores the appearance choice locally on this device.
 * @property preferences Private app preferences supplied by the activity.
 */
class ThemePreferences(private val preferences: SharedPreferences) {
    /** Returns the saved choice, using light mode before the user makes a selection. */
    fun isDarkTheme(): Boolean = preferences.getBoolean(DARK_THEME, false)

    /** Saves the user's choice without blocking the UI on a disk write. */
    fun setDarkTheme(enabled: Boolean) {
        preferences.edit().putBoolean(DARK_THEME, enabled).apply()
    }

    /** Returns the saved accessibility choices; a missing or unknown value uses its default. */
    fun accessibility(): AccessibilitySettings = AccessibilitySettings(
        colorBlind = preferences.getBoolean(COLOR_BLIND, false),
        textSize = TextSize.entries.find { it.name == preferences.getString(TEXT_SIZE, null) } ?: TextSize.NORMAL,
        controlSize = ControlSize.entries.find { it.name == preferences.getString(CONTROL_SIZE, null) } ?: ControlSize.NORMAL,
    )

    /** Saves all accessibility choices together without blocking the UI on a disk write. */
    fun setAccessibility(settings: AccessibilitySettings) {
        preferences.edit()
            .putBoolean(COLOR_BLIND, settings.colorBlind)
            .putString(TEXT_SIZE, settings.textSize.name)
            .putString(CONTROL_SIZE, settings.controlSize.name)
            .apply()
    }
}
