/*
 * CampsiteMapTest.kt
 *
 * Purpose: Verify the map links built from a campsite's geolocation (S04b).
 * Role: Local JVM view-helper tests.
 * Outstanding issues: None.
 */
package com.example.legion_events.view

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the pin label encoding and the web fallback link. */
class CampsiteMapTest {
    @Test fun geoLinkDropsALabelledPinAtTheCoordinates() {
        assertEquals("geo:53.400000,-117.570000?q=53.400000,-117.570000(Hinton%20Ridge%20%26%20Lake)",
            campsiteGeoUri(53.4, -117.57, "Hinton Ridge & Lake"))
    }

    @Test fun webLinkSearchesTheCoordinates() {
        assertEquals("https://www.google.com/maps/search/?api=1&query=51.178400,-115.570800",
            campsiteWebMapUrl(51.1784, -115.5708))
    }
}
