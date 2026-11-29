/*
 * FakeAdminRatingRepository.kt
 *
 * Purpose: In-memory AdminRatingRepository for the S19 Ratings tab tests.
 * Role: Test double; keeps ratings in a list and applies removals to it.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import com.example.legion_events.data.AdminRatingRepository
import com.example.legion_events.model.Rating
import com.google.firebase.Timestamp

/**
 * Stores ratings in memory and records removals.
 * @property ratings Every rating, newest first, changed by removals.
 */
class FakeAdminRatingRepository(
    var ratings: List<Rating> = listOf(
        Rating("lake", "john", 1, Timestamp(1_795_521_600, 0), Timestamp(1_795_523_400, 0), review = "Rude owner, avoid"),
        Rating("pine", "jane", 5, Timestamp(1_795_520_000, 0)),
        Rating("gone", "ghost", 3),
    ),
) : AdminRatingRepository {
    /** When set, every call throws it. */
    var failure: Exception? = null
    /** `campsiteId_userId` keys passed to [removeRating], in order. */
    val removed = mutableListOf<String>()

    override suspend fun getRatings() = run { failure?.let { throw it }; ratings }

    /** `campsiteId_userId` keys passed to [removeReview], in order. */
    val reviewsRemoved = mutableListOf<String>()

    override suspend fun removeReview(campsiteId: String, userId: String) {
        failure?.let { throw it }
        reviewsRemoved += "${campsiteId}_$userId"
        ratings = ratings.map { if (it.campsiteId == campsiteId && it.userId == userId) it.copy(review = null) else it }
    }

    override suspend fun removeRating(campsiteId: String, userId: String) {
        failure?.let { throw it }
        removed += "${campsiteId}_$userId"
        ratings = ratings.filterNot { it.campsiteId == campsiteId && it.userId == userId }
    }
}
