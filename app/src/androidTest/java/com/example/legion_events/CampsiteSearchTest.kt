/*
 * CampsiteSearchTest.kt
 *
 * Purpose: Intent tests for S02/S03 campsite search and filters (US 01.01.01, 01.01.03, 01.01.04).
 * Role: Drives HomeScreen with fake listings.
 * Outstanding issues: None.
 */
package com.example.legion_events

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.data.CampsiteRepository
import com.example.legion_events.data.UserRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.UserProfile
import com.example.legion_events.ui.theme.LegioneventsTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test

class CampsiteSearchTest {
    @get:Rule val compose = createComposeRule()
    private val campsites = object : CampsiteRepository {
        override fun observeCampsites() = flowOf(listOf(
            Campsite("pine", "alice", "Pine Ridge", "Banff", 6, 15_000),
            Campsite("spruce", "bob", "Spruce Creek", "Jasper", 2, 6500),
        ))
    }

    @Test fun searchByAreaAndClearRestoresTheListings() {
        openSearch()
        compose.onNodeWithText("Search campsites").performTextInput("Jasper")
        compose.onNodeWithText("Search campsites").performImeAction()
        compose.onNodeWithText("Spruce Creek").assertIsDisplayed()
        compose.onNodeWithText("Pine Ridge").assertDoesNotExist()
        compose.onNodeWithText("Search campsites").performTextClearance()
        // Clearing refocuses the field, so the keyboard can push the first listing out of the
        // LazyColumn's viewport on small screens. Scroll the list itself, since an off-screen
        // lazy item is not composed and cannot be found by performScrollTo().
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Pine Ridge"))
        compose.onNodeWithText("Pine Ridge").assertIsDisplayed()
    }

    @Test fun guestAndBudgetFiltersChangeTheResults() {
        openSearch()
        compose.onNodeWithText("4+ guests").performClick()
        compose.onNodeWithText("Pine Ridge").assertIsDisplayed()
        compose.onNodeWithText("Spruce Creek").assertDoesNotExist()
        compose.onNodeWithText("$100 or less").performClick()
        compose.onNodeWithText("Spruce Creek").assertIsDisplayed()
        compose.onNodeWithText("Pine Ridge").assertDoesNotExist()
        compose.onNodeWithText("All sites").performClick()
        compose.onNodeWithText("Pine Ridge").assertIsDisplayed()
    }

    /** Location and group size filter the listings (US 01.01.02). */
    @Test fun locationAndGuestFieldsFilterListings() {
        openSearch()
        compose.onNodeWithText("Available at").assertIsDisplayed()
        compose.onNodeWithText("Location").performTextInput("jasper")
        // Results sit below the filters; on short screens they start off screen.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Spruce Creek"))
        compose.onNodeWithText("Spruce Creek").assertIsDisplayed()
        compose.onNodeWithText("Pine Ridge").assertDoesNotExist()
        compose.onNodeWithText("Location").performTextClearance()
        compose.onNodeWithText("Guests").performTextInput("6")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Pine Ridge"))
        compose.onNodeWithText("Pine Ridge").assertIsDisplayed()
        compose.onNodeWithText("Spruce Creek").assertDoesNotExist()
        compose.onNodeWithText("Guests").performTextClearance()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Spruce Creek"))
        compose.onNodeWithText("Spruce Creek").assertIsDisplayed()
    }

    private fun openSearch() {
        lateinit var onboarding: OnboardingController
        compose.runOnUiThread {
            onboarding = OnboardingController(object : UserRepository {
                override suspend fun initializeUser() = UserProfile("alice")
            })
        }
        compose.setContent { LegioneventsTheme { AppNavigation(onboarding, campsites = campsites) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Pine Ridge").fetchSemanticsNodes().isNotEmpty() }
    }
}
