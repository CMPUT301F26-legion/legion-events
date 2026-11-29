/*
 * FirebaseLotteryRepository.kt
 *
 * Purpose: Firestore implementation of LotteryRepository for `lotteries/{id}` and its waiting list.
 * Role: Data layer in MVC; used by the owner lottery controllers.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.Lottery
import com.example.legion_events.model.LotteryInvitation
import com.example.legion_events.model.MAX_WAITLIST_LIMIT
import com.example.legion_events.model.WaitlistEntrant
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Reads and writes lotteries at `lotteries/{id}`, using exactly the fields the security rules allow.
 * @property auth Identifies the signed-in owner.
 * @property firestore The app's Firestore database.
 */
class FirebaseLotteryRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : LotteryRepository {
    /** The lotteries collection. */
    private val lotteries: CollectionReference get() = firestore.collection("lotteries")

    /**
     * Saves a new open lottery owned by the signed-in user.
     * The passed ownerId, ownerIds, entrantCount, status, and winnersDrawn are ignored; the rules require
     * their starting values. Other owners' campsites must be in [Lottery.invitedCampsiteIds] until they accept.
     */
    override suspend fun createLottery(lottery: Lottery): String {
        val ownerId = checkNotNull(auth.currentUser) { "No user is signed in." }.uid
        val document = lotteries.document()
        document.set(
            lottery.editableFields() + mapOf(
                "ownerId" to ownerId,
                "ownerIds" to listOf(ownerId),
                "entrantCount" to 0,
                "status" to "open",
                "winnersDrawn" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        return document.id
    }

    /**
     * Updates only host-editable fields; the rules allow this until registration closes.
     * `ownerIds` is left unchanged, so accepted co-owner campsites must stay in [Lottery.campsiteIds].
     */
    override suspend fun updateLottery(lottery: Lottery) {
        lotteries.document(lottery.id).update(lottery.editableFields()).await()
    }

    override suspend fun getLottery(id: String): Lottery {
        val document = lotteries.document(id).get().await()
        check(document.exists()) { "This lottery no longer exists." }
        return document.toLottery()
    }

    override suspend fun getMyLotteries(): List<Lottery> {
        val ownerId = checkNotNull(auth.currentUser) { "No user is signed in." }.uid
        return lotteries.whereEqualTo("ownerId", ownerId).get().await().documents.map { it.toLottery() }
    }

    /** Lotteries whose `ownerIds` include the user; legacy lotteries never list co-owners. */
    override suspend fun getSharedLotteries(): List<Lottery> {
        val uid = checkNotNull(auth.currentUser) { "No user is signed in." }.uid
        return lotteries.whereArrayContains("ownerIds", uid).get().await().documents
            .mapNotNull { runCatching { it.toLottery() }.getOrNull() }.filter { it.ownerId != uid }
    }

    /** Finds the user's campsites, then lotteries inviting any of them, 30 IDs per query (the Firestore limit). */
    override suspend fun getInvitations(): List<LotteryInvitation> {
        val uid = checkNotNull(auth.currentUser) { "No user is signed in." }.uid
        val names = firestore.collection("campsites").whereEqualTo("ownerId", uid).get().await().documents
            .associate { it.id to it.getString("name").orEmpty() }
        return names.keys.chunked(30).flatMap { ids ->
            lotteries.whereArrayContainsAny("invitedCampsiteIds", ids).get().await().documents
        }.distinctBy { it.id }.mapNotNull { runCatching { it.toLottery() }.getOrNull() }
            .flatMap { lottery ->
                lottery.invitedCampsiteIds.filter { it in names }.map { LotteryInvitation(lottery, it, names.getValue(it)) }
            }
    }

    /** Appends the campsite in a transaction, so a concurrent host edit or acceptance is never overwritten. */
    override suspend fun acceptInvitation(lotteryId: String, campsiteId: String) {
        val uid = checkNotNull(auth.currentUser) { "No user is signed in." }.uid
        val reference = lotteries.document(lotteryId)
        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            check(snapshot.exists()) { "This lottery no longer exists." }
            val lottery = snapshot.toLottery()
            check(campsiteId in lottery.invitedCampsiteIds) { "This invitation is no longer open." }
            check(!lottery.winnersDrawn && lottery.entrantCount == 0) {
                "Entrants have already joined, so this lottery can no longer add campsites."
            }
            transaction.update(reference, mapOf(
                "campsiteIds" to lottery.campsiteIds + campsiteId,
                "invitedCampsiteIds" to lottery.invitedCampsiteIds - campsiteId,
                "ownerIds" to (lottery.ownerIds + uid).distinct(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ))
        }.await()
    }

    override suspend fun declineInvitation(lotteryId: String, campsiteId: String) {
        val reference = lotteries.document(lotteryId)
        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            check(snapshot.exists()) { "This lottery no longer exists." }
            val invited = snapshot.toLottery().invitedCampsiteIds
            check(campsiteId in invited) { "This invitation is no longer open." }
            transaction.update(reference, mapOf(
                "invitedCampsiteIds" to invited - campsiteId,
                "updatedAt" to FieldValue.serverTimestamp(),
            ))
        }.await()
    }

    /** The equality filter on `lotteryId` lets the rules confirm the caller owns that lottery. */
    override suspend fun getWaitlist(lotteryId: String): List<WaitlistEntrant> =
        firestore.collection("waitlist").whereEqualTo("lotteryId", lotteryId).get().await().documents.map { document ->
            WaitlistEntrant(
                userId = document.getString("userId").orEmpty(),
                status = document.getString("status").orEmpty(),
                joinedAt = document.getTimestamp("joinedAt"),
            )
        }

    override suspend fun endRegistrationNow(lotteryId: String) {
        // Both fields take the server's time, which the rules compare with request.time.
        lotteries.document(lotteryId).update(
            mapOf("registrationEndAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()),
        ).await()
    }

    /** Fields the host may set when creating or editing (US 02.04.01–02.04.08). */
    private fun Lottery.editableFields(): Map<String, Any> = mapOf(
        "campsiteIds" to campsiteIds,
        "registrationStartAt" to registrationStartAt,
        "registrationEndAt" to registrationEndAt,
        "bookingStartAt" to bookingStartAt,
        "bookingEndAt" to bookingEndAt,
        "winnerCount" to winnerCount,
        "waitlistLimit" to waitlistLimit,
        "invitedCampsiteIds" to invitedCampsiteIds,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    /** Shared repository access. */
    companion object {
        /** Repository using the app's default Firebase configuration. */
        val instance: FirebaseLotteryRepository by lazy {
            FirebaseLotteryRepository(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance())
        }
    }
}

/**
 * Reads a lottery document into a [Lottery]. Other features reading lotteries can reuse this.
 * @throws IllegalArgumentException If a required timestamp or count is missing.
 */
fun DocumentSnapshot.toLottery(): Lottery {
    val ownerId = getString("ownerId").orEmpty()
    return Lottery(
        id = id,
        ownerId = ownerId,
        campsiteIds = (get("campsiteIds") as? List<*>)?.filterIsInstance<String>().orEmpty(),
        registrationStartAt = requireNotNull(getTimestamp("registrationStartAt")),
        registrationEndAt = requireNotNull(getTimestamp("registrationEndAt")),
        bookingStartAt = requireNotNull(getTimestamp("bookingStartAt")),
        bookingEndAt = requireNotNull(getTimestamp("bookingEndAt")),
        winnerCount = requireNotNull(getLong("winnerCount")).toInt(),
        waitlistLimit = getLong("waitlistLimit")?.toInt() ?: MAX_WAITLIST_LIMIT,
        entrantCount = getLong("entrantCount")?.toInt() ?: 0,
        status = getString("status") ?: "open",
        winnersDrawn = getBoolean("winnersDrawn") ?: false,
        ownerIds = (get("ownerIds") as? List<*>)?.filterIsInstance<String>() ?: listOf(ownerId),
        invitedCampsiteIds = (get("invitedCampsiteIds") as? List<*>)?.filterIsInstance<String>().orEmpty(),
    )
}
