/*
 * FirebaseAdminRatingRepository.kt
 *
 * Purpose: Firestore implementation of the S19 Ratings tab (US 03.09.01, 03.10.01).
 * Role: Data layer in MVC; reads every `ratings/{campsiteId}_{userId}` document and deletes one,
 *   which the security rules allow for an admin, or only the review field.
 * Outstanding issues: Campsite `ratingAverage` and `ratingCount` are not recalculated after a
 *   removal, because only trusted backend aggregation may change them (see SCHEMA.md).
 */
package com.example.legion_events.data

import com.example.legion_events.model.MAX_REVIEW_LENGTH
import com.example.legion_events.model.Rating
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Reads and deletes ratings. Firestore rejects deletes from anyone but the rater or an admin.
 * @property firestore The app's Firestore database.
 */
class FirebaseAdminRatingRepository(private val firestore: FirebaseFirestore) : AdminRatingRepository {
    override suspend fun getRatings(): List<Rating> =
        firestore.collection(RATINGS).get().await().documents
            .mapNotNull { it.toRatingOrNull() }
            .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }

    override suspend fun removeRating(campsiteId: String, userId: String) {
        firestore.collection(RATINGS).document("${campsiteId}_$userId").delete().await()
    }

    override suspend fun removeReview(campsiteId: String, userId: String) {
        firestore.collection(RATINGS).document("${campsiteId}_$userId")
            .update(mapOf("review" to FieldValue.delete(), "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    companion object {
        private const val RATINGS = "ratings"

        /** Repository for the app's default Firebase project. */
        val instance: FirebaseAdminRatingRepository by lazy { FirebaseAdminRatingRepository(FirebaseFirestore.getInstance()) }
    }
}

/** Maps a rating document, or returns null for one the app could not have written. */
internal fun DocumentSnapshot.toRatingOrNull(): Rating? {
    val campsiteId = getString("campsiteId") ?: return null
    val userId = getString("userId") ?: return null
    val score = getLong("score")?.toInt()?.takeIf { it in 1..5 } ?: return null
    val review = getString("review")?.takeIf { it.isNotBlank() && it.length <= MAX_REVIEW_LENGTH }
    return Rating(campsiteId, userId, score, getTimestamp("createdAt"), getTimestamp("updatedAt"), review)
}
