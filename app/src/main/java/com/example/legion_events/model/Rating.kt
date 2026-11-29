/*
 * Rating.kt
 *
 * Purpose: Keep one score and optional one-time review per entrant and campsite (US 01.13.01/02).
 * Role: Model in MVC; represents the ratings database contract without Firebase operations.
 * Outstanding issues: None.
 */
package com.example.legion_events.model

import com.google.firebase.Timestamp

/** Maximum length of a written campsite review, matching the Firestore rules. */
const val MAX_REVIEW_LENGTH = 2000

/**
 * A saved rating at ratings/{campsiteId}_{userId}; repeat stays share the same rating.
 * @property campsiteId Rated campsite document ID.
 * @property userId Firebase UID of the entrant who submitted it.
 * @property score Whole-number score from one to five.
 * @property createdAt Original server creation time, or null while pending.
 * @property updatedAt Server time of the last score change, or null while pending.
 * @property review Optional written review; once posted, it cannot be changed or removed by its author.
 */
data class Rating(
    val campsiteId: String,
    val userId: String,
    val score: Int,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
    val review: String? = null,
) {
    init {
        require(score in 1..5) { "A rating must be between 1 and 5." }
        require(review == null || (review.isNotBlank() && review.length <= MAX_REVIEW_LENGTH)) { "Invalid review text." }
    }
}

/**
 * Average score and number of ratings for one campsite.
 * @property average Mean score from 1 to 5.
 * @property count Number of saved ratings behind the average.
 */
data class RatingSummary(val average: Double, val count: Long)

/** Groups saved ratings by campsite, so listings show averages without a trusted backend updater. */
fun summarizeRatings(ratings: List<Rating>): Map<String, RatingSummary> =
    ratings.groupBy { it.campsiteId }.mapValues { (_, saved) -> RatingSummary(saved.map { it.score }.average(), saved.size.toLong()) }

/** Returns this listing with averages from its saved ratings; a null summary means it has none. */
fun Campsite.withRatings(summary: RatingSummary?): Campsite =
    copy(ratingAverage = summary?.average ?: 0.0, ratingCount = summary?.count ?: 0)
