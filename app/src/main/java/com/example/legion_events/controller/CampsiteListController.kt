/*
 * CampsiteListController.kt
 *
 * Purpose: Searches and filters active campsites for S02/S03 (US 01.01.01, 01.01.03, 01.01.04).
 * Role: Controller in MVC; HomeScreen renders its state and CampsiteRepository streams the listings.
 * Outstanding issues: Booked nights are read when a date is chosen, so a stay booked while the list is open
 *   still shows until the date is chosen again.
 */
package com.example.legion_events.controller

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.legion_events.model.nightFormat
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.model.Campsite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

/** Optional guest-capacity or nightly-price filter. */
enum class CampsiteFilter { ALL, GROUPS, BUDGET }

/**
 * Data displayed by the campsite search screen.
 * @property campsites Active listings returned by Firestore.
 * @property query Search words entered by the user.
 * @property filter Selected guest-capacity or price filter.
 * @property availableAt Only show campsites offering this `YYYY-MM-DD` night, or null for any date.
 * @property location Only show campsites whose location contains these words; empty for any location.
 * @property guests Only show campsites that fit at least this many guests, or null for any size.
 * @property loading Whether the initial result is pending.
 * @property error Request failure message, or null.
 * @property bookedOnNight Campsites already booked on [availableAt]; hidden by the date filter.
 */
data class CampsiteListState(
    val campsites: List<Campsite> = emptyList(),
    val query: String = "",
    val filter: CampsiteFilter = CampsiteFilter.ALL,
    val availableAt: String? = null,
    val location: String = "",
    val guests: Int? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val bookedOnNight: Set<String> = emptySet(),
) {
    /** Listings matching every search word, the selected filter, and each set location, date, or guest filter (US 01.01.02). Prices are in cents. */
    val visible: List<Campsite> get() {
        val words = normalized(query).split(Regex("\\s+")).filter(String::isNotBlank)
        val place = normalized(location).split(Regex("\\s+")).filter(String::isNotBlank)
        return campsites.filter { site ->
            val text = normalized(listOf(site.name, site.locationName, site.description,
                site.amenities.joinToString(" "), site.tags.joinToString(" ")).joinToString(" "))
            words.all { it in text } && when (filter) {
                CampsiteFilter.ALL -> true
                CampsiteFilter.GROUPS -> site.maxGuests >= 4
                CampsiteFilter.BUDGET -> site.pricePerNight <= 10_000
            } && (availableAt == null || (campsiteAvailableAt(site, availableAt) && site.id !in bookedOnNight))
                && place.all { it in normalized(site.locationName) }
                && (guests == null || campsiteFits(site, guests))
        }
    }
}

/**
 * Returns whether a campsite's owner offers one night. Nights already held by bookings are not checked.
 * @param campsite The listing; its [Campsite.availableNights] are checked.
 * @param date A `YYYY-MM-DD` night.
 */
fun campsiteAvailableAt(campsite: Campsite, date: String): Boolean = date in campsite.availableNights

/**
 * Returns whether a campsite can hold a group.
 * @param campsite The listing; its [Campsite.maxGuests] is compared.
 * @param guests The group size.
 * @return True if `maxGuests >= guests`, so a site for exactly that many guests is included.
 */
fun campsiteFits(campsite: Campsite, guests: Int): Boolean = campsite.maxGuests >= guests

