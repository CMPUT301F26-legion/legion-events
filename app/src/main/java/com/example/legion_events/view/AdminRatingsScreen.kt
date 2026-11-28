/*
 * AdminRatingsScreen.kt
 *
 * Purpose: S19 Ratings tab: every campsite rating with its score, campsite, rater and time, and a
 *   confirmed removal for each (US 03.09.01).
 * Role: View in MVC; renders AdminRatingsState and forwards input to AdminRatingsController.
 * Outstanding issues: None.
 */
package com.example.legion_events.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.legion_events.controller.AdminRatingRow
import com.example.legion_events.controller.AdminRatingsState

/**
 * Shows every rating to an admin.
 * @param state The ratings and any pending removal.
 * @param onBack Returns to the profile screen.
 * @param onRetry Reloads after a failure.
 * @param onRemove Asks to remove the rating with this `campsiteId_userId` key.
 * @param onConfirmRemove Deletes the rating being confirmed.
 * @param onCancelRemove Closes the confirmation.
 */
@Composable
fun AdminRatingsScreen(
    state: AdminRatingsState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRemove: (String) -> Unit,
    onConfirmRemove: () -> Unit,
    onCancelRemove: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AdminHeader("Campsite ratings", onBack)
                state.result?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                state.actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            when {
                state.loading && state.rows.isEmpty() -> item { AdminLoading("Loading ratings…") }
                state.error != null -> item {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    Button(onClick = onRetry) { Text("Retry") }
                }
                state.rows.isEmpty() -> item {
                    Text("No campsite has been rated yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> items(state.rows, key = { it.key }) { RatingRow(it, enabled = !state.removing, onRemove) }
            }
        }
    }
    state.confirming?.let { pending ->
        AlertDialog(
            onDismissRequest = onCancelRemove,
            title = { Text("Remove this rating?") },
            text = { Text("${pending.raterName}'s ${pending.rating.score}-star rating of ${pending.campsiteName} is deleted and cannot be restored.") },
            confirmButton = {
                TextButton(onClick = onConfirmRemove, enabled = !state.removing) {
                    Text(if (state.removing) "Removing…" else "Remove")
                }
            },
            dismissButton = { TextButton(onClick = onCancelRemove, enabled = !state.removing) { Text("Cancel") } },
        )
    }
}

/**
 * One rating: its stars, campsite, rater and time.
 * @param row The labelled rating.
 * @param enabled Whether Remove can be tapped.
 * @param onRemove Asks to remove this rating.
 */
@Composable
private fun RatingRow(row: AdminRatingRow, enabled: Boolean, onRemove: (String) -> Unit) {
    AdminCard {
        val score = row.rating.score
        Text("★".repeat(score) + "☆".repeat(5 - score), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { contentDescription = "$score out of 5 stars" })
        Text(row.campsiteName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("By ${row.raterName} · ${row.time}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { onRemove(row.key) }, enabled = enabled) {
            Text("Remove rating", color = MaterialTheme.colorScheme.error)
        }
    }
}
