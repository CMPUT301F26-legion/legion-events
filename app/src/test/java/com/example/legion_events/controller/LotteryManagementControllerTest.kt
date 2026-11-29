/*
 * LotteryManagementControllerTest.kt
 *
 * Purpose: Unit tests for the owner's Lotteries tab and S16 controllers (US 02.04.06, 02.09.01).
 * Role: Uses fake repositories.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import com.example.legion_events.data.LotteryRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Lottery
import com.example.legion_events.model.LotteryInvitation
import com.example.legion_events.model.WaitlistEntrant
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Tests the owner's Lotteries tab and S16 controllers, and their shared helpers. */
@OptIn(ExperimentalCoroutinesApi::class)
class LotteryManagementControllerTest {
    private val dispatcher = StandardTestDispatcher()
    /** "Today" for every test: 2026-11-04 at midnight UTC. */
    private val today = day("2026-11-04")
    private val campsites = listOf(
        Campsite("c1", "owner", "Lakeside", "Jasper", 4, 6550),
        Campsite("c2", "owner", "Ridge", "Banff", 2, 4000),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Midnight UTC at the start of the given day. */
    private fun day(value: String): Timestamp =
        Timestamp(SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(value)!!)

    /** A lottery whose registration runs between two days. */
    private fun lottery(id: String, opens: String, closes: String, campsiteIds: List<String> = listOf("c1")) = Lottery(
        id = id, ownerId = "owner", campsiteIds = campsiteIds,
        registrationStartAt = day(opens), registrationEndAt = day(closes),
        bookingStartAt = day("2027-06-01"), bookingEndAt = day("2027-07-01"),
        winnerCount = 3, waitlistLimit = 50,
    )

    private fun entry(user: String, status: String, joined: String?) =
        WaitlistEntrant(user, status, joined?.let(::day))

    private fun TestScope.manage(repository: FakeRepository, campsites: suspend () -> List<Campsite> = { this@LotteryManagementControllerTest.campsites }) =
        LotteryManagementController("L1", repository, campsites, { today.toDate() }).also { runCurrent() }

    private fun TestScope.list(repository: FakeRepository) =
        OwnerLotteriesController(repository, { campsites }, { today.toDate() }).also { runCurrent() }

    @Test
    fun titleUsesCampsiteNames() {
        val names = campsites.associate { it.id to it.name }
        assertEquals("Lakeside", lotteryTitle(lottery("a", "2026-12-01", "2026-12-11"), names))
        assertEquals("Lakeside + 1 more", lotteryTitle(lottery("a", "2026-12-01", "2026-12-11", listOf("c1", "c2")), names))
        assertEquals("Lottery", lotteryTitle(lottery("a", "2026-12-01", "2026-12-11"), emptyMap()))
    }

    @Test
    fun waitlistShowsOnlyJoinedEntrantsInJoiningOrder() {
        val rows = waitlistRows(listOf(
            entry("late", "joined", "2026-11-03"),
            entry("gone", "withdrawn", "2026-11-01"),
            entry("early", "joined", "2026-11-02"),
            entry("unknown", "joined", null),
        ), "joined")
        assertEquals(listOf(1, 2, 3), rows.map { it.position })
        assertEquals(listOf(day("2026-11-02"), day("2026-11-03"), null), rows.map { it.joinedAt })
        assertEquals("Entrant 1", rows.first().label)
    }

    @Test
    fun entrantKeepsTheSameLabelInBothLists() {
        val entries = listOf(
            entry("first", "lost", "2026-11-01"),
            entry("second", "won", "2026-11-02"),
            entry("gone", "withdrawn", "2026-11-02"),
            entry("third", "lost", "2026-11-03"),
        )
        assertEquals(listOf("Entrant 2"), waitlistRows(entries, "won").map { it.label })
        assertEquals(listOf("Entrant 1", "Entrant 3"), waitlistRows(entries, "lost").map { it.label })
        assertEquals(listOf(1, 2), waitlistRows(entries, "lost").map { it.position })
    }

    @Test
    fun afterDrawWaitlistShowsNotPickedAndWinnersShowsPicked() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-10-01", "2026-10-10").copy(winnersDrawn = true))
            waitlist = listOf(entry("a", "won", "2026-10-02"), entry("b", "lost", "2026-10-03"), entry("c", "won", "2026-10-04"))
        }
        with(manage(repository).state.value) {
            assertEquals(LotteryBadge.DRAWN, badge)
            assertEquals(listOf("Entrant 1", "Entrant 3"), winners.map { it.label })
            assertEquals(listOf("Entrant 2"), waitlist.map { it.label })
        }
    }

    @Test
    fun beforeDrawThereAreNoWinners() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11"))
            waitlist = listOf(entry("a", "joined", "2026-11-02"))
        }
        with(manage(repository).state.value) {
            assertTrue(winners.isEmpty())
            assertEquals(1, waitlist.size)
        }
    }

    @Test
    fun managementLoadsLotteryAndWaitlist() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11"))
            waitlist = listOf(entry("a", "joined", "2026-11-02"), entry("b", "joined", "2026-11-01"))
        }
        with(manage(repository).state.value) {
            assertFalse(loading)
            assertEquals("Lakeside", title)
            assertEquals(LotteryBadge.UPCOMING, badge)
            assertNull(editBlockedReason)
            assertEquals(2, waitlist.size)
            assertEquals(day("2026-11-01"), waitlist.first().joinedAt)
        }
        assertEquals("L1", repository.waitlistRequestedFor)
    }

    /** An open lottery can still be edited until registration closes (US 02.04.06). */
    @Test
    fun openLotteryCanStillBeEdited() = runTest(dispatcher) {
        val repository = FakeRepository().apply { lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20")) }
        with(manage(repository).state.value) {
            assertEquals(LotteryBadge.OPEN, badge)
            assertNull(editBlockedReason)
        }
    }

    /** Once registration closes the draw starts, so Edit is disabled with a reason. */
    @Test
    fun closedLotteryCannotBeEdited() = runTest(dispatcher) {
        val repository = FakeRepository().apply { lotteries = listOf(lottery("L1", "2026-10-20", "2026-11-04")) }
        assertNotNull(manage(repository).state.value.editBlockedReason)
    }

    @Test
    fun waitlistFailureStillShowsLottery() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11"))
            failWaitlist = true
        }
        with(manage(repository).state.value) {
            assertNull(error)
            assertNotNull(lottery)
            assertNotNull(waitlistError)
        }
    }

    @Test
    fun campsiteFailureFallsBackToGenericTitle() = runTest(dispatcher) {
        val repository = FakeRepository().apply { lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11")) }
        assertEquals("Lottery", manage(repository) { error("offline") }.state.value.title)
    }

    @Test
    fun lotteryFailureShowsRetry() = runTest(dispatcher) {
        val repository = FakeRepository().apply { failLottery = true }
        val controller = manage(repository)
        assertNotNull(controller.state.value.error)
        repository.failLottery = false
        repository.lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11"))
        controller.refresh()
        runCurrent()
        assertNull(controller.state.value.error)
        assertEquals("Lakeside", controller.state.value.title)
    }

    @Test
    fun selectedTabSurvivesRefresh() = runTest(dispatcher) {
        val repository = FakeRepository().apply { lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11")) }
        val controller = manage(repository)
        controller.selectTab(ManagementTab.WINNERS)
        controller.refresh()
        runCurrent()
        assertEquals(ManagementTab.WINNERS, controller.state.value.tab)
    }

    @Test
    fun listOrdersOpenBeforeUpcomingBeforeDrawn() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(
                lottery("drawn", "2026-10-01", "2026-10-10").copy(winnersDrawn = true),
                lottery("upcoming", "2026-12-01", "2026-12-11"),
                lottery("open", "2026-11-01", "2026-11-20"),
            )
        }
        with(list(repository).state.value) {
            assertFalse(loading)
            assertEquals(listOf("open", "upcoming", "drawn"), items.map { it.lottery.id })
            assertEquals(LotteryBadge.DRAWN, items.last().badge)
        }
    }

    @Test
    fun listFailureShowsRetry() = runTest(dispatcher) {
        val repository = FakeRepository().apply { failLottery = true }
        val controller = list(repository)
        assertNotNull(controller.state.value.error)
        repository.failLottery = false
        controller.refresh()
        runCurrent()
        assertNull(controller.state.value.error)
        assertTrue(controller.state.value.items.isEmpty())
    }

    /** In-memory repository for the read paths these screens use. */
    /** The owner can end an open lottery's registration only while it is open. */
    @Test
    fun endRegistrationIsOfferedOnlyWhileOpen() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20"))
        }
        assertTrue(manage(repository).state.value.canEndRegistration)
        repository.lotteries = listOf(lottery("L1", "2026-11-10", "2026-11-20"))
        assertFalse(manage(repository).state.value.canEndRegistration)
        repository.lotteries = listOf(lottery("L1", "2026-10-20", "2026-11-04"))
        assertFalse(manage(repository).state.value.canEndRegistration)
        repository.lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20").copy(winnersDrawn = true))
        assertFalse(manage(repository).state.value.canEndRegistration)
    }

    /** Cancel keeps registration open; nothing is saved. */
    @Test
    fun cancelKeepsRegistrationOpen() = runTest(dispatcher) {
        val repository = FakeRepository().apply { lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20")) }
        val controller = manage(repository)
        controller.requestEndRegistration()
        assertTrue(controller.state.value.confirmingEnd)
        controller.cancelEndRegistration()
        runCurrent()
        assertFalse(controller.state.value.confirmingEnd)
        assertTrue(repository.ended.isEmpty())
    }

    /** Confirming ends registration, reloads, and reloads again once the draw has had time to run. */
    @Test
    fun confirmEndsRegistrationAndReloadsForTheDraw() = runTest(dispatcher) {
        val repository = FakeRepository().apply { lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20")) }
        val controller = manage(repository)
        val loadsBefore = repository.loads
        controller.requestEndRegistration()
        controller.confirmEndRegistration()
        runCurrent()
        assertEquals(listOf("L1"), repository.ended)
        assertFalse(controller.state.value.confirmingEnd)
        assertFalse(controller.state.value.canEndRegistration)
        assertEquals(loadsBefore + 1, repository.loads)
        advanceTimeBy(DRAW_RELOAD_DELAY_MS + 1)
        runCurrent()
        assertEquals(loadsBefore + 2, repository.loads)
    }

    /** A failed save explains itself and keeps registration open. */
    @Test
    fun failedEndShowsError() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20"))
            failEnd = true
        }
        val controller = manage(repository)
        controller.requestEndRegistration()
        controller.confirmEndRegistration()
        runCurrent()
        assertEquals("Could not end registration. Check your connection and retry.", controller.state.value.endError)
        assertTrue(controller.state.value.canEndRegistration)
        assertFalse(controller.state.value.ending)
    }

    private class FakeRepository : LotteryRepository {
        var lotteries: List<Lottery> = emptyList()
        var waitlist: List<WaitlistEntrant> = emptyList()
        var failLottery = false
        var failWaitlist = false
        var waitlistRequestedFor: String? = null
        var failEnd = false
        /** Lotteries whose registration [endRegistrationNow] ended. */
        val ended = mutableListOf<String>()
        /** How many times [getLottery] was called. */
        var loads = 0

        override suspend fun createLottery(lottery: Lottery) = error("unused")
        override suspend fun updateLottery(lottery: Lottery) = error("unused")

        override suspend fun getLottery(id: String): Lottery {
            loads++
            if (failLottery) error("offline")
            return lotteries.first { it.id == id }
        }

        override suspend fun getMyLotteries(): List<Lottery> {
            if (failLottery) error("offline")
            return lotteries
        }

        override suspend fun getWaitlist(lotteryId: String): List<WaitlistEntrant> {
            waitlistRequestedFor = lotteryId
            if (failWaitlist) error("offline")
            return waitlist
        }

        override suspend fun endRegistrationNow(lotteryId: String) {
            if (failEnd) error("offline")
            ended += lotteryId
            lotteries = lotteries.map { if (it.id == lotteryId) it.copy(registrationEndAt = Timestamp(0, 0)) else it }
        }

        var shared: List<Lottery> = emptyList()
        var invitations: List<LotteryInvitation> = emptyList()
        var failAnswer = false
        /** Answered invitations as "lotteryId/campsiteId". */
        val accepted = mutableListOf<String>()
        val declined = mutableListOf<String>()

        override suspend fun getSharedLotteries() = shared
        override suspend fun getInvitations() = invitations
        override suspend fun acceptInvitation(lotteryId: String, campsiteId: String) {
            if (failAnswer) error("closed")
            accepted += "$lotteryId/$campsiteId"
            invitations = invitations.filterNot { it.lottery.id == lotteryId && it.campsiteId == campsiteId }
        }
        override suspend fun declineInvitation(lotteryId: String, campsiteId: String) {
            declined += "$lotteryId/$campsiteId"
            invitations = invitations.filterNot { it.lottery.id == lotteryId && it.campsiteId == campsiteId }
        }
    }

    @Test
    fun coOwnerSeesASharedLotteryButOnlyTheHostCanEditOrEndRegistration() = runTest(dispatcher) {
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-11-01", "2026-11-20").copy(ownerId = "host", ownerIds = listOf("host", "owner")))
        }
        val coOwner = LotteryManagementController("L1", repository, { campsites }, { today.toDate() }, userId = "owner")
        runCurrent()
        assertEquals("Another owner hosts this shared lottery, so only they can edit it.", coOwner.state.value.editBlockedReason)
        assertFalse(coOwner.state.value.canEndRegistration)
        val host = LotteryManagementController("L1", repository, { campsites }, { today.toDate() }, userId = "host")
        runCurrent()
        assertNull(host.state.value.editBlockedReason)
        assertTrue(host.state.value.canEndRegistration)
    }

    @Test
    fun ownerListShowsSharedLotteriesAndAnswersInvitations() = runTest(dispatcher) {
        val inviting = lottery("I1", "2026-12-01", "2026-12-11").copy(ownerId = "host", invitedCampsiteIds = listOf("c1", "c2"))
        val repository = FakeRepository().apply {
            lotteries = listOf(lottery("L1", "2026-12-01", "2026-12-11"))
            shared = listOf(lottery("S1", "2026-12-01", "2026-12-11").copy(ownerId = "host", ownerIds = listOf("host", "owner")))
            invitations = listOf(LotteryInvitation(inviting, "c1", "Lakeside"), LotteryInvitation(inviting, "c2", "Ridge"))
        }
        val controller = list(repository)
        assertEquals(mapOf("L1" to false, "S1" to true), controller.state.value.items.associate { it.lottery.id to it.shared })
        assertEquals(listOf(true, true), controller.state.value.invitations.map { it.canAccept })
        controller.accept(controller.state.value.invitations.first { it.invitation.campsiteId == "c1" })
        runCurrent()
        controller.decline(controller.state.value.invitations.single())
        runCurrent()
        assertEquals(listOf("I1/c1"), repository.accepted)
        assertEquals(listOf("I1/c2"), repository.declined)
        assertTrue(controller.state.value.invitations.isEmpty())
    }

    @Test
    fun closedInvitationCannotBeAcceptedAndAFailedAnswerIsExplained() = runTest(dispatcher) {
        val joined = lottery("I1", "2026-11-01", "2026-12-11").copy(ownerId = "host", entrantCount = 2, invitedCampsiteIds = listOf("c1"))
        val repository = FakeRepository().apply {
            invitations = listOf(LotteryInvitation(joined, "c1", "Lakeside"))
            failAnswer = true
        }
        val controller = list(repository)
        val item = controller.state.value.invitations.single()
        assertFalse(item.canAccept)
        controller.accept(item)
        runCurrent()
        assertNotNull(controller.state.value.invitationError)
        assertNull(controller.state.value.answering)
    }
}