/** Removes case and accent differences when matching search words. */
private fun normalized(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

/**
 * Loads active listings and retains the user's search through screen recreation.
 * @property repository Reads campsite data.
 * @property savedState Stores the search text and selected filter.
 */
class CampsiteListController(
    private val repository: CampsiteRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    /** Setup and search state changed only by this controller. */
    private val mutableState = MutableStateFlow(CampsiteListState(
        query = savedState["query"] ?: "",
        filter = runCatching { CampsiteFilter.valueOf(savedState["filter"] ?: "ALL") }
            .getOrDefault(CampsiteFilter.ALL),
        availableAt = savedState.get<String>("availableAt")?.takeIf(::isNightKey),
        location = savedState["location"] ?: "",
        guests = savedState.get<Int>("guests")?.takeIf { it >= 1 },
    ))
    /** Read-only state for the screen. */
    val state = mutableState.asStateFlow()
    /** Current request; cancelled before Retry attaches a replacement listener. */
    private var listener: Job? = null
    /** Current booked-night lookup; replaced when another date is chosen. */
    private var bookedLookup: Job? = null

    init {
        retry()
        loadBookedNight(state.value.availableAt)
    }

    /** Updates and saves the search text without starting another database request. */
    fun search(query: String) {
        savedState["query"] = query
        mutableState.value = state.value.copy(query = query)
    }

    /** Applies and saves the selected filter. */
    fun filter(filter: CampsiteFilter) {
        savedState["filter"] = filter.name
        mutableState.value = state.value.copy(filter = filter)
    }

    /**
     * Returns whether a loaded active campsite is offered on one night.
     * Checks the owner's `availableNights` only; nights already held by bookings are not checked.
     * @param date A night in `YYYY-MM-DD` format, e.g. "2026-12-04".
     * @param campsiteId The campsite document ID.
     * @return True if the campsite is loaded and lists [date]; false if it does not, or is not loaded.
     * @throws IllegalArgumentException If [date] is not a real `YYYY-MM-DD` date.
     */
    fun filterByDate(date: String, campsiteId: String): Boolean {
        require(isNightKey(date)) { "Use a YYYY-MM-DD date." }
        return state.value.campsites.find { it.id == campsiteId }?.let { campsiteAvailableAt(it, date) } == true
    }

    /**
     * Shows only campsites offering one night that is not already booked, and saves the choice.
     * @param date A `YYYY-MM-DD` night, or null to show any date.
     * @throws IllegalArgumentException If [date] is not a real `YYYY-MM-DD` date.
     */
    fun setAvailableAt(date: String?) {
        require(date == null || isNightKey(date)) { "Use a YYYY-MM-DD date." }
        savedState["availableAt"] = date
        mutableState.value = state.value.copy(availableAt = date, bookedOnNight = emptySet())
        loadBookedNight(date)
    }

    /** Loads the campsites booked on [date]; if that fails, the filter falls back to offered nights only. */
    private fun loadBookedNight(date: String?) {
        bookedLookup?.cancel()
        if (date == null) return
        bookedLookup = viewModelScope.launch {
            val booked = try {
                repository.getBookedCampsiteIds(date)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptySet()
            }
            if (state.value.availableAt == date) mutableState.value = state.value.copy(bookedOnNight = booked)
        }
    }

    /**
     * Shows only campsites whose location contains these words, and saves them.
     * @param location Words such as "Banff" or "Jasper"; empty for any location.
     */
    fun setLocation(location: String) {
        savedState["location"] = location
        mutableState.value = state.value.copy(location = location)
    }

    /**
     * Shows only campsites that fit at least this many guests, and saves the count.
     * @param guests A group size of one or more, or null for any size.
     */
    fun setGuests(guests: Int?) {
        require(guests == null || guests >= 1) { "Use one or more guests." }
        savedState["guests"] = guests
        mutableState.value = state.value.copy(guests = guests)
    }

    /** Reloads listings after a failure, keeping only one active listener. */
    fun retry() {
        listener?.cancel()
        mutableState.value = state.value.copy(loading = true, error = null)
        listener = viewModelScope.launch {
            try {
                repository.observeCampsites().collect {
                    mutableState.value = state.value.copy(campsites = it, loading = false, error = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = state.value.copy(loading = false,
                    error = error.message ?: "Could not load campsites. Please retry.")
            }
        }
    }
}

/** True for a real calendar date written exactly as `YYYY-MM-DD`, matching stored night keys. */
private fun isNightKey(date: String): Boolean {
    if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(date)) return false
    val format = nightFormat().apply { isLenient = false }
    return runCatching { format.format(format.parse(date)!!) == date }.getOrDefault(false)
}
