/*
 * AccessibilityScreen.kt
 *
 * Purpose: S11b Accessibility settings (WOW-01): color blind mode, text size, button and control size,
 *   a live preview, Reset to default, and Save.
 * Role: View in MVC. Renders AccessibilityState and forwards choices to AccessibilityController.
 * Outstanding issues: None.
 */
package com.example.legion_events.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.legion_events.controller.AccessibilityState
import com.example.legion_events.model.ControlSize
import com.example.legion_events.model.TextSize
import com.example.legion_events.ui.theme.LegioneventsTheme

/**
 * Shows the accessibility choices with a preview drawn in the draft settings.
 * @param state Saved and draft choices from the controller.
 * @param darkTheme Whether dark mode is on, so the preview matches the app.
 * @param onBack Returns to Profile.
 * @param onColorBlind Turns color blind mode on or off in the draft.
 * @param onTextSize Picks the draft text size.
 * @param onControlSize Picks the draft button and control size.
 * @param onReset Restores the defaults in the draft.
 * @param onSave Applies the draft across the app.
 */
@Composable
fun AccessibilityScreen(
    state: AccessibilityState,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onColorBlind: (Boolean) -> Unit,
    onTextSize: (TextSize) -> Unit,
    onControlSize: (ControlSize) -> Unit,
    onReset: () -> Unit,
    onSave: () -> Unit,
) {
    val draft = state.draft
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackArrow(onBack)
                Text("Accessibility", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(value = draft.colorBlind, role = Role.Switch, onValueChange = onColorBlind)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Color blind mode", style = MaterialTheme.typography.titleMedium)
                        Text("Uses blue and orange instead of green and red", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = draft.colorBlind, onCheckedChange = null)
                }
            }
            Choices("Text size", "Makes all text bigger. Buttons grow only to fit it.",
                TextSize.entries, draft.textSize, TextSize::label, onTextSize)
            Choices("Button and control size", "Makes buttons, switches, and tap areas bigger. Text stays the same.",
                ControlSize.entries, draft.controlSize, ControlSize::label, onControlSize)
            Text("Preview", style = MaterialTheme.typography.titleSmall)
            LegioneventsTheme(darkTheme = darkTheme, accessibility = draft) { Preview() }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onReset, enabled = !state.isDefault, modifier = Modifier.weight(1f)) {
                    Text("Reset to default")
                }
                Button(onClick = onSave, enabled = state.changed, modifier = Modifier.weight(1f)) { Text("Save") }
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** One labelled radio group with a one-line explanation; each row is fully tappable. */
@Composable
private fun <T> Choices(title: String, hint: String, options: List<T>, selected: T, label: (T) -> String,
    onSelect: (T) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        options.forEach { option ->
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = option == selected, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(label(option))
            }
        }
    }
}

/** A sample listing drawn with the draft settings, like the S11b mockup. Its switch and button do nothing. */
@Composable
private fun Preview() {
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pine Ridge Campsite", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Lottery open · Entries close May 4", color = colors.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Selected", colors.primary, colors.onPrimary)
                Pill("Not selected", colors.errorContainer, colors.onErrorContainer)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notify me", Modifier.weight(1f))
                Switch(checked = true, onCheckedChange = null)
            }
            Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("Join waiting list") }
        }
    }
}

/** A small status label in the preview. */
@Composable
private fun Pill(text: String, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color) {
    Text(text, color = content, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.background(container, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
}
