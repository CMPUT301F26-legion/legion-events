/*
 * Lottery.kt
 *
 * Purpose: A lottery stored at `lotteries/{id}`, possibly offering several owners' campsites.
 * Role: Model in MVC; shared by owner lottery screens, waitlists, and the draw worker.
 * Outstanding issues: None.
 */
package com.example.legion_events.model

import com.google.firebase.Timestamp

/** Largest waitlist the Firestore rules accept; also used when the owner sets no limit (US 02.04.07). */
const val MAX_WAITLIST_LIMIT = 100

/** Most campsites one lottery can offer; the Firestore rules check at most this many owners. */
const val MAX_LOTTERY_CAMPSITES = 8

/**
 * An owner's lottery for one or more campsites, stored at `lotteries/{id}`.
 * Field names match the deployed Firestore security rules exactly.
 * @property id Firestore document ID.
 * @property ownerId ID of the user who created this lottery.
 * @property campsiteIds Campsites offered in this lottery, 1 to [MAX_LOTTERY_CAMPSITES] (US 02.04.01, 02.04.02).
 * @property registrationStartAt When entrants can start joining the waitlist (US 02.04.03).
 * @property registrationEndAt When joining closes and the draw can run (US 02.04.03).
 * @property bookingStartAt When winners can start booking; not before [registrationEndAt] (US 02.04.04).
 * @property bookingEndAt When booking closes (US 02.04.04).
 * @property winnerCount How many entrants are drawn, at most [waitlistLimit] (US 02.04.05).
 * @property waitlistLimit Maximum waitlist size, 1 to [MAX_WAITLIST_LIMIT] (US 02.04.07).
 * @property entrantCount Entrants currently on the waitlist; maintained by joining and leaving.
 * @property status `open` until the draw changes it.
 * @property winnersDrawn Whether winners have been drawn; set once so the draw never runs twice.
 * @property ownerIds The host plus the owner of every campsite in [campsiteIds] (US 02.04.08).
 *   Lotteries saved before shared lotteries existed have only [ownerId].
 * @property invitedCampsiteIds Other owners' campsites the host invited that are not accepted yet (US 02.04.08).
 */
data class Lottery(
    val id: String,
    val ownerId: String,
    val campsiteIds: List<String>,
    val registrationStartAt: Timestamp,
    val registrationEndAt: Timestamp,
    val bookingStartAt: Timestamp,
    val bookingEndAt: Timestamp,
    val winnerCount: Int,
    val waitlistLimit: Int = MAX_WAITLIST_LIMIT,
    val entrantCount: Int = 0,
    val status: String = "open",
    val winnersDrawn: Boolean = false,
    val ownerIds: List<String> = listOf(ownerId),
    val invitedCampsiteIds: List<String> = emptyList(),
) {
    /** Whether [userId] created this lottery and therefore edits, closes, and draws it. */
    fun isHost(userId: String): Boolean = ownerId == userId

    /** Whether [userId] offers a campsite in this lottery as its host or an accepted co-owner. */
    fun isOwner(userId: String): Boolean = userId in ownerIds
}

/**
 * A host's invitation to offer one of the signed-in owner's campsites in their lottery (US 02.04.08).
 * @property lottery The inviting lottery.
 * @property campsiteId The invited campsite, owned by the signed-in user.
 * @property campsiteName The invited campsite's name, for display.
 */
data class LotteryInvitation(val lottery: Lottery, val campsiteId: String, val campsiteName: String) {
    /** Whether the rules still allow accepting: open, not drawn, nobody joined, and registration not closed. */
    fun canAccept(at: Timestamp): Boolean = lottery.status == "open" && !lottery.winnersDrawn &&
        lottery.entrantCount == 0 && at < lottery.registrationEndAt
}
