/*
 * Theme.kt
 *
 * Purpose: The app's Material theme: light, dark, and color blind color schemes, text size, and control size.
 * Role: Shared theme used by every view.
 * Outstanding issues: None.
 */
package com.example.legion_events.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.example.legion_events.model.AccessibilitySettings

/** Shared dark palette; components use the same color roles as light mode. */
private val DarkColorScheme = darkColorScheme(
    primary = BrightGreen,
    onPrimary = DarkForest,
    primaryContainer = ForestGreen,
    onPrimaryContainer = Color.White,
    secondary = BrightGreen,
    onSecondary = DarkForest,
    secondaryContainer = ForestGreen,
    onSecondaryContainer = Color.White,
    background = DarkForest,
    onBackground = WarmCream,
    surface = Color(0xFF202523),
    onSurface = WarmCream,
    surfaceVariant = Color(0xFF303632),
    onSurfaceVariant = Color(0xFFC2C5BE),
    surfaceTint = BrightGreen,
    surfaceDim = DarkForest,
    surfaceBright = Color(0xFF414843),
    surfaceContainerLowest = DarkForest,
    surfaceContainerLow = Color(0xFF202523),
    surfaceContainer = Color(0xFF272D29),
    surfaceContainerHigh = Color(0xFF303632),
    surfaceContainerHighest = Color(0xFF414843),
    outline = Color(0xFF949C93),
    outlineVariant = Color(0xFF414843),
)

/** Moderately saturated green accents with pure white backgrounds and neutral gray controls. */
private val LightColorScheme = lightColorScheme(
    primary = ForestGreen,
    onPrimary = Color.White,
    primaryContainer = ForestGreen,
    onPrimaryContainer = Color.White,
    secondary = ForestGreen,
    onSecondary = Color.White,
    secondaryContainer = ForestGreen,
    onSecondaryContainer = Color.White,
    background = LightBackground,
    onBackground = DeepInk,
    surface = Color.White,
    onSurface = DeepInk,
    surfaceVariant = SurfaceGray,
    onSurfaceVariant = Color(0xFF484848),
    surfaceTint = Color.Black,
    surfaceDim = Color(0xFFD0D0D0),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightBackground,
    surfaceContainer = Color(0xFFECECEC),
    surfaceContainerHigh = Color(0xFFE6E6E6),
    surfaceContainerHighest = SurfaceGray,
    outline = Color(0xFF686868),
    outlineVariant = Color(0xFFB8B8B8),
)

/** Blue in place of green actions, readable with white text (WOW color blind mode). */
private val AccessibleBlue = Color(0xFF1F5FA8)
/** Orange in place of red warnings, readable with white text. */
private val AccessibleOrange = Color(0xFFB45309)

/** Light palette for red-green color blindness: blue actions, orange warnings. */
private val ColorBlindLightScheme = LightColorScheme.copy(
    primary = AccessibleBlue, primaryContainer = AccessibleBlue,
    secondary = AccessibleBlue, secondaryContainer = AccessibleBlue,
    error = AccessibleOrange, onError = Color.White,
    errorContainer = Color(0xFFFFDDB8), onErrorContainer = Color(0xFF4A2800),
)

/** Dark palette for red-green color blindness: blue actions, orange warnings. */
private val ColorBlindDarkScheme = DarkColorScheme.copy(
    primary = Color(0xFF8AB8F0), primaryContainer = AccessibleBlue,
    secondary = Color(0xFF8AB8F0), secondaryContainer = AccessibleBlue, surfaceTint = Color(0xFF8AB8F0),
    error = Color(0xFFFFB46B), onError = Color(0xFF4A2800),
    errorContainer = Color(0xFF8A4A00), onErrorContainer = Color(0xFFFFDDB8),
)

/**
 * Returns the palette for one appearance.
 * @param darkTheme Whether dark mode is selected.
 * @param colorBlind Whether color blind mode is on.
 * @return The matching color scheme.
 */
fun appColorScheme(darkTheme: Boolean, colorBlind: Boolean): ColorScheme = when {
    darkTheme && colorBlind -> ColorBlindDarkScheme
    darkTheme -> DarkColorScheme
    colorBlind -> ColorBlindLightScheme
    else -> LightColorScheme
}

/** The device's own density, kept so nested themes (the S11b preview) scale from it and not from the app's. */
private val LocalBaseDensity = staticCompositionLocalOf<Density?> { null }

/**
 * Returns the density that applies text size and control size (WOW-01).
 *
 * Text size multiplies the device's font scale, so only text grows. Control size multiplies density,
 * which enlarges every dp size (buttons, switches, fields, icons, spacing); the font scale is divided by
 * the same amount, so text stays the size Text size chose.
 *
 * @param base The device's own density and font scale.
 * @param settings The accessibility choices.
 * @return A density where 1 sp is `textSize.scale` times the device's, and 1 dp is `controlSize.scale` times.
 */
fun accessibleDensity(base: Density, settings: AccessibilitySettings): Density {
    val control = settings.controlSize.scale
    return Density(base.density * control, base.fontScale * settings.textSize.scale / control)
}

/**
 * Applies one palette, text size, and control size to every screen below it.
 * Components read MaterialTheme.colorScheme so they adapt without their own mode checks.
 * Control size also raises Material's minimum tap area for every button, switch, checkbox, and radio button.
 *
 * @param darkTheme Selected appearance; defaults to the device mode for previews and standalone use.
 * @param accessibility Color blind, text size, and control size choices (WOW-01).
 * @param content App screens and controls that should inherit the theme.
 */
@Composable
fun LegioneventsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accessibility: AccessibilitySettings = AccessibilitySettings(),
    content: @Composable () -> Unit,
) {
    val base = LocalBaseDensity.current ?: LocalDensity.current
    CompositionLocalProvider(
        LocalBaseDensity provides base,
        LocalDensity provides accessibleDensity(base, accessibility),
        LocalMinimumInteractiveComponentSize provides accessibility.controlSize.minTouchTargetDp.dp,
    ) {
        MaterialTheme(
            colorScheme = appColorScheme(darkTheme, accessibility.colorBlind),
            typography = Typography,
            content = content,
        )
    }
}
