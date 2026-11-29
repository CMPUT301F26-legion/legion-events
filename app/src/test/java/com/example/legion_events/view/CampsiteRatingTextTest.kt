/*
 * CampsiteRatingTextTest.kt
 *
 * Purpose: Verify the rating line shown on Explore cards and campsite details (US 01.01.04).
 * Role: Local JVM view-helper tests.
 * Outstanding issues: None.
 */
package com.example.legion_events.view

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the empty, singular, and plural rating labels. */
class CampsiteRatingTextTest {
    @Test fun formatsTheAverageAndCount() {
        assertEquals("No ratings yet", campsiteRating(0.0, 0))
        assertEquals("4.0 / 5 · 1 rating", campsiteRating(4.0, 1))
        assertEquals("4.5 / 5 · 2 ratings", campsiteRating(4.5, 2))
    }
}
