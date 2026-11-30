/*
 * CampsiteListControllerTest.kt
 *
 * Purpose: Unit tests for CampsiteListController search and filters (US 01.01.01, 01.01.03).
 * Role: Uses a fake CampsiteRepository.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.model.Campsite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CampsiteListControllerTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private val sites = listOf(
        Campsite("pine", "alice", "Forêt Camp", "Banff", 6, 10_001, amenities = listOf("Water")),
        Campsite("spruce", "bob", "Spruce Creek", "Jasper", 2, 6500),
        Campsite("meadow", "alice", "Meadow", "Banff", 4, 10_000, tags = listOf("Quiet")),
    )

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { store.clear(); Dispatchers.resetMain() }

    @Test fun searchMatchesAllWordsWithoutCaseOrAccentDifferences() {
        assertEquals(listOf("pine"), CampsiteListState(sites, "FORET banff water").visible.map { it.id })
        assertEquals(listOf("meadow"), CampsiteListState(sites, "quiet").visible.map { it.id })
        assertTrue(CampsiteListState(sites, "forest nonexistent").visible.isEmpty())
        assertEquals(sites, CampsiteListState(sites, "  ").visible)
    }

    @Test fun guestAndBudgetFiltersUseStoredCapacityAndIntegerCents() {
        assertEquals(listOf("pine", "meadow"), CampsiteListState(sites, filter = CampsiteFilter.GROUPS).visible.map { it.id })
        assertEquals(listOf("spruce", "meadow"), CampsiteListState(sites, filter = CampsiteFilter.BUDGET).visible.map { it.id })
        assertEquals(listOf("meadow"), CampsiteListState(sites, "banff", CampsiteFilter.BUDGET).visible.map { it.id })
    }

    @Test fun searchAndFilterAreRestoredFromSavedState() = runTest(dispatcher) {
        val repository = object : CampsiteRepository { override fun observeCampsites() = flowOf(sites) }
        val saved = SavedStateHandle(mapOf("query" to "banff", "filter" to "BUDGET"))
        val controller = controller(repository, saved)
        runCurrent()
        assertEquals(listOf("meadow"), controller.state.value.visible.map { it.id })
        controller.search("jasper")
        controller.filter(CampsiteFilter.ALL)
        assertEquals("jasper", saved.get<String>("query"))
        assertEquals("ALL", saved.get<String>("filter"))
        assertFalse(controller.state.value.loading)
    }

    /** Location, date, and group size narrow the visible listings together (US 01.01.02). */
    @Test fun locationDateAndGuestFiltersNarrowTheVisibleListingsTogether() {
        val nights = listOf(sites[0].copy(availableNights = listOf("2026-12-04")), sites[1], sites[2].copy(availableNights = listOf("2026-12-04")))
        assertEquals(listOf("pine", "meadow"), CampsiteListState(nights, availableAt = "2026-12-04").visible.map { it.id })
        assertEquals(listOf("pine", "meadow"), CampsiteListState(nights, location = "banff").visible.map { it.id })
        assertEquals(listOf("spruce"), CampsiteListState(nights, location = "JASPER").visible.map { it.id })
        assertEquals(listOf("pine", "meadow"), CampsiteListState(nights, guests = 4).visible.map { it.id })
        assertEquals(listOf("pine"), CampsiteListState(nights, location = "Banff", availableAt = "2026-12-04", guests = 5).visible.map { it.id })
        assertEquals(emptyList<String>(), CampsiteListState(nights, location = "Jasper", guests = 3).visible.map { it.id })
    }

    /** Location and group size are saved, restored, and validated. */
    @Test fun locationDateAndGuestFiltersAreSavedRestoredAndValidated() = runTest(dispatcher) {
        val repository = object : CampsiteRepository { override fun observeCampsites() = flowOf(sites) }
        val saved = SavedStateHandle(mapOf("availableAt" to "2026-12-04", "location" to "Banff", "guests" to 0))
        val controller = controller(repository, saved)
        runCurrent()
        assertEquals("2026-12-04", controller.state.value.availableAt)
        assertEquals("Banff", controller.state.value.location)
        assertNull(controller.state.value.guests)
        controller.setAvailableAt(null); controller.setLocation("Jasper"); controller.setGuests(5)
        assertNull(saved.get<String>("availableAt"))
        assertEquals("Jasper", saved.get<String>("location"))
        assertEquals(5, saved.get<Int>("guests"))
        assertThrows(IllegalArgumentException::class.java) { controller.setAvailableAt("2026-13-01") }
        assertThrows(IllegalArgumentException::class.java) { controller.setGuests(0) }
        assertEquals(5, controller.state.value.guests)
    }

    /** A site for exactly N guests fits a group of N. */
    @Test fun aCampsiteFitsGroupsUpToItsCapacity() {
        val meadow = sites.single { it.id == "meadow" }   // maxGuests = 4
        assertTrue(campsiteFits(meadow, 3))
        assertTrue(campsiteFits(meadow, 4))
        assertFalse(campsiteFits(meadow, 5))
    }

    @Test fun filterByDateChecksTheLoadedCampsitesOfferedNights() = runTest(dispatcher) {
        val open = Campsite("lake", "carol", "Lake", "Canmore", 3, 5000, availableNights = listOf("2026-12-04", "2026-12-05"))
        val repository = object : CampsiteRepository { override fun observeCampsites() = flowOf(sites + open) }
        val controller = controller(repository, SavedStateHandle())
        runCurrent()
        assertTrue(controller.filterByDate("2026-12-04", "lake"))
        assertFalse(controller.filterByDate("2026-12-06", "lake"))
        assertFalse(controller.filterByDate("2026-12-04", "pine"))
        assertFalse(controller.filterByDate("2026-12-04", "missing"))
        for (bad in listOf("2026-12-4", "2026-02-30", "04/12/2026", "", "2026-12-04T00:00")) {
            assertThrows(IllegalArgumentException::class.java) { controller.filterByDate(bad, "lake") }
        }
    }

    @Test fun retryRecoversFromFailureAndKeepsOnlyOneListener() = runTest(dispatcher) {
        var fail = true
        var active = 0
        val repository = object : CampsiteRepository {
            override fun observeCampsites() = flow {
                active++
                try {
                    if (fail) error("Connection unavailable. Retry.")
                    emit(sites)
                    awaitCancellation()
                } finally { active-- }
            }
        }
        val controller = controller(repository, SavedStateHandle())
        runCurrent()
        assertEquals("Connection unavailable. Retry.", controller.state.value.error)
        assertFalse(controller.state.value.loading)
        fail = false
        repeat(5) { controller.retry() }
        runCurrent()
        assertEquals(1, active)
        assertEquals(sites, controller.state.value.visible)
        assertNull(controller.state.value.error)
        store.clear()
        runCurrent()
        assertEquals(0, active)
    }

    /** Campsites offering a night that is already booked are hidden for that night only (US 01.01.02). */
    @Test fun dateFilterHidesCampsitesAlreadyBookedThatNight() = runTest(dispatcher) {
        val asked = mutableListOf<String>()
        val repository = object : CampsiteRepository {
            override fun observeCampsites() = flowOf(offered)
            override suspend fun getBookedCampsiteIds(night: String): Set<String> {
                asked += night
                return if (night == "2026-12-04") setOf("lake") else emptySet()
            }
        }
        val controller = controller(repository, SavedStateHandle())
        runCurrent()
        controller.setAvailableAt("2026-12-04"); runCurrent()
        assertEquals(listOf("ridge"), controller.state.value.visible.map { it.id })
        controller.setAvailableAt("2026-12-05"); runCurrent()
        assertEquals(listOf("lake"), controller.state.value.visible.map { it.id })
        controller.setAvailableAt(null); runCurrent()
        assertEquals(listOf("lake", "ridge"), controller.state.value.visible.map { it.id })
        assertEquals(listOf("2026-12-04", "2026-12-05"), asked)
    }

    /** A restored date loads its bookings; if the lookup fails, offered nights are still shown. */
    @Test fun restoredDateLoadsBookingsAndAFailedLookupFallsBackToOfferedNights() = runTest(dispatcher) {
        val booked = object : CampsiteRepository {
            override fun observeCampsites() = flowOf(offered)
            override suspend fun getBookedCampsiteIds(night: String) = setOf("lake")
        }
        val restored = controller(booked, SavedStateHandle(mapOf("availableAt" to "2026-12-04")))
        runCurrent()
        assertEquals(listOf("ridge"), restored.state.value.visible.map { it.id })
        store.clear()

        val failing = object : CampsiteRepository {
            override fun observeCampsites() = flowOf(offered)
            override suspend fun getBookedCampsiteIds(night: String): Set<String> = error("Offline")
        }
        val fallback = controller(failing, SavedStateHandle())
        runCurrent()
        fallback.setAvailableAt("2026-12-04"); runCurrent()
        assertEquals(listOf("lake", "ridge"), fallback.state.value.visible.map { it.id })
    }

    private val offered = listOf(
        Campsite("lake", "bob", "Lake", "Jasper", 4, 5000, availableNights = listOf("2026-12-04", "2026-12-05")),
        Campsite("ridge", "bob", "Ridge", "Hinton", 4, 5000, availableNights = listOf("2026-12-04")),
    )

    private fun controller(repository: CampsiteRepository, saved: SavedStateHandle): CampsiteListController =
        ViewModelProvider.create(store, viewModelFactory {
            initializer { CampsiteListController(repository, saved) }
        })[CampsiteListController::class]
}
