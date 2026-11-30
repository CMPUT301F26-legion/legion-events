/*
 * CampsiteDetailsScreen.kt
 *
 * Purpose: S04: shows a campsite, its photos, ratings, reviews, and its lottery section
 *   (US 01.01.05, 01.01.06, 01.13.01, 01.13.02).
 * Role: View in MVC; renders CampsiteDetailsState.
 * Outstanding issues: The location opens in the phone's maps app (S04b) rather than a map inside the page.
 */
package com.example.legion_events.view

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.legion_events.controller.CampsiteDetailsState
import com.example.legion_events.data.decodePhoto
import com.example.legion_events.model.Photo
import com.example.legion_events.model.Rating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Displays a campsite, its photos, and owner-listed nights without changing database records.
 * @param state Listing and photo loading results supplied by the controller.
 * @param onBack Returns to the existing search screen.
 * @param onRetry Reloads an unavailable or failed listing.
 * @param onRetryPhotos Reloads photos while keeping campsite information visible.
 * @param onRetryRatings Reloads ratings and reviews while keeping campsite information visible.
 * @param lotterySection Join controls for the campsite's open lotteries (US 01.01.06), shown below its name.
 * @param onMessageOwner Opens private chat when this is another user's campsite.
 * @param onOpenMap Opens the location on a map and returns false if nothing can; defaults to the phone's maps app.
 */
@Composable
fun CampsiteDetailsScreen(
    state: CampsiteDetailsState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRetryPhotos: () -> Unit,
    onRetryRatings: () -> Unit = {},
    onMessageOwner: (() -> Unit)? = null,
    onOpenMap: ((latitude: Double, longitude: Double, name: String) -> Boolean)? = null,
    lotterySection: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val openMap = onOpenMap ?: { latitude, longitude, name -> openCampsiteMap(context, latitude, longitude, name) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { TextButton(onClick = onBack) { Text("Back to search") } }
            val site = state.campsite
            when {
                state.loading -> item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text("Loading campsite…", Modifier.padding(top = 12.dp))
                    }
                }
                state.error != null || site == null -> item {
                    Text(state.error ?: "This campsite is no longer available.")
                    Button(onClick = onRetry) { Text("Retry") }
                }
                else -> {
                    item {
                        Text(site.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(site.locationName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item { lotterySection() }
                    item {
                        when {
                            state.photosLoading -> Text("Loading photos…")
                            state.photosError != null -> {
                                Text(state.photosError)
                                TextButton(onClick = onRetryPhotos) { Text("Retry photos") }
                            }
                            state.photos.isEmpty() -> Box(
                                Modifier.fillMaxWidth().height(160.dp).background(
                                    MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center,
                            ) { Text("No photos yet") }
                            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                itemsIndexed(state.photos, key = { _, photo -> photo.id }) { index, photo ->
                                    CampsitePhoto(photo, "${site.name} photo ${index + 1}")
                                }
                            }
                        }
                    }
                    item {
                        Text(campsitePrice(site.pricePerNight), style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary)
                        Text("Up to ${site.maxGuests} guests")
                        Text(campsiteRating(site.ratingAverage, site.ratingCount),
                            color = if (site.ratingCount > 0) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item { DetailSection("About this campsite", site.description.ifBlank { "No description provided." }) }
                    if (onMessageOwner != null) item {
                        OutlinedButton(onClick = onMessageOwner, modifier = Modifier.fillMaxWidth()) { Text("Message owner") }
                    }
                    item { DetailSection("Amenities", site.amenities.joinToString(" · ").ifBlank { "Not provided." }) }
                    if (site.tags.isNotEmpty()) item { DetailSection("Tags", site.tags.joinToString(" · ")) }
                    site.location?.let { point ->
                        item {
                            DetailSection("Coordinates", String.format(Locale.CANADA, "%.5f, %.5f", point.latitude, point.longitude))
                            var noMap by remember(site.id) { mutableStateOf(false) }
                            OutlinedButton(onClick = { noMap = !openMap(point.latitude, point.longitude, site.name) },
                                modifier = Modifier.padding(top = 8.dp)) { Text("Open in Maps") }
                            if (noMap) Text("No maps app or browser on this device can open the location.",
                                color = MaterialTheme.colorScheme.error)
                        }
                    }
                    item { DetailSection("Campsite rules", site.rules.joinToString("\n").ifBlank { "No rules provided." }) }
                    item { DetailSection("Cancellation policy", site.cancellationPolicy.ifBlank { "Not provided." }) }
                    item {
                        DetailSection("Owner-listed nights", site.availableNights.distinct().sorted().joinToString("\n")
                            .ifBlank { "No nights listed." })
                        Text("Listed nights may change.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Reviews", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            when {
                                state.ratingsError != null -> {
                                    Text(state.ratingsError)
                                    TextButton(onClick = onRetryRatings) { Text("Retry reviews") }
                                }
                                state.reviews.isEmpty() -> Text("No reviews yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> state.reviews.forEach { ReviewItem(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Displays a named section with the same typography and spacing across campsite details. */
@Composable
private fun DetailSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body)
    }
}

/** One written review with its score and date; authors stay anonymous because profiles are private. */
@Composable
private fun ReviewItem(review: Rating) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("★".repeat(review.score) + "☆".repeat(5 - review.score),
                Modifier.semantics { contentDescription = "${review.score} out of 5 stars" })
            review.createdAt?.let {
                Text(SimpleDateFormat("MMM d, yyyy", Locale.CANADA).format(it.toDate()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(review.review.orEmpty())
        }
    }
}

/** Decodes only composed gallery images off the main thread and shows a fallback for corrupt photos. */
@Composable
private fun CampsitePhoto(photo: Photo, description: String) {
    var bitmap by remember(photo) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(photo) { mutableStateOf(true) }
    LaunchedEffect(photo) {
        bitmap = withContext(Dispatchers.Default) { decodePhoto(photo) }
        loading = false
    }
    Box(
        Modifier.width(280.dp).height(200.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        when {
            loading -> CircularProgressIndicator()
            image != null -> Image(image.asImageBitmap(), description, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else -> Text("Photo unavailable")
        }
    }
}
