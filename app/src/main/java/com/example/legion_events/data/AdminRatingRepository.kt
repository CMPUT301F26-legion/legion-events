/*
 * AdminRatingRepository.kt
 *
 * Purpose: Contract for the S19 Ratings tab: list every campsite rating and remove one that
 *   violates app policy (US 03.09.01).
 * Role: Data layer in MVC; AdminRatingsController reads and removes ratings through it.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.Rating

/** Reads every rating and deletes ratings. Admins only. */
interface AdminRatingRepository {
    /**
     * Lists every rating, newest first.
     * @return All ratings that can be read.
     */
    suspend fun getRatings(): List<Rating>

    /**
     * Deletes one rating (US 03.09.01).
     * @param campsiteId The rated campsite.
     * @param userId The entrant who rated it.
     */
    suspend fun removeRating(campsiteId: String, userId: String)
}
