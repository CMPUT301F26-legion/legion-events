/*
 * ThemeControllerTest.kt
 *
 * Purpose: Verify accessibility choices are restored, saved once per change, and default safely (WOW-01).
 * Role: Local JVM tests for ThemeController and ThemePreferences with mocked SharedPreferences.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import android.content.SharedPreferences
import com.example.legion_events.data.ThemePreferences
import com.example.legion_events.model.AccessibilitySettings
import com.example.legion_events.model.ControlSize
import com.example.legion_events.model.TextSize
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*

/** Uses an in-memory store behind a mocked SharedPreferences. */
class ThemeControllerTest {
    private val stored = mutableMapOf<String, Any?>()
    private val editor = mock(SharedPreferences.Editor::class.java).also { editor ->
        `when`(editor.putString(anyString(), any())).thenAnswer { stored[it.getArgument(0)] = it.getArgument(1); editor }
        `when`(editor.putBoolean(anyString(), anyBoolean())).thenAnswer { stored[it.getArgument(0)] = it.getArgument(1); editor }
    }
    private val preferences = mock(SharedPreferences::class.java).also { prefs ->
        `when`(prefs.getString(anyString(), any())).thenAnswer { stored[it.getArgument(0)] as String? ?: it.getArgument(1) }
        `when`(prefs.getBoolean(anyString(), anyBoolean())).thenAnswer { stored[it.getArgument(0)] as Boolean? ?: it.getArgument(1) }
        `when`(prefs.edit()).thenReturn(editor)
    }

    @Test fun accessibilityDefaultsThenSavesAndRestoresTheChoice() {
        val controller = ThemeController(ThemePreferences(preferences))
        assertEquals(AccessibilitySettings(), controller.accessibility.value)
        val large = AccessibilitySettings(colorBlind = true, textSize = TextSize.EXTRA_LARGE, controlSize = ControlSize.LARGE)
        controller.setAccessibility(large)
        assertEquals(large, controller.accessibility.value)
        assertEquals(large, ThemeController(ThemePreferences(preferences)).accessibility.value)
        controller.setAccessibility(large)
        verify(editor, times(1)).putString("text_size", "EXTRA_LARGE")
        verify(editor, times(1)).apply()
    }

    @Test fun unknownSavedSizesFallBackToNormal() {
        stored["text_size"] = "HUGE"
        stored["control_size"] = "DEFAULT"
        assertEquals(AccessibilitySettings(), ThemePreferences(preferences).accessibility())
    }

    @Test fun darkModeAndAccessibilityAreSavedSeparately() {
        val controller = ThemeController(ThemePreferences(preferences))
        controller.setAccessibility(AccessibilitySettings(colorBlind = true))
        controller.setDarkTheme(true)
        assertTrue(ThemePreferences(preferences).isDarkTheme())
        assertTrue(ThemePreferences(preferences).accessibility().colorBlind)
    }

    /** Control size scales dp but not sp; text size scales only sp (WOW-01). */
    @Test fun accessibleDensitySeparatesTextFromControls() {
        val device = androidx.compose.ui.unit.Density(2f, 1.1f)
        fun pxPerSp(d: androidx.compose.ui.unit.Density) = d.density * d.fontScale
        val controls = com.example.legion_events.ui.theme.accessibleDensity(device, AccessibilitySettings(controlSize = ControlSize.LARGE))
        assertEquals(2.6f, controls.density, 0.0001f)
        assertEquals(pxPerSp(device), pxPerSp(controls), 0.0001f)
        val text = com.example.legion_events.ui.theme.accessibleDensity(device, AccessibilitySettings(textSize = TextSize.EXTRA_LARGE))
        assertEquals(2f, text.density, 0.0001f)
        assertEquals(pxPerSp(device) * 1.5f, pxPerSp(text), 0.0001f)
        val both = com.example.legion_events.ui.theme.accessibleDensity(device, AccessibilitySettings(true, TextSize.LARGE, ControlSize.LARGE))
        assertEquals(pxPerSp(device) * 1.25f, pxPerSp(both), 0.0001f)
        assertEquals(listOf(48, 56), ControlSize.entries.map { it.minTouchTargetDp })
    }

    @Test fun sizesGrowInOrder() {
        assertEquals(listOf(1f, 1.25f, 1.5f), TextSize.entries.map { it.scale })
        assertEquals(listOf(1f, 1.3f), ControlSize.entries.map { it.scale })
    }
}
