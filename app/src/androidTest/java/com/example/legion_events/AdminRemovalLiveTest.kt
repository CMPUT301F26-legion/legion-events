/*
 * AdminRemovalLiveTest.kt
 *
 * Purpose: Intent tests for admin removals seen from another device (US 03.02.01, 03.07.01, 03.05.01):
 *   the removed user is blocked without a restart, and a removed owner's campsites leave search at once.
 * Role: Runs two copies of the real router side by side, an admin and an entrant, sharing one
 *   in-memory "database" that stands in for Firestore. No Firebase data changes.
 * Outstanding issues: None.
 */
package com.example.legion_events

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.data.AdminRepository
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.data.ModeratedCampsite
import com.example.legion_events.data.UserRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.UserProfile
import com.example.legion_events.ui.theme.LegioneventsTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

class AdminRemovalLiveTest {
    @get:Rule val compose = createComposeRule()

    private val pine = Campsite("pine", "jane", "Pine Ridge", "Jasper", 4, 2900)
    private val spruce = Campsite("spruce", "sam", "Spruce Creek", "Banff", 6, 3800)

    /** The shared data both devices read, like Firestore. */
    private val profiles = MutableStateFlow(listOf(
        UserProfile("jane", name = "Jane Owner"),
        UserProfile("tess", name = "Tess Target"),
        UserProfile("admin", name = "Admin Ann", role = "admin"),
    ))
    private val campsites = MutableStateFlow(listOf(ModeratedCampsite(pine, true), ModeratedCampsite(spruce, true)))

    private val admin = object : AdminRepository {
        override suspend fun getCampsites() = campsites.value
        override suspend fun getCampsite(campsiteId: String) = campsites.value.firstOrNull { it.campsite.id == campsiteId }
        override suspend fun getProfiles() = profiles.value
        override suspend fun getProfile(userId: String) = profiles.value.firstOrNull { it.uid == userId }
        override suspend fun removeCampsite(campsiteId: String) {
            campsites.value = campsites.value.map { if (it.campsite.id == campsiteId) it.copy(active = false) else it }
        }
        override suspend fun removeProfile(userId: String) {
            profiles.value = profiles.value.map { if (it.uid == userId) it.copy(disabled = true) else it }
        }
        override suspend fun removeOwner(userId: String): Int {
            val owned = campsites.value.filter { it.active && it.campsite.ownerId == userId }
            removeProfile(userId)
            owned.forEach { removeCampsite(it.campsite.id) }
            return owned.size
        }
    }

    /** Admin removes Tess's profile; Tess's open app shows Account disabled without restarting. */
    @Test fun removedUserIsBlockedRightAwayOnTheirOpenApp() {
        open()
        targetScroll(hasText("Pine Ridge"))
        adminScroll(hasText("Remove profile")).performClick()
        waitFor("Remove Tess Target?")
        compose.onNodeWithText("Remove").performClick()
        waitFor("Removed Tess Target.")
        waitFor("Account disabled")
        compose.onAllNodes(hasText("Explore campsites") and hasAnyAncestor(hasTestTag("target"))).assertCountEquals(0)
    }

    /** Admin removes owner Jane; her campsite leaves Tess's open search, and Tess stays signed in. */
    @Test fun removedOwnersCampsitesLeaveOpenSearchRightAway() {
        open()
        targetScroll(hasText("Pine Ridge"))
        adminScroll(hasText("Remove owner")).performClick()
        waitFor("Remove Jane Owner as an owner?")
        compose.onNodeWithText("Remove").performClick()
        waitFor("Removed Jane Owner and 1 campsite.")
        targetScroll(hasText("Spruce Creek"))
        assertThrows(AssertionError::class.java) { targetScroll(hasText("Pine Ridge")) }
        compose.onNodeWithText("Account disabled").assertDoesNotExist()
    }

    /** Starts the admin on S19 Profiles (left) and Tess on Explore (right). */
    private fun open() {
        lateinit var adminLogin: OnboardingController
        lateinit var tessLogin: OnboardingController
        lateinit var adminNav: NavHostController
        compose.runOnUiThread {
            adminLogin = OnboardingController(object : UserRepository {
                override suspend fun initializeUser() = UserProfile("admin", name = "Admin Ann", role = "admin")
            })
            tessLogin = OnboardingController(object : UserRepository {
                override suspend fun initializeUser() = profiles.value.first { it.uid == "tess" }
                override fun observeDisabled() = profiles.map { list -> list.first { it.uid == "tess" }.disabled }
            })
        }
        val nothing = object : CampsiteRepository { override fun observeCampsites() = flowOf(emptyList<Campsite>()) }
        val search = object : CampsiteRepository {
            override fun observeCampsites() = campsites.map { list -> list.filter { it.active }.map { it.campsite } }
        }
        compose.setContent {
            adminNav = rememberNavController()
            val tessNav = rememberNavController()
            LegioneventsTheme {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).testTag("admin")) { AppNavigation(adminLogin, adminNav, nothing, admin = admin) }
                    Box(Modifier.weight(1f).testTag("target")) { AppNavigation(tessLogin, tessNav, search, admin = admin) }
                }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Explore campsites").fetchSemanticsNodes().size == 2 }
        compose.runOnIdle { adminNav.navigate("admin") }
        waitFor("Campsite listings")
        compose.onNodeWithText("Profiles").performClick()
        waitFor("Tess Target")
    }

    /**
     * Scrolls the admin's Profiles list to a node first: in a half-width pane the cards are tall, so a
     * button can sit under the bottom bar, where a tap would miss it.
     */
    private fun adminScroll(matcher: SemanticsMatcher) =
        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("admin"))).performScrollToNode(matcher)
            .let { compose.onNode(matcher and hasAnyAncestor(hasTestTag("admin"))) }

    /** Scrolls Tess's search list to a node, failing if the list does not contain it. */
    private fun targetScroll(matcher: SemanticsMatcher) {
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("target"))).performScrollToNode(matcher)
    }

    private fun waitFor(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
}
