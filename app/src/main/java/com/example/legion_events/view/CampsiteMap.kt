/*
 * CampsiteMap.kt
 *
 * Purpose: Shows a campsite's owner-provided geolocation on a map (S04b, geolocation support).
 * Role: View helper in MVC; hands the coordinates to the phone's maps app instead of embedding a map,
 *   so no extra library or API key is needed.
 * Outstanding issues: None.
 */
package com.example.legion_events.view

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder
import java.util.Locale

/** A `geo:` link that drops a pin labelled with the campsite name, understood by Android maps apps. */
internal fun campsiteGeoUri(latitude: Double, longitude: Double, name: String): String {
    val label = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    return String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", latitude, longitude, latitude, longitude, label)
}

/** A web map link, used when no maps app is installed. */
internal fun campsiteWebMapUrl(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", latitude, longitude)

/**
 * Opens the campsite in a maps app, falling back to the web map in a browser.
 * @return false when nothing on the device can open either link.
 */
internal fun openCampsiteMap(context: Context, latitude: Double, longitude: Double, name: String): Boolean {
    for (link in listOf(campsiteGeoUri(latitude, longitude, name), campsiteWebMapUrl(latitude, longitude))) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
            return true
        } catch (_: ActivityNotFoundException) {
            // Try the next link.
        }
    }
    return false
}
