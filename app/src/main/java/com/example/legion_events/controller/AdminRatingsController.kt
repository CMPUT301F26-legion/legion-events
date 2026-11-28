/*
 * AdminRatingsController.kt
 *
 * Purpose: S19 Ratings tab: list every campsite rating with its campsite and rater, and remove one
 *   after confirming (US 03.09.01).
 * Role: Controller in MVC; AdminRatingsScreen renders its state, AdminRatingRepository supplies and
 *   deletes ratings, and AdminRepository supplies campsite and profile names.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.legion_events.data.AdminRatingRepository
import com.example.legion_events.data.AdminRepository
import com.example.legion_events.model.Rating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * One rating in the admin list.
 * @property rating The stored rating.
 * @property campsiteName The rated campsite's name, or a fallback.
 * @property raterName The entrant who rated it.
 * @property time When it was last changed.
 */
data class AdminRatingRow(val rating: Rating, val campsiteName: String, val raterName: String, val time: String) {
    /** Stable key for the rating document. */
    val key: String get() = "${rating.campsiteId}_${rating.userId}"
}

/**
 * What the S19 Ratings tab shows.
 * @property loading Whether the ratings are loading.
 * @property error Why the ratings could not be loaded, or null.
 * @property rows Every rating, newest first.
 * @property confirming The rating waiting for the admin to confirm its removal, or null.
 * @property removing Whether a removal is being saved.
 * @property result Confirmation after a removal, or null.
 * @property actionError Why a removal failed, or null.
 */
data class AdminRatingsState(
    val loading: Boolean = true,
    val error: String? = null,
    val rows: List<AdminRatingRow> = emptyList(),
    val confirming: AdminRatingRow? = null,
    val removing: Boolean = false,
    val result: String? = null,
    val actionError: String? = null,
)

/**
 * Loads every rating with campsite and rater names, and removes ratings.
 * @property ratings Reads and deletes ratings.
 * @property admin Reads campsites and profiles to label each rating.
 * @property zone Time zone for the displayed times.
 */
class AdminRatingsController(
    private val ratings: AdminRatingRepository,
    private val admin: AdminRepository,
    private val zone: TimeZone = TimeZone.getDefault(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(AdminRatingsState())
    /** State collected by the S19 Ratings tab. */
    val state = mutableState.asStateFlow()
    /** Current load, cancelled before reloading. */
    private var request: Job? = null

    init { refresh() }

    /** Reloads every rating. */
    fun refresh() {
        request?.cancel()
        mutableState.value = state.value.copy(loading = true, error = null)
        request = viewModelScope.launch {
            try {
                coroutineScope {
                    val all = async { ratings.getRatings() }
                    val sites = async { admin.getCampsites().associate { it.campsite.id to it.campsite.name } }
                    val people = async { admin.getProfiles().associateBy { it.uid } }
                    val names = sites.await()
                    val profiles = people.await()
                    val rows = all.await().map { rating ->
                        AdminRatingRow(
                            rating = rating,
                            campsiteName = names[rating.campsiteId]?.ifBlank { null } ?: "Unknown campsite",
                            raterName = profiles[rating.userId]?.let(::displayName) ?: "Unknown user",
                            time = (rating.updatedAt ?: rating.createdAt)?.let { logTime(it, zone) } ?: "Time unknown",
                        )
                    }
                    mutableState.value = state.value.copy(loading = false, rows = rows)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = state.value.copy(loading = false, error = "Could not load ratings. Please retry.")
            }
        }
    }

    /**
     * Asks to remove a rating (US 03.09.01).
     * @param key The rating's `campsiteId_userId` key.
     */
    fun requestRemove(key: String) {
        val current = state.value
        if (current.removing) return
        val row = current.rows.firstOrNull { it.key == key } ?: return
        mutableState.value = current.copy(confirming = row, result = null, actionError = null)
    }

    /** Closes the confirmation without removing. */
    fun cancelRemove() {
        if (!state.value.removing) mutableState.value = state.value.copy(confirming = null)
    }

    /** Deletes the confirmed rating and drops it from the list. */
    fun confirmRemove() {
        val current = state.value
        val pending = current.confirming ?: return
        if (current.removing) return
        mutableState.value = current.copy(removing = true)
        viewModelScope.launch {
            try {
                ratings.removeRating(pending.rating.campsiteId, pending.rating.userId)
                mutableState.value = state.value.copy(
                    removing = false,
                    confirming = null,
                    rows = state.value.rows.filterNot { it.key == pending.key },
                    result = "Removed ${pending.raterName}'s rating of ${pending.campsiteName}.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = state.value.copy(removing = false, confirming = null,
                    actionError = "Could not remove the rating. Check your connection and retry.")
            }
        }
    }
}
