/*
 * RatingSummaryTest.kt
 *
 * Purpose: Verify campsite averages computed from saved ratings (US 01.01.04, 01.13.01).
 * Role: Local JVM model tests; no Firebase connection.
 * Outstanding issues: None.
 */
package com.example.legion_events.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Checks grouping, averaging, and how listings with no ratings are shown. */
class RatingSummaryTest {
    @Test fun averagesScoresPerCampsite() {
        val summaries = summarizeRatings(listOf(Rating("pine", "a", 4), Rating("pine", "b", 5), Rating("lake", "a", 2)))
        assertEquals(RatingSummary(4.5, 2), summaries["pine"])
        assertEquals(RatingSummary(2.0, 1), summaries["lake"])
        assertNull(summaries["none"])
    }

    @Test fun aListingWithoutRatingsShowsNoneEvenIfStoredValuesAreStale() {
        val stale = Campsite("pine", "alice", "Pine Ridge", "Banff", 6, 6500, ratingAverage = 4.0, ratingCount = 3)
        val shown = stale.withRatings(summarizeRatings(emptyList())["pine"])
        assertEquals(0.0, shown.ratingAverage, 0.0)
        assertEquals(0L, shown.ratingCount)
    }
}
