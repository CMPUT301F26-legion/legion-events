/*
 * AccessibilityTest.kt
 *
 * Purpose: Intent test for S11b Accessibility settings (WOW-01): choices preview first, then Save applies
 *   color blind colors, text size, and control size across the app and keeps them after a restart.
 * Role: Instrumented Compose UI test with fake repositories.
 * Outstanding issues: None.
 */
package com.example.legion_events

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.example.legion_events.controller.ACCESSIBILITY_ROUTE
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.controller.ThemeController
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.data.ThemePreferences
import com.example.legion_events.data.UserRepository
import com.example.legion_events.model.AccessibilitySettings
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.ControlSize
import com.example.legion_events.model.TextSize
import com.example.legion_events.model.UserProfile
import com.example.legion_events.ui.theme.ForestGreen
import com.example.legion_events.ui.theme.LegioneventsTheme
import com.example.legion_events.ui.theme.appColorScheme
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class AccessibilityTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var preferences: SharedPreferences

    @Before fun setUp() {
        preferences = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("accessibility-test", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    @After fun tearDown() { preferences.edit().clear().commit() }

    @Test fun savedChoicesApplyAcrossTheAppAndPersist() {
        val theme = ThemeController(ThemePreferences(preferences))
        lateinit var onboarding: OnboardingController
        lateinit var navigation: NavHostController
        lateinit var palette: ColorScheme
        var baseDensity = 0f
        var baseText = 0f
        var density = 0f
        var text = 0f
        compose.runOnUiThread {
            onboarding = OnboardingController(object : UserRepository {
                override suspend fun initializeUser() = UserProfile("alice")
            })
        }
        val campsites = object : CampsiteRepository {
            override fun observeCampsites() = flowOf(listOf(Campsite("pine", "alice", "Pine Ridge", "Banff", 6, 6500)))
        }
        compose.setContent {
            val device = LocalDensity.current
            SideEffect { baseDensity = device.density; baseText = device.density * device.fontScale }
            navigation = rememberNavController()
            val accessibility by theme.accessibility.collectAsStateWithLifecycle()
            LegioneventsTheme(darkTheme = false, accessibility = accessibility) {
                val colors = MaterialTheme.colorScheme
                val app = LocalDensity.current
                SideEffect { palette = colors; density = app.density; text = app.density * app.fontScale }
                AppNavigation(onboarding, navigation, campsites = campsites,
                    accessibility = accessibility, onSaveAccessibility = theme::setAccessibility)
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Pine Ridge").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { navigation.navigate(ACCESSIBILITY_ROUTE) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Color blind mode").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Reset to default").assertIsNotEnabled()

        // Choices change only the preview until Save.
        compose.onNodeWithText("Color blind mode").performScrollTo().performClick()
        compose.onNodeWithText("Extra large").performScrollTo().performClick().assertIsSelected()
        compose.onAllNodesWithText("Large")[1].performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Join waiting list").assertExists()
        compose.runOnIdle {
            assertEquals(ForestGreen, palette.primary)
            assertEquals(baseDensity, density, 0.001f)
        }

        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Saved. Applied across the app.").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle {
            assertNotEquals(ForestGreen, palette.primary)
            assertEquals(baseDensity * 1.3f, density, 0.001f)
            assertEquals(baseText * 1.5f, text, 0.01f)
            assertEquals(AccessibilitySettings(true, TextSize.EXTRA_LARGE, ControlSize.LARGE),
                ThemeController(ThemePreferences(preferences)).accessibility.value)
        }

        compose.onNodeWithText("Reset to default").performScrollTo().performClick()
        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(ForestGreen, palette.primary)
            assertEquals(baseDensity, density, 0.001f)
            assertEquals(AccessibilitySettings(), ThemePreferences(preferences).accessibility())
        }
    }

    /** Large controls makes buttons visibly bigger and leaves text alone; Large text does the opposite. */
    @Test fun largeControlsGrowButtonsButNotText() {
        val theme = ThemeController(ThemePreferences(preferences))
        compose.setContent {
            val accessibility by theme.accessibility.collectAsStateWithLifecycle()
            LegioneventsTheme(darkTheme = false, accessibility = accessibility) {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.material3.Text("Sample text")
                    androidx.compose.material3.Button(onClick = {}) { androidx.compose.material3.Text("Sample button") }
                }
            }
        }
        fun height(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.height
        fun buttonHeight() = compose.onNode(hasClickAction() and hasText("Sample button")).fetchSemanticsNode().boundsInRoot.height
        compose.waitForIdle()
        val text = height("Sample text")
        val button = buttonHeight()

        compose.runOnUiThread { theme.setAccessibility(AccessibilitySettings(controlSize = ControlSize.LARGE)) }
        compose.waitForIdle()
        assertEquals("Large controls must not change text", text, height("Sample text"), 1f)
        assertTrue("Large controls must make buttons at least 25% taller", buttonHeight() >= button * 1.25f)

        compose.runOnUiThread { theme.setAccessibility(AccessibilitySettings(textSize = TextSize.EXTRA_LARGE)) }
        compose.waitForIdle()
        assertTrue("Extra large text must grow text", height("Sample text") >= text * 1.4f)
    }

    @Test fun colorBlindPalettesAvoidGreenAndRedAndStayReadable() {
        for (dark in listOf(false, true)) {
            val normal = appColorScheme(dark, colorBlind = false)
            val colors = appColorScheme(dark, colorBlind = true)
            assertNotEquals(normal.primary, colors.primary)
            assertNotEquals(normal.error, colors.error)
            assertTrue("Actions should be blue", colors.primary.blue > colors.primary.green)
            assertTrue("Warnings should be orange", colors.error.red > colors.error.green && colors.error.green > colors.error.blue)
            for ((foreground, background) in listOf(colors.onPrimary to colors.primary, colors.onError to colors.error,
                colors.onPrimaryContainer to colors.primaryContainer, colors.onErrorContainer to colors.errorContainer)) {
                assertTrue("Text contrast must be at least 4.5:1", contrast(foreground, background) >= 4.5)
            }
        }
    }

    private fun contrast(first: Color, second: Color): Float {
        val (a, b) = first.luminance() to second.luminance()
        return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
    }
}
