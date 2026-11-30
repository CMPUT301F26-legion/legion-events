/*
 * InboxAlertWatcher.kt
 *
 * Purpose: While the app is running (open or in the background), shows a phone notification for each new
 *   Inbox item, honouring the notification opt-out (US 01.03.01, 01.03.02, 01.10.01, 02.10.01).
 * Role: Controller in MVC; MainActivity starts it for the signed-in user. The data layer supplies the
 *   Inbox streams, stores how far alerts got, and shows the notifications.
 * Outstanding issues: A closed app gets no alerts; only the trusted cloud worker can push then, and it is
 *   switched off. If that worker is turned on, a lottery result could be notified by both.
 */
package com.example.legion_events.controller

import com.example.legion_events.model.InboxAlert
import com.example.legion_events.model.InboxNotification
import com.example.legion_events.model.OwnerNotice
import com.example.legion_events.model.newInboxAlerts
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine

/**
 * Remembers, per account and per Inbox source, the creation time of the newest item already alerted.
 * Sources are tracked separately because their listeners deliver independently: a notice that arrives just
 * after a newer lottery result must still alert.
 */
interface AlertCursor {
    /** The saved time for [source], or null before alerts ever started for [userId]. */
    fun since(userId: String, source: String): Timestamp?

    /** Saves [at] for [userId] and [source]. */
    fun save(userId: String, source: String, at: Timestamp)
}

/** Cursor source for lottery results and booking updates. */
internal const val RESULTS_SOURCE = "results"

/** Cursor source for owner notices. */
internal const val NOTICES_SOURCE = "notices"

/**
 * Posts phone notifications for Inbox items newer than the saved cursor.
 * @property results Saved lottery results and booking updates for a user.
 * @property notices Owner notices for a user, already empty while they opted out.
 * @property enabled Whether the user allows notifications (the S11 switch).
 * @property cursor Stores alert progress so history is never re-announced.
 * @property post Shows one notification.
 * @property now Clock for the first start, injectable in tests.
 */
class InboxAlertWatcher(
    private val results: (String) -> Flow<List<InboxNotification>>,
    private val notices: (String) -> Flow<List<OwnerNotice>>,
    private val enabled: (String) -> Flow<Boolean>,
    private val cursor: AlertCursor,
    private val post: (userId: String, alert: InboxAlert) -> Unit,
    private val now: () -> Timestamp = { Timestamp.now() },
) {
    /**
     * Watches [userId]'s Inbox until cancelled. On the very first start only later items alert, so existing
     * history is not announced; after that, items that arrived while the app was closed alert on the next start.
     */
    suspend fun watch(userId: String) {
        val start = now()
        var resultsSince = cursor.since(userId, RESULTS_SOURCE) ?: start.also { cursor.save(userId, RESULTS_SOURCE, it) }
        var noticesSince = cursor.since(userId, NOTICES_SOURCE) ?: start.also { cursor.save(userId, NOTICES_SOURCE, it) }
        combine(
            results(userId),
            notices(userId).catch { emit(emptyList()) },
            enabled(userId).catch { emit(false) },
        ) { saved, received, on -> Triple(saved, received, on) }
            .catch { /* A failed listener just stops alerts; the Inbox screen shows its own error. */ }
            .collect { (saved, received, on) ->
                val fromResults = newInboxAlerts(saved, emptyList(), resultsSince)
                val fromNotices = newInboxAlerts(emptyList(), received, noticesSince)
                if (on) (fromResults + fromNotices).sortedBy { it.createdAt }.forEach { post(userId, it) }
                // Opted-out items are skipped for good, so turning alerts back on never replays them.
                fromResults.lastOrNull()?.let { resultsSince = it.createdAt; cursor.save(userId, RESULTS_SOURCE, it.createdAt) }
                fromNotices.lastOrNull()?.let { noticesSince = it.createdAt; cursor.save(userId, NOTICES_SOURCE, it.createdAt) }
            }
    }
}
