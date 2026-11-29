/*
 * AccessibilityController.kt
 *
 * Purpose: S11b Accessibility settings: edits a draft with a live preview, then saves it app-wide (WOW-01).
 * Role: Controller in MVC; AccessibilityScreen shows its state and ThemeController applies saved choices.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import androidx.lifecycle.ViewModel
import com.example.legion_events.model.AccessibilitySettings
import com.example.legion_events.model.ControlSize
import com.example.legion_events.model.TextSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What S11b shows.
 * @property saved The choices the app currently uses.
 * @property draft The choices shown in the preview; applied only on Save.
 * @property message Result of the last save, or null.
 */
data class AccessibilityState(
    val saved: AccessibilitySettings,
    val draft: AccessibilitySettings = saved,
    val message: String? = null,
) {
    /** Whether Save would change anything. */
    val changed: Boolean get() = draft != saved
    /** Whether the draft is already the normal app, so Reset has nothing to do. */
    val isDefault: Boolean get() = draft == AccessibilitySettings()
}

/**
 * Edits accessibility choices before applying them.
 * @param saved The choices the app currently uses.
 * @property save Applies and stores the choices app-wide, e.g. ThemeController.setAccessibility.
 */
class AccessibilityController(
    saved: AccessibilitySettings,
    private val save: (AccessibilitySettings) -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AccessibilityState(saved))
    /** Read-only state for S11b. */
    val state = mutableState.asStateFlow()

    /** Turns color blind colors on or off in the preview. */
    fun setColorBlind(enabled: Boolean) = edit { it.copy(colorBlind = enabled) }

    /** Changes the preview's text size. */
    fun setTextSize(size: TextSize) = edit { it.copy(textSize = size) }

    /** Changes the preview's button and control size. */
    fun setControlSize(size: ControlSize) = edit { it.copy(controlSize = size) }

    /** Restores the normal app in the preview; Save applies it. */
    fun reset() = edit { AccessibilitySettings() }

    /** Applies the draft across the app and stores it on this device. Does nothing if unchanged. */
    fun save() {
        val current = state.value
        if (!current.changed) return
        save(current.draft)
        mutableState.value = current.copy(saved = current.draft, message = "Saved. Applied across the app.")
    }

    private fun edit(change: (AccessibilitySettings) -> AccessibilitySettings) {
        mutableState.value = state.value.let { it.copy(draft = change(it.draft), message = null) }
    }
}
