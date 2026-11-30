/*
 * InboxAlertTest.kt
 *
 * Purpose: Verify which Inbox items become phone notifications (US 01.03.01, 01.03.02, 02.10.01).
 * Role: Local JVM model tests.
 * Outstanding issues: None.
 */
package com.example.legion_events.model

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Only items newer than the cursor alert, oldest first, with the right kind. */
class InboxAlertTest {
    private fun at(seconds: Long) = Timestamp(seconds, 0)

    @Test fun newItemsBecomeAlertsOldestFirst() {
        val results = listOf(
            LotteryNotification("won", LotteryResult.WON, "offer", at(30)),
            LotteryNotification("lost", LotteryResult.LOST, null, at(5)),
            ReservationConfirmedNotification("confirmed", "res1", at(20)),
            CancellationNotification("cancelled", "res2", at(40)),
        )
        val notices = listOf(
            OwnerNotice("n1", "owner", "lot", "Bring bear spray", listOf("me"), at(25)),
            OwnerNotice("old", "owner", "lot", "Old notice", listOf("me"), at(8)),
            OwnerNotice("pending", "owner", "lot", "Not saved yet", listOf("me"), null),
        )

        val alerts = newInboxAlerts(results, notices, after = at(10))

        assertEquals(listOf("confirmed", "notice-n1", "won", "cancelled"), alerts.map { it.key })
        assertEquals(listOf(InboxAlertKind.RESERVATION_CONFIRMED, InboxAlertKind.OWNER_NOTICE,
            InboxAlertKind.LOTTERY_WON, InboxAlertKind.RESERVATION_CANCELLED), alerts.map { it.kind })
        assertEquals("Bring bear spray", alerts[1].message)
    }

    @Test fun nothingIsNewAtOrBeforeTheCursor() {
        val results = listOf(LotteryNotification("lost", LotteryResult.LOST, null, at(10)))
        assertEquals(emptyList<InboxAlert>(), newInboxAlerts(results, emptyList(), after = at(10)))
    }
}
