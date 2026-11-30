/*
 * InboxAlert.kt
 *
 * Purpose: Chooses which new Inbox items also become phone notifications: lottery wins and losses
 *   (US 01.03.01, 01.03.02), booking confirmations and cancellations, and owner notices (US 02.10.01).
 * Role: Model in MVC; pure logic so it can be unit-tested. InboxAlertWatcher feeds it and the data layer
 *   shows the notifications.
 * Outstanding issues: None.
 */
package com.example.legion_events.model

import com.google.firebase.Timestamp

/** What a phone notification is about; the wording matches the Inbox. */
enum class InboxAlertKind { LOTTERY_WON, LOTTERY_LOST, RESERVATION_CONFIRMED, RESERVATION_CANCELLED, OWNER_NOTICE }

/**
 * One phone notification for a new Inbox item.
 * @property key Stable ID, so a repeated snapshot updates the same notification instead of adding one.
 * @property kind What happened.
 * @property createdAt When the Inbox item was created.
 * @property message The owner's text for [InboxAlertKind.OWNER_NOTICE], otherwise null.
 */
data class InboxAlert(val key: String, val kind: InboxAlertKind, val createdAt: Timestamp, val message: String? = null)

/**
 * Returns the Inbox items created after [after], oldest first, as phone notifications.
 * @param results Saved lottery results and booking updates for the user.
 * @param notices Owner notices sent to the user (already empty when they opted out).
 * @param after Items at or before this time were already alerted, or existed before alerts started.
 */
fun newInboxAlerts(results: List<InboxNotification>, notices: List<OwnerNotice>, after: Timestamp): List<InboxAlert> {
    val fromResults = results.filter { it.createdAt > after }.map { item ->
        when (item) {
            is LotteryNotification -> InboxAlert(item.id,
                if (item.result == LotteryResult.WON) InboxAlertKind.LOTTERY_WON else InboxAlertKind.LOTTERY_LOST, item.createdAt)
            is ReservationConfirmedNotification -> InboxAlert(item.id, InboxAlertKind.RESERVATION_CONFIRMED, item.createdAt)
            is CancellationNotification -> InboxAlert(item.id, InboxAlertKind.RESERVATION_CANCELLED, item.createdAt)
        }
    }
    val fromNotices = notices.mapNotNull { notice ->
        notice.createdAt?.takeIf { it > after }?.let { InboxAlert("notice-${notice.id}", InboxAlertKind.OWNER_NOTICE, it, notice.message) }
    }
    return (fromResults + fromNotices).sortedBy { it.createdAt }
}
