/*
 * AdminRatingsControllerTest.kt
 *
 * Purpose: Unit tests for the S19 Ratings tab (US 03.09.01).
 * Role: Tests AdminRatingsController with in-memory rating and admin repositories.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

/** Verifies listing and removing campsite ratings as an admin. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminRatingsControllerTest {
    private val dispatcher = StandardTestDispatcher()
    private val regina = TimeZone.getTimeZone("America/Regina")

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun TestScope.controller(ratings: FakeAdminRatingRepository = FakeAdminRatingRepository()) =
        AdminRatingsController(ratings, FakeAdminRepository(), regina).also { runCurrent() }

    /** Every rating is listed with its campsite, rater, score, and last change time. */
    @Test fun listsEveryRatingWithNames() = runTest(dispatcher) {
        val rows = controller().state.value.rows
        assertEquals(listOf("lake_john", "pine_jane", "gone_ghost"), rows.map { it.key })
        assertEquals(listOf("Two Jack Lakeside", "Pine Ridge", "Unknown campsite"), rows.map { it.campsiteName })
        assertEquals(listOf("John Roe", "Jane Doe", "Unknown user"), rows.map { it.raterName })
        assertEquals(listOf(1, 5, 3), rows.map { it.rating.score })
        assertEquals("Nov 24, 2026, 6:30 AM", rows.first().time)
        assertEquals("Time unknown", rows.last().time)
    }

    /** Remove asks first; Cancel deletes nothing. */
    @Test fun cancelKeepsTheRating() = runTest(dispatcher) {
        val ratings = FakeAdminRatingRepository()
        val controller = controller(ratings)
        controller.requestRemove("lake_john")
        assertEquals("lake_john", controller.state.value.confirming?.key)
        controller.cancelRemove()
        runCurrent()
        assertNull(controller.state.value.confirming)
        assertTrue(ratings.removed.isEmpty())
    }

    /** Confirming deletes the rating and drops it from the list (US 03.09.01). */
    @Test fun confirmRemovesTheRating() = runTest(dispatcher) {
        val ratings = FakeAdminRatingRepository()
        val controller = controller(ratings)
        controller.requestRemove("lake_john")
        controller.confirmRemove()
        runCurrent()
        with(controller.state.value) {
            assertEquals(listOf("lake_john"), ratings.removed)
            assertEquals(listOf("pine_jane", "gone_ghost"), rows.map { it.key })
            assertEquals("Removed John Roe's rating of Two Jack Lakeside.", result)
            assertFalse(removing)
        }
    }

    /** A failed delete keeps the rating and explains the failure. */
    @Test fun failedRemovalKeepsTheRating() = runTest(dispatcher) {
        val ratings = FakeAdminRatingRepository()
        val controller = controller(ratings)
        ratings.failure = IllegalStateException("offline")
        controller.requestRemove("pine_jane")
        controller.confirmRemove()
        runCurrent()
        assertEquals("Could not remove the rating. Check your connection and retry.", controller.state.value.actionError)
        assertEquals(3, controller.state.value.rows.size)
    }

    /** An unknown key opens no confirmation. */
    @Test fun unknownRatingIsIgnored() = runTest(dispatcher) {
        val controller = controller()
        controller.requestRemove("missing_user")
        assertNull(controller.state.value.confirming)
    }

    /** A failed load shows an error, and Retry recovers; no ratings shows an empty list. */
    @Test fun failureRetryAndEmpty() = runTest(dispatcher) {
        val ratings = FakeAdminRatingRepository().apply { failure = IllegalStateException("offline") }
        val controller = controller(ratings)
        assertEquals("Could not load ratings. Please retry.", controller.state.value.error)
        ratings.failure = null
        ratings.ratings = emptyList()
        controller.refresh()
        runCurrent()
        assertNull(controller.state.value.error)
        assertTrue(controller.state.value.rows.isEmpty())
    }
}
