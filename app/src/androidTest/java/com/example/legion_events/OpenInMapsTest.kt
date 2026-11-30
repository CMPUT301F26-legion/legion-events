/*
 * OpenInMapsTest.kt
 *
 * Purpose: Intent tests for viewing a campsite's geolocation on a map from S04 (geolocation support).
 * Role: Drives CampsiteDetailsScreen with fake data and a fake map opener; no app outside the test is launched.
 * Outstanding issues: None.
 */
package com.example.legion_events

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.legion_events.controller.CampsiteDetailsState
import com.example.legion_events.model.Campsite
import com.example.legion_events.view.CampsiteDetailsScreen
import com.google.firebase.firestore.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The button hands the owner-provided coordinates to the map opener and explains when none is available. */
class OpenInMapsTest {
    @get:Rule val compose = createComposeRule()
    private val site = Campsite("ridge", "owner", "Hinton Ridge", "Hinton AB", 8, 6500,
        location = GeoPoint(53.4, -117.57))
    private val opened = mutableListOf<Triple<Double, Double, String>>()

    @Test fun openInMapsSendsTheCampsiteCoordinates() {
        show { latitude, longitude, name -> opened += Triple(latitude, longitude, name); true }
        compose.onNodeWithText("53.40000, -117.57000").assertIsDisplayed()
        compose.onNodeWithText("Open in Maps").performClick()
        compose.runOnIdle { assertEquals(listOf(Triple(53.4, -117.57, "Hinton Ridge")), opened) }
        compose.onNodeWithText("No maps app or browser on this device can open the location.").assertDoesNotExist()
    }

    @Test fun aDeviceWithoutAMapAppShowsAMessage() {
        show { _, _, _ -> false }
        compose.onNodeWithText("Open in Maps").performClick()
        compose.onNodeWithText("No maps app or browser on this device can open the location.").assertIsDisplayed()
    }

    /** Shows the loaded campsite and scrolls its details list to the map button. */
    private fun show(openMap: (Double, Double, String) -> Boolean) {
        compose.setContent {
            CampsiteDetailsScreen(CampsiteDetailsState(campsite = site, loading = false), onBack = {}, onRetry = {},
                onRetryPhotos = {}, onOpenMap = openMap)
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Open in Maps"))
    }
}
