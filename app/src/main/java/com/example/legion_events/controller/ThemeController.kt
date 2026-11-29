/*
 * ThemeController.kt
 *
 * Purpose: Holds the app-wide light or dark appearance and accessibility settings, and saves changes.
 * Role: Controller in MVC; ThemeToggle and S11b change it, and ThemePreferences stores it.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import com.example.legion_events.model.AccessibilitySettings
import androidx.lifecycle.ViewModel
import com.example.legion_events.data.ThemePreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Supplies one appearance setting to the whole app and handles theme changes.
 * @property preferences Stores the selection across app restarts.
 */
class ThemeController(private val preferences: ThemePreferences) : ViewModel() {
    /** Current appearance, changed only by this controller. */
    private val mutableDarkTheme = MutableStateFlow(preferences.isDarkTheme())
    /** Read-only appearance state consumed by the app's root theme. */
    val darkTheme = mutableDarkTheme.asStateFlow()

    /** Updates every themed component and remembers the selection for the next launch. */
    fun setDarkTheme(enabled: Boolean) {
        if (enabled == darkTheme.value) return
        preferences.setDarkTheme(enabled)
        mutableDarkTheme.value = enabled
    }

    /** Saved accessibility choices, changed only by this controller. */
    private val mutableAccessibility = MutableStateFlow(preferences.accessibility())
    /** Read-only accessibility choices consumed by the app's root theme. */
    val accessibility = mutableAccessibility.asStateFlow()

    /** Applies accessibility choices across the app and remembers them for the next launch. */
    fun setAccessibility(settings: AccessibilitySettings) {
        if (settings == accessibility.value) return
        preferences.setAccessibility(settings)
        mutableAccessibility.value = settings
    }
}
