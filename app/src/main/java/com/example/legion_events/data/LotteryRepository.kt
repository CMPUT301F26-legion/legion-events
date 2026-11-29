/*
 * LotteryRepository.kt
 *
 * Purpose: Contract for creating, editing, and reading lotteries and their waiting lists (US 02.04.01 to 02.04.08, 02.09.01).
 * Role: Data layer in MVC; FirebaseLotteryRepository implements it.
 * Outstanding issues: None.
 */
package com.example.legion_events.data


import com.example.legion_events.model.Lottery
import com.example.legion_events.model.LotteryInvitation
import com.example.legion_events.model.WaitlistEntrant

/** Gives lottery controllers access to lotteries without depending on Firebase. */
interface LotteryRepository {
    /**
     * Saves a new lottery.
     * @param lottery The lottery to save; its id is ignored.
     * @return The new document ID.
     */
    suspend fun createLottery(lottery: Lottery): String

    /**
     * Replaces the editable fields of an existing lottery (US 02.04.06).
     * @param lottery The lottery with its existing id.
     */
    suspend fun updateLottery(lottery: Lottery)

    /**
     * Reads one lottery.
     * @param id The lottery document ID.
     * @throws IllegalStateException If the lottery does not exist.
     */
    suspend fun getLottery(id: String): Lottery

    /**
     * Reads every lottery the signed-in user created, for the owner's Lotteries tab.
     * @return The user's lotteries.
     */
    suspend fun getMyLotteries(): List<Lottery>

    /**
     * Reads every waitlist entry of one lottery, including withdrawn ones (US 02.09.01).
     * Only the lottery's owner may read them.
     * @param lotteryId The lottery document ID.
     * @return The entries in no particular order.
     */
    suspend fun getWaitlist(lotteryId: String): List<WaitlistEntrant>

    /**
     * Ends an open lottery's registration now, so the draw can start (US 02.04.06, 02.05.01).
     * Only the owner may do this, and only while registration is open.
     * @param lotteryId The lottery document ID.
     */
    suspend fun endRegistrationNow(lotteryId: String) {
        throw UnsupportedOperationException("Ending registration early is not supported here.")
    }

    /**
     * Reads lotteries hosted by other owners that offer one of the signed-in user's campsites (US 02.04.08).
     * @return Lotteries whose `ownerIds` include the user but whose host is someone else.
     */
    suspend fun getSharedLotteries(): List<Lottery> = emptyList()

    /**
     * Reads pending invitations to add the signed-in user's campsites to other owners' lotteries (US 02.04.08).
     * @return One entry per invited campsite, including lotteries that can no longer accept it.
     */
    suspend fun getInvitations(): List<LotteryInvitation> = emptyList()

    /**
     * Accepts an invitation: the campsite joins the lottery and the user becomes one of its owners.
     * The rules allow this only before entrants join and before registration closes.
     * @param lotteryId The inviting lottery.
     * @param campsiteId The user's invited campsite.
     */
    suspend fun acceptInvitation(lotteryId: String, campsiteId: String) {
        throw UnsupportedOperationException("Shared lotteries are not supported here.")
    }

    /**
     * Declines an invitation, removing only the user's campsite from the lottery's invitations.
     * @param lotteryId The inviting lottery.
     * @param campsiteId The user's invited campsite.
     */
    suspend fun declineInvitation(lotteryId: String, campsiteId: String) {
        throw UnsupportedOperationException("Shared lotteries are not supported here.")
    }
}
