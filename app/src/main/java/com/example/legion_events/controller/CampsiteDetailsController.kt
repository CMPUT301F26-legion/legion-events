/*
 * CampsiteDetailsController.kt
 *
 * Purpose: Loads one campsite, its photos, and its ratings and reviews for S04 campsite details
 *   (US 01.01.05, 01.12.01, 01.13.01, 01.13.02).
 * Role: Controller in MVC; CampsiteDetailsScreen renders its state and CampsiteDetailsRepository supplies the data.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.legion_events.data.CampsiteDetailsRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Photo
import com.example.legion_events.model.Rating
import com.example.legion_events.model.summarizeRatings
import com.example.legion_events.model.withRatings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Read-only information shown by the details screen.
 * @property campsite Selected listing, or null before loading or when unavailable.
 * @property loading Whether the campsite request is pending.
 * @property error Campsite request failure message.
 * @property photos Photos belonging to this campsite, cover first.
 * @property photosLoading Whether photos are still loading.
 * @property photosError Photo request failure message; listing information remains visible.
 * @property reviews Ratings with a written review, newest first.
 * @property ratingsError Rating request failure message; listing information remains visible.
 */
data class CampsiteDetailsState(
    val campsite: Campsite? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val photos: List<Photo> = emptyList(),
    val photosLoading: Boolean = false,
    val photosError: String? = null,
    val reviews: List<Rating> = emptyList(),
    val ratingsError: String? = null,
)

/**
 * Loads a selected campsite once per navigation entry and handles explicit retries.
 * @property campsiteId Document ID passed through the shared router.
 * @property repository Provides campsite, photo, and rating reads.
 */
class CampsiteDetailsController(
    private val campsiteId: String,
    private val repository: CampsiteDetailsRepository,
) : ViewModel() {
    /** Current details and photo request state, changed only by this controller. */
    private val mutableState = MutableStateFlow(CampsiteDetailsState())
    /** State collected by the view with lifecycle awareness. */
    val state = mutableState.asStateFlow()
    /** Current listing request, cancelled before retrying. */
    private var request: Job? = null
    /** Independent photo request so an image failure does not hide the listing. */
    private var photoRequest: Job? = null
    /** Independent rating request; averages are computed here because no backend keeps them current. */
    private var ratingRequest: Job? = null

    init { retry() }

    /** Reloads the campsite, cancelling previous work instead of creating duplicate requests. */
    fun retry() {
        request?.cancel()
        photoRequest?.cancel()
        ratingRequest?.cancel()
        mutableState.value = CampsiteDetailsState()
        request = viewModelScope.launch {
            try {
                val campsite = repository.getCampsite(campsiteId)
                mutableState.value = CampsiteDetailsState(campsite = campsite, loading = false)
                if (campsite != null) { retryPhotos(); retryRatings() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = CampsiteDetailsState(loading = false,
                    error = "Could not load this campsite. Check your connection and retry.")
            }
        }
    }

    /** Retries photos without reloading the campsite or losing its visible information. */
    fun retryPhotos() {
        val campsite = state.value.campsite ?: return
        photoRequest?.cancel()
        mutableState.value = state.value.copy(photosLoading = true, photosError = null)
        photoRequest = viewModelScope.launch {
            try {
                val photos = repository.getCampsitePhotos(campsite.id, campsite.photoId)
                mutableState.value = state.value.copy(photos = photos, photosLoading = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = state.value.copy(photosLoading = false,
                    photosError = "Could not load campsite photos. Please retry.")
            }
        }
    }

    /** Reloads ratings without reloading the campsite; the average and reviews come from the same read. */
    fun retryRatings() {
        if (state.value.campsite == null) return
        ratingRequest?.cancel()
        mutableState.value = state.value.copy(ratingsError = null)
        ratingRequest = viewModelScope.launch {
            try {
                val ratings = repository.getCampsiteRatings(campsiteId)
                mutableState.value = state.value.copy(
                    campsite = state.value.campsite?.withRatings(summarizeRatings(ratings)[campsiteId]),
                    reviews = ratings.filter { it.review != null }.sortedByDescending { it.createdAt })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = state.value.copy(ratingsError = "Could not load ratings and reviews. Please retry.")
            }
        }
    }
}
