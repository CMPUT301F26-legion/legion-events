/*
 * NotificationOptOutTest.kt
 *
 * Purpose: Intent test for US 01.10.01: an entrant turns notifications off in Profile, owner notices
 *   leave the Inbox while other updates stay, and turning them back on restores the notices. Also checks
 *   that the Inbox's Android permission button is named so it is not mistaken for the opt-out.
 * Role: Drives the real router, Profile, and Inbox with in-memory repositories. The notice fake hides
 *   notices while opted out, as FirebaseOwnerNoticeRepository.observeReceived does.
 * Outstanding issues: None.
 */
package com.example.legion_events

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.data.NotificationRepository
import com.example.legion_events.data.OwnerNoticeRepository
import com.example.legion_events.data.ProfileRepository
import com.example.legion_events.data.UserRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.OwnerNotice
import com.example.legion_events.model.Photo
import com.example.legion_events.model.ReservationConfirmedNotification
import com.example.legion_events.model.UserProfile
import com.example.legion_events.ui.theme.LegioneventsTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NotificationOptOutTest {
    @get:Rule val compose = createComposeRule()

    /** The entrant's saved notificationsEnabled field. */
    private val enabled = MutableStateFlow(true)
    private var permissionRequests = 0

    private val profiles = object : ProfileRepository {
        override suspend fun getPhoto(): Photo? = null
        override suspend fun setPhoto(photoId: String, jpegBase64: String, previousPhotoId: String?): Photo = error("Unexpected")
        override suspend fun removePhoto(photoId: String): Unit = error("Unexpected")
        override suspend fun getProfile() = UserProfile("ella", "Ella Entrant", notificationsEnabled = enabled.value)
        override suspend fun updateContact(name: String, email: String, phone: String) = Unit
        override suspend fun setNotificationsEnabled(enabled: Boolean) { this@NotificationOptOutTest.enabled.value = enabled }
        override suspend fun deleteProfile() = Unit
    }

    private val notice = OwnerNotice("n1", "owner", "lottery", "Bring bear spray", listOf("ella"), Timestamp.now())
    private val notices = object : OwnerNoticeRepository {
        override suspend fun sendNotification(lotteryId: String, message: String): Int = error("Entrants do not send")
        override suspend fun getSentNotices(): List<OwnerNotice> = emptyList()
        override fun observeReceived(userId: String) = enabled.map { on -> if (on) listOf(notice) else emptyList() }
    }

    /** A reservation update, which the opt-out must not hide. */
    private val updates = NotificationRepository {
        flowOf(listOf(ReservationConfirmedNotification("r1", "res-1", Timestamp.now())))
    }

    @Test fun optingOutHidesOwnerNoticesUntilOptingBackIn() {
        open()
        tab("Inbox")
        waitFor("Bring bear spray")
        compose.onNodeWithText("Reservation confirmed").assertExists()
        compose.onNodeWithText("Turn on Android notifications").performClick()
        compose.runOnIdle { assertEquals(1, permissionRequests) }

        tab("Profile")
        waitFor("Allow push notifications")
        switch().assertIsOn().performClick()
        compose.waitUntil(5_000) { !enabled.value }
        switch().assertIsOff()

        tab("Inbox")
        waitFor("Reservation confirmed")
        compose.onNodeWithText("Bring bear spray").assertDoesNotExist()

        tab("Profile")
        waitFor("Allow push notifications")
        switch().performClick()
        compose.waitUntil(5_000) { enabled.value }

        tab("Inbox")
        waitFor("Bring bear spray")
        compose.onNodeWithText("Reservation confirmed").assertExists()
    }

    private fun open() {
        lateinit var login: OnboardingController
        compose.runOnUiThread {
            login = OnboardingController(object : UserRepository {
                override suspend fun initializeUser() = UserProfile("ella", "Ella Entrant")
            })
        }
        val campsites = object : CampsiteRepository { override fun observeCampsites() = flowOf(emptyList<Campsite>()) }
        compose.setContent {
            LegioneventsTheme {
                AppNavigation(login, rememberNavController(), campsites, profiles = profiles, notifications = updates,
                    notices = notices, onEnablePush = { permissionRequests++ })
            }
        }
        waitFor("Explore campsites")
    }

    /** The Profile opt-out switch row. */
    private fun switch() = compose.onNode(hasText("Allow push notifications") and isToggleable())

    /** Taps a bottom bar tab; the screen may also show the same word as its title. */
    private fun tab(label: String) = compose.onAllNodes(hasText(label) and hasClickAction())[0].performClick()

    private fun waitFor(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
}
