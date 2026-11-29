/*
 * AccessibilityControllerTest.kt
 *
 * Purpose: Verify S11b edits a draft, saves only on Save, and resets to defaults (WOW-01).
 * Role: Local JVM tests for AccessibilityController.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import com.example.legion_events.model.AccessibilitySettings
import com.example.legion_events.model.ControlSize
import com.example.legion_events.model.TextSize
import org.junit.Assert.*
import org.junit.Test

class AccessibilityControllerTest {
    private val saves = mutableListOf<AccessibilitySettings>()

    @Test fun choicesChangeOnlyThePreviewUntilSave() {
        val controller = AccessibilityController(AccessibilitySettings()) { saves += it }
        assertFalse(controller.state.value.changed)
        controller.setColorBlind(true)
        controller.setTextSize(TextSize.LARGE)
        controller.setControlSize(ControlSize.LARGE)
        val draft = AccessibilitySettings(true, TextSize.LARGE, ControlSize.LARGE)
        assertEquals(draft, controller.state.value.draft)
        assertEquals(AccessibilitySettings(), controller.state.value.saved)
        assertTrue(saves.isEmpty())
        controller.save()
        assertEquals(listOf(draft), saves)
        assertEquals(draft, controller.state.value.saved)
        assertFalse(controller.state.value.changed)
        assertEquals("Saved. Applied across the app.", controller.state.value.message)
    }

    @Test fun saveDoesNothingWithoutChanges() {
        val controller = AccessibilityController(AccessibilitySettings(colorBlind = true)) { saves += it }
        controller.save()
        controller.setTextSize(TextSize.LARGE)
        controller.setTextSize(TextSize.NORMAL)
        controller.save()
        assertTrue(saves.isEmpty())
        assertNull(controller.state.value.message)
    }

    @Test fun resetRestoresDefaultsInTheDraftThenSaveAppliesThem() {
        val saved = AccessibilitySettings(true, TextSize.EXTRA_LARGE, ControlSize.LARGE)
        val controller = AccessibilityController(saved) { saves += it }
        assertFalse(controller.state.value.isDefault)
        controller.reset()
        assertTrue(controller.state.value.isDefault)
        assertEquals(saved, controller.state.value.saved)
        controller.save()
        assertEquals(listOf(AccessibilitySettings()), saves)
    }

    @Test fun anEditClearsTheSavedMessage() {
        val controller = AccessibilityController(AccessibilitySettings()) { saves += it }
        controller.setColorBlind(true)
        controller.save()
        controller.setColorBlind(false)
        assertNull(controller.state.value.message)
    }
}
