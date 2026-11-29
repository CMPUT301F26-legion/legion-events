/*
 * AdminRatingsNavigationTest.kt
 *
 * Purpose: Intent tests for the S19 Ratings tab: list every campsite rating and review, and remove a
 *   rating (US 03.09.01) or only its review (US 03.10.01) after confirming.
 * Role: Drives the real router and screens with in-memory repositories; no Firebase data changes.
 * Outstanding issues: None.
 */
package com.example.legion_events

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.data.AdminRatingRepository
import com.example.legion_events.data.AdminRepository
import com.example.legion_events.data.CampsiteDetailsRepository
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.data.ModeratedCampsite
import com.example.legion_events.data.UserRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Photo
import com.example.legion_events.model.Rating
import com.example.legion_events.model.UserProfile
import com.example.legion_events.ui.theme.LegioneventsTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Walks the S19 Ratings tab as an admin, with fake data. */
class AdminRatingsNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var navigation: NavHostController

    private val admin = object : AdminRepository {
        val campsites = listOf(
            ModeratedCampsite(Campsite("lake", "jane", "Two Jack Lakeside", "Banff", 6, 3800, photoId = "p1"), true),
            ModeratedCampsite(Campsite("pine", "jill", "Pine Ridge", "Jasper", 4, 2900), true),
        )
        val profiles = listOf(UserProfile("jane", name = "Jane Doe"), UserProfile("jill", name = "Jill Poe"))

        override suspend fun getCampsites() = campsites
        override suspend fun getCampsite(campsiteId: String) = campsites.firstOrNull { it.campsite.id == campsiteId }
        override suspend fun getProfiles() = profiles
        override suspend fun getProfile(userId: String) = profiles.firstOrNull { it.uid == userId }
        override suspend fun removeCampsite(campsiteId: String) = Unit
        override suspend fun removeProfile(userId: String) = Unit
        override suspend fun removeOwner(userId: String) = 0
    }

    private val ratings = object : AdminRatingRepository {
        var all = listOf(Rating("lake", "jill", 1), Rating("pine", "jane", 5, review = "Spam link here"))
        override suspend fun getRatings() = all
        override suspend fun removeReview(campsiteId: String, userId: String) {
            all = all.map { if (it.campsiteId == campsiteId && it.userId == userId) it.copy(review = null) else it }
        }
        override suspend fun removeRating(campsiteId: String, userId: String) {
            all = all.filterNot { it.campsiteId == campsiteId && it.userId == userId }
        }
    }

    /** List every rating, cancel a removal, then remove one (US 03.09.01). */
    @Test
    fun browseAndRemoveRating() {
        open()
        compose.onNodeWithText("Ratings").performClick()
        waitFor("Ratings and reviews")
        compose.onNodeWithText("Two Jack Lakeside").assertIsDisplayed()
        compose.onNodeWithText("By Jill Poe · Time unknown").assertIsDisplayed()
        compose.onNodeWithText("Pine Ridge").assertIsDisplayed()

        compose.onAllNodesWithText("Remove rating")[0].performClick()
        waitFor("Remove this rating?")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(2, ratings.all.size) }

        compose.onAllNodesWithText("Remove rating")[0].performClick()
        waitFor("Remove this rating?")
        compose.onNodeWithText("Remove").performClick()
        waitFor("Removed Jill Poe's rating of Two Jack Lakeside.")
        compose.runOnIdle { assertEquals(listOf("pine"), ratings.all.map { it.campsiteId }) }
        compose.onNodeWithText("By Jill Poe · Time unknown").assertDoesNotExist()
    }

    /** Remove only a review; the score stays listed (US 03.10.01). */
    @Test
    fun removeReviewKeepsScore() {
        open()
        compose.onNodeWithText("Ratings").performClick()
        waitFor("“Spam link here”")
        compose.onNodeWithText("Remove review").performClick()
        waitFor("Remove this review?")
        compose.onNodeWithText("Remove").performClick()
        waitFor("Removed Jane Doe's review of Pine Ridge.")
        compose.onNodeWithText("“Spam link here”").assertDoesNotExist()
        compose.onNodeWithText("Pine Ridge").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(null, null), ratings.all.map { it.review }) }
    }

    /** Opens the app as an admin, already on S19. */
    private fun open() {
        lateinit var controller: OnboardingController
        compose.runOnUiThread {
            controller = OnboardingController(object : UserRepository {
                override suspend fun initializeUser() = UserProfile("admin", role = "admin")
            })
        }
        val campsites = object : CampsiteRepository {
            override fun observeCampsites() = flowOf(emptyList<Campsite>())
        }
        val details = object : CampsiteDetailsRepository {
            override suspend fun getCampsite(campsiteId: String) = null
            override suspend fun getCampsitePhotos(campsiteId: String, coverPhotoId: String?) = emptyList<Photo>()
        }
        compose.setContent {
            navigation = rememberNavController()
            LegioneventsTheme {
                AppNavigation(controller, navigation, campsites, details = details, admin = admin, adminRatings = ratings)
            }
        }
        waitFor("Explore campsites")
        compose.runOnIdle { navigation.navigate("admin") }
        waitFor("Campsite listings")
    }

    private fun waitFor(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(text)[0].assertIsDisplayed()
    }
}
