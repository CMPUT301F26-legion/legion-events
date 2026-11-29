/*
 * CampsiteDetailsRepository.kt
 *
 * Purpose: Contract for reading one campsite and its photos (US 01.01.05).
 * Role: Data layer in MVC; FirebaseRepository implements it.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Photo
import com.example.legion_events.model.Rating

/** Reads a selected campsite, its photos, and its ratings without changing listings or lottery entries. */
interface CampsiteDetailsRepository {
    /** Returns the active campsite with this ID, or null if it was removed or made inactive. */
    suspend fun getCampsite(campsiteId: String): Campsite?

    /** Returns campsite photos, placing the cover photo first when it belongs to this campsite. */
    suspend fun getCampsitePhotos(campsiteId: String, coverPhotoId: String?): List<Photo>

    /**
     * Returns every saved rating for this campsite, including written reviews.
     * Defaults to none so readers that only need the listing or photos don't have to implement it.
     */
    suspend fun getCampsiteRatings(campsiteId: String): List<Rating> = emptyList()
}
