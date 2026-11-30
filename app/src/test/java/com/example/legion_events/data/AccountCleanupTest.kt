/*
 * AccountCleanupTest.kt
 *
 * Purpose: Verify what is released before a profile is deleted (US 01.08.01).
 * Role: Local JVM tests with in-memory repositories; no Firebase connection.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.BookingOffer
import com.example.legion_events.model.Lottery
import com.example.legion_events.model.Reservation
import com.example.legion_events.model.WaitlistEntrant
import com.google.firebase.Timestamp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Only what the user can still release is touched, and a failure stops before anything else. */
class AccountCleanupTest {
    private val now = Timestamp(1_000_000, 0)
    private fun at(seconds: Long) = Timestamp(1_000_000 + seconds, 0)

    private fun lottery(id: String, registrationEnd: Long, drawn: Boolean = false) =
        Lottery(id, "owner", listOf("site"), at(-100), at(registrationEnd), at(200), at(300), 1, winnersDrawn = drawn)

    private fun stay(id: String, end: Long, status: String = Reservation.STATUS_CONFIRMED, requested: Boolean = false) =
        ReservationEntry(Reservation(id, "lot", "offer", "site", "me", "owner", at(end - 50), at(end), 2, 5000, true,
            status, cancellationRequested = requested))

    @Test fun releasesOpenEntriesUnansweredOffersAndUpcomingStaysOnly() = runTest {
        val waitlists = FakeWaitlists(listOf(
            LotteryEntry(lottery("open", 50), WaitlistEntrant.STATUS_JOINED),
            LotteryEntry(lottery("closed", -10), WaitlistEntrant.STATUS_JOINED),
            LotteryEntry(lottery("drawn", 50, drawn = true), WaitlistEntrant.STATUS_JOINED),
            LotteryEntry(lottery("left", 50), WaitlistEntrant.STATUS_WITHDRAWN),
        ))
        val offers = FakeOffers(listOf(
            BookingOffer("waiting", "lot", "me", expiresAt = at(60)),
            BookingOffer("late", "lot", "me", expiresAt = at(-5)),
            BookingOffer("used", "lot", "me", BookingOffer.STATUS_USED),
        ))
        val reservations = FakeReservations(listOf(
            stay("upcoming", end = 500),
            stay("past", end = -10),
            stay("already", end = 500, requested = true),
            stay("rejected", end = 500, status = Reservation.STATUS_REJECTED),
        ))

        AccountCleanup(waitlists, offers, reservations) { now }.run()

        assertEquals(listOf("open"), waitlists.left)
        assertEquals(listOf("waiting"), offers.declined)
        assertEquals(listOf("upcoming"), reservations.cancelled)
    }

    @Test fun aFailedStepStopsBeforeLaterOnes() = runTest {
        val waitlists = FakeWaitlists(listOf(LotteryEntry(lottery("open", 50), WaitlistEntrant.STATUS_JOINED)), fail = true)
        val offers = FakeOffers(listOf(BookingOffer("waiting", "lot", "me")))
        val reservations = FakeReservations(listOf(stay("upcoming", end = 500)))

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { AccountCleanup(waitlists, offers, reservations) { now }.run() }
        }
        assertEquals(emptyList<String>(), offers.declined)
        assertEquals(emptyList<String>(), reservations.cancelled)
    }

    private class FakeWaitlists(val entries: List<LotteryEntry>, val fail: Boolean = false) : WaitlistRepository {
        val left = mutableListOf<String>()
        override suspend fun getLotteriesForCampsite(campsiteId: String) = error("Unused")
        override suspend fun getMyEntries() = entries
        override suspend fun join(lotteryId: String) = error("Unused")
        override suspend fun leave(lotteryId: String) { check(!fail) { "Offline" }; left += lotteryId }
    }

    private class FakeOffers(val offers: List<BookingOffer>) : OfferRepository {
        val declined = mutableListOf<String>()
        override suspend fun getOffer(offerId: String) = error("Unused")
        override suspend fun getOffersForCurrentUser() = offers
        override suspend fun declineOffer(offerId: String): BookingOffer {
            declined += offerId
            return offers.first { it.id == offerId }.copy(status = BookingOffer.STATUS_DECLINED)
        }
    }

    private class FakeReservations(val entries: List<ReservationEntry>) : ReservationRepository {
        val cancelled = mutableListOf<String>()
        override suspend fun getMyReservations() = entries
        override suspend fun getReservation(reservationId: String) = error("Unused")
        override suspend fun requestCancellation(reservationId: String): ReservationEntry {
            cancelled += reservationId
            return entries.first { it.reservation.id == reservationId }
        }
    }
}
