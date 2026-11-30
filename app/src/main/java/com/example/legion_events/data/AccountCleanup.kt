/*
 * AccountCleanup.kt
 *
 * Purpose: Before a profile is deleted (US 01.08.01), withdraws the user from open waiting lists, declines
 *   unanswered lottery wins so the next entrant can be offered the place, and requests cancellation of
 *   upcoming stays so their nights are released.
 * Role: Data-layer coordinator in MVC; reuses the existing repositories, so every step is the same
 *   rule-checked write as the matching button in the app.
 * Outstanding issues: Entries in lotteries whose registration already closed cannot be withdrawn (the rules
 *   forbid it); if such a lottery later picks this user, the offer simply expires. Past stays, ratings,
 *   and messages are kept as history.
 */
package com.example.legion_events.data

import com.example.legion_events.model.BookingOffer
import com.example.legion_events.model.WaitlistEntrant
import com.google.firebase.Timestamp

/**
 * Releases what a departing user still holds.
 * @property waitlists Lists and leaves the user's waiting-list entries.
 * @property offers Lists and declines the user's lottery offers.
 * @property reservations Lists the user's bookings and requests their cancellation.
 * @property now Clock used for deadlines, injectable in tests.
 */
class AccountCleanup(
    private val waitlists: WaitlistRepository,
    private val offers: OfferRepository,
    private val reservations: ReservationRepository,
    private val now: () -> Timestamp = { Timestamp.now() },
) {
    /**
     * Runs every step. A failure stops here so the profile is not deleted half-cleaned; running again
     * is safe because finished steps are skipped.
     */
    suspend fun run() {
        val at = now()
        waitlists.getMyEntries()
            .filter { it.status == WaitlistEntrant.STATUS_JOINED && it.lottery.status == "open"
                && !it.lottery.winnersDrawn && at < it.lottery.registrationEndAt }
            .forEach { waitlists.leave(it.lottery.id) }
        offers.getOffersForCurrentUser()
            .filter { it.status == BookingOffer.STATUS_OPEN && (it.expiresAt == null || at < it.expiresAt) }
            .forEach { offers.declineOffer(it.id) }
        reservations.getMyReservations().map { it.reservation }
            .filter { it.canRequestCancellation(at) }
            .forEach { reservations.requestCancellation(it.id) }
    }
}
