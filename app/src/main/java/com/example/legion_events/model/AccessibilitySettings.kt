/*
 * AccessibilitySettings.kt
 *
 * Purpose: The WOW Accessibility Mode choices: color blind colors, text size, and control size.
 * Role: Model in MVC; ThemeController holds the saved choice and LegioneventsTheme applies it.
 * Outstanding issues: None.
 */
package com.example.legion_events.model

/**
 * A text size choice, applied on top of the device's own font size setting.
 * @property scale Multiplier for every text size in the app.
 * @property label Name shown on S11b.
 */
enum class TextSize(val scale: Float, val label: String) {
    NORMAL(1f, "Normal"),
    LARGE(1.25f, "Large"),
    EXTRA_LARGE(1.5f, "Extra large"),
}

/**
 * A button and control size choice, for people who find small targets hard to tap. It makes buttons,
 * switches, fields, icons, and spacing bigger and raises the minimum tap area, but keeps text the same
 * size, so it is clearly different from [TextSize]. Applied by `accessibleDensity` and LegioneventsTheme.
 * @property scale Multiplier for every dp size in the app.
 * @property minTouchTargetDp Smallest tap area of any control, in dp before [scale]; Material's default is 48.
 * @property label Name shown on S11b.
 */
enum class ControlSize(val scale: Float, val minTouchTargetDp: Int, val label: String) {
    NORMAL(1f, 48, "Normal"),
    LARGE(1.3f, 56, "Large"),
}

/**
 * The device's accessibility choices (WOW-01). The defaults are the normal app.
 * @property colorBlind Whether green actions become blue and red warnings become orange.
 * @property textSize Size of all text.
 * @property controlSize Size of buttons and other controls.
 */
data class AccessibilitySettings(
    val colorBlind: Boolean = false,
    val textSize: TextSize = TextSize.NORMAL,
    val controlSize: ControlSize = ControlSize.NORMAL,
)
