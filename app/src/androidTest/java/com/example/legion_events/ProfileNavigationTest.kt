/*
 * ProfileNavigationTest.kt
 *
 * Purpose: Intent tests for S01, the policy screen, S11 editing and opt-out, the owner and admin
 *   dashboard links, and profile deletion.
 * Role: Drives AppNavigation with fake repositories so tests never change real accounts.
 * Outstanding issues: Live Firestore rules for profile update and delete are not covered by these
 *   tests.
 */
package com.example.legion_events

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.data.LotteryEntry
import com.example.legion_events.data.OfferRepository
import com.example.legion_events.data.OwnerCampsiteRepository
import com.example.legion_events.data.ProfileRepository
import com.example.legion_events.data.ReservationEntry
import com.example.legion_events.data.ReservationRepository
import com.example.legion_events.data.WaitlistRepository
import com.example.legion_events.data.UserRepository
import com.example.legion_events.data.WelcomePreferences
import com.example.legion_events.data.AdminRepository
import com.example.legion_events.data.ModeratedCampsite
import com.example.legion_events.model.BookingOffer
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Lottery
import com.example.legion_events.model.Photo
import com.example.legion_events.model.UserProfile
import com.example.legion_events.ui.theme.LegioneventsTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Uses fake repositories so profile checks never change real accounts. */
class ProfileNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private val campsites = object : CampsiteRepository {
        override fun observeCampsites() = flowOf(emptyList<Campsite>())
    }
    /** S19 reads nothing in these tests; the admin flows are in AdminNavigationTest. */
    private val admin = object : AdminRepository {
        override suspend fun getCampsites() = emptyList<ModeratedCampsite>()
        override suspend fun getCampsite(campsiteId: String): ModeratedCampsite? = null
        override suspend fun getProfiles() = emptyList<UserProfile>()
        override suspend fun getProfile(userId: String): UserProfile? = null
        override suspend fun removeCampsite(campsiteId: String) = error("Unexpected removal")
        override suspend fun removeProfile(userId: String) = error("Unexpected removal")
        override suspend fun removeOwner(userId: String): Int = error("Unexpected removal")
    }

    private val owners = object : OwnerCampsiteRepository {
        override suspend fun getMyCampsites() = emptyList<Campsite>()
        override suspend fun getMyCampsite(campsiteId: String): Campsite? = null
        override suspend fun getMyLotteries() = emptyList<Lottery>()
        override suspend fun getPhotos(photoIds: List<String>) = emptyList<Photo>()
        override suspend fun saveCampsite(campsite: Campsite, coverJpegBase64: String?) = error("Not used")
    }
    private val preferences = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("profile-navigation-test", Context.MODE_PRIVATE)
    private val profiles = FakeProfiles()
    private var accounts = 0
    /** Reads made by the pre-delete cleanup (US 01.08.01); this user has nothing left to release. */
    private var cleanupReads = 0
    private val waitlists = object : WaitlistRepository {
        override suspend fun getLotteriesForCampsite(campsiteId: String) = emptyList<LotteryEntry>()
        override suspend fun getMyEntries() = emptyList<LotteryEntry>().also { cleanupReads++ }
        override suspend fun join(lotteryId: String) = error("Unused")
        override suspend fun leave(lotteryId: String) = error("Nothing to leave")
    }
    private val offers = object : OfferRepository {
        override suspend fun getOffer(offerId: String) = null
        override suspend fun getOffersForCurrentUser() = emptyList<BookingOffer>().also { cleanupReads++ }
        override suspend fun declineOffer(offerId: String): BookingOffer = error("Nothing to decline")
    }
    private val reservations = object : ReservationRepository {
        override suspend fun getMyReservations() = emptyList<ReservationEntry>().also { cleanupReads++ }
        override suspend fun getReservation(reservationId: String) = null
        override suspend fun requestCancellation(reservationId: String): ReservationEntry = error("Nothing to cancel")
    }
    private lateinit var navigation: NavHostController

    @Before
    fun clearPreferences() {
        preferences.edit().clear().commit()
    }

    @Test
    fun welcomeIsShownOnceAndOpensPolicy() {
        open()
        compose.onNodeWithText("A fair chance to get outdoors.").assertIsDisplayed()
        compose.onNodeWithText("App policy & guidelines").performClick()
        compose.onNodeWithText("Fair lotteries").assertIsDisplayed()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Start exploring").performClick()
        waitFor("Explore campsites")
        compose.runOnIdle { assertNull(navigation.previousBackStackEntry) }

        compose.runOnIdle { assertEquals(true, WelcomePreferences(preferences).hasSeenWelcome()) }
    }

    @Test
    fun seenWelcomeGoesStraightHome() {
        WelcomePreferences(preferences).markWelcomeSeen()
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Start exploring").assertDoesNotExist()
    }

    /** S11 opens S11b Accessibility settings, and Back returns (WOW-01). */
    @Test
    fun profileOpensAccessibilitySettings() {
        WelcomePreferences(preferences).markWelcomeSeen()
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        waitFor("Alex Morgan")
        compose.onNodeWithText("Accessibility settings").performScrollTo().performClick()
        waitFor("Color blind mode")
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Alex Morgan")
    }

    @Test
    fun editsAndSavesProfileFromBottomBar() {
        WelcomePreferences(preferences).markWelcomeSeen()
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        waitFor("Alex Morgan")
        compose.onNodeWithText("Alex Morgan").performTextReplacement("Sam Lee")
        compose.onNodeWithText("Phone").performTextReplacement("780 555 0100")
        compose.onNodeWithText("Save changes").performClick()
        // The message sits below the form; on short screens it starts off screen.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Profile saved.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Profile saved.").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(Triple("Sam Lee", "alex@example.com", "780 555 0100"), profiles.saved) }

        // On short screens the keyboard left open by the form covers the switch.
        Espresso.closeSoftKeyboard()
        compose.onNode(isToggleable()).performScrollTo().performClick()
        compose.onNode(isToggleable()).assertIsOff()
        compose.runOnIdle { assertEquals(false, profiles.notifications) }
    }

    @Test
    fun invalidEmailShowsError() {
        WelcomePreferences(preferences).markWelcomeSeen()
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        waitFor("alex@example.com")
        compose.onNodeWithText("alex@example.com").performTextReplacement("alex")
        compose.onNodeWithText("Save changes").performClick()
        compose.onNodeWithText("Enter a valid email address.").assertIsDisplayed()
        compose.runOnIdle { assertNull(profiles.saved) }
    }

    @Test
    fun anyUserCanOpenOwnerDashboardButOnlyAdminsSeeAdminDashboard() {
        WelcomePreferences(preferences).markWelcomeSeen()
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Manage my campsites").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Admin dashboard").assertDoesNotExist()
        compose.onNodeWithText("Manage my campsites").performScrollTo().performClick()
        waitFor("My Campsites")
        waitFor("You have no campsites yet. Tap Add Campsite to list your first one.")
    }

    @Test
    fun adminCanOpenAdminDashboard() {
        WelcomePreferences(preferences).markWelcomeSeen()
        profiles.role = "admin"
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Admin dashboard").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Admin dashboard").performScrollTo().performClick()
        waitFor("Admin dashboard")
        compose.runOnIdle { assertEquals("admin", navigation.currentDestination?.route) }
    }

    /**
     * An admin is also an ordinary entrant and campsite owner (US 03.11.01): the same account
     * browses campsites, sees both dashboards in Profile, and opens the owner dashboard.
     */
    @Test
    fun adminCanAlsoActAsEntrantAndOwner() {
        WelcomePreferences(preferences).markWelcomeSeen()
        profiles.role = "admin"
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Admin dashboard").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Manage my campsites").performScrollTo().assertIsDisplayed().performClick()
        waitFor("My Campsites")
        compose.runOnIdle { assertEquals("owner", navigation.currentDestination?.route) }
    }

    @Test
    fun deletingProfileOpensNewAccount() {
        WelcomePreferences(preferences).markWelcomeSeen()
        open()
        waitFor("Explore campsites")
        compose.onNodeWithText("Profile").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Delete profile").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Delete profile").performScrollTo().performClick()
        compose.onNodeWithText("Delete your profile?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(0, profiles.deletes) }

        compose.onNodeWithText("Delete profile").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        // The new identity starts at the welcome screen, as a brand-new user (US 01.08.01).
        waitFor("Start exploring")
        compose.runOnIdle {
            assertEquals(1, profiles.deletes)
            assertEquals(3, cleanupReads)
            assertEquals(2, accounts)
            assertEquals(false, WelcomePreferences(preferences).hasSeenWelcome())
            assertNull(navigation.previousBackStackEntry)
        }
    }

    private fun open() {
        lateinit var controller: OnboardingController
        compose.runOnUiThread {
            controller = OnboardingController(object : UserRepository {
                override suspend fun initializeUser(): UserProfile {
                    accounts++
                    return UserProfile("entrant-$accounts")
                }
            })
        }
        compose.setContent {
            navigation = rememberNavController()
            LegioneventsTheme {
                AppNavigation(controller, navigation, campsites, profiles = profiles,
                    welcome = WelcomePreferences(preferences), owners = owners, admin = admin,
                    waitlists = waitlists, offers = offers, reservations = reservations)
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Opening your account…").fetchSemanticsNodes().isEmpty()
        }
    }

    private fun waitFor(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private class FakeProfiles : ProfileRepository {
        var saved: Triple<String, String, String>? = null
        var notifications: Boolean? = null
        var deletes = 0
        var role = "user"

        override suspend fun getPhoto(): com.example.legion_events.model.Photo? = null
        override suspend fun setPhoto(photoId: String, jpegBase64: String, previousPhotoId: String?): com.example.legion_events.model.Photo = error("Unexpected photo write")
        override suspend fun removePhoto(photoId: String): Unit = error("Unexpected photo removal")
        override suspend fun getProfile() = UserProfile("entrant", "Alex Morgan", "alex@example.com", "780-555-0142", role)

        override suspend fun updateContact(name: String, email: String, phone: String) {
            saved = Triple(name, email, phone)
        }

        override suspend fun setNotificationsEnabled(enabled: Boolean) {
            notifications = enabled
        }

        override suspend fun deleteProfile() {
            deletes++
        }
    }
}
