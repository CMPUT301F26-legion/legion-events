/*
 * InboxAlertWatcherTest.kt
 *
 * Purpose: Verify phone notifications for new Inbox items and the opt-out (US 01.03.01, 01.10.01, 02.10.01).
 * Role: Local JVM controller tests with in-memory streams; no Firebase or Android notification calls.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import com.example.legion_events.model.InboxAlertKind
import com.example.legion_events.model.InboxNotification
import com.example.legion_events.model.LotteryNotification
import com.example.legion_events.model.LotteryResult
import com.example.legion_events.model.OwnerNotice
import com.example.legion_events.model.ReservationConfirmedNotification
import com.google.firebase.Timestamp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InboxAlertWatcherTest {
    private fun at(seconds: Long) = Timestamp(seconds, 0)
    private val results = MutableStateFlow<List<InboxNotification>>(emptyList())
    private val notices = MutableStateFlow<List<OwnerNotice>>(emptyList())
    private val enabled = MutableStateFlow(true)
    private val cursor = MemoryCursor()
    private val posted = mutableListOf<Pair<String, String>>()

    private fun watcher(now: Long) = InboxAlertWatcher({ results }, { notices }, { enabled }, cursor,
        { user, alert -> posted += user to alert.key }, { at(now) })

    /** The first start never announces history; later items alert once each. */
    @Test fun historyIsQuietAndNewItemsAlertOnce() = runTest {
        results.value = listOf(LotteryNotification("old", LotteryResult.LOST, null, at(50)))
        val job = launch { watcher(now = 100).watch("me") }
        runCurrent()
        assertEquals(emptyList<Pair<String, String>>(), posted)

        results.value = results.value + LotteryNotification("won", LotteryResult.WON, "offer", at(120))
        runCurrent()
        notices.value = listOf(OwnerNotice("fire", "owner", "lot", "Fire ban", listOf("me"), at(130)))
        runCurrent()
        results.value = results.value.toList()
        runCurrent()

        assertEquals(listOf("me" to "won", "me" to "notice-fire"), posted)
        assertEquals(at(120), cursor.saved["me/$RESULTS_SOURCE"])
        assertEquals(at(130), cursor.saved["me/$NOTICES_SOURCE"])
        job.cancel()
    }

    /** Opted-out items are skipped for good; turning alerts back on does not replay them. */
    @Test fun optOutSkipsItemsWithoutReplayingThemLater() = runTest {
        val job = launch { watcher(now = 100).watch("me") }
        runCurrent()
        enabled.value = false
        results.value = listOf(ReservationConfirmedNotification("quiet", "res", at(110)))
        runCurrent()
        enabled.value = true
        runCurrent()
        results.value = results.value + LotteryNotification("won", LotteryResult.WON, "offer", at(140))
        runCurrent()

        assertEquals(listOf("me" to "won"), posted)
        job.cancel()
    }

    /** Items that arrived while the app was closed alert on the next start. */
    @Test fun itemsFromWhileClosedAlertOnTheNextStart() = runTest {
        cursor.saved["me/$RESULTS_SOURCE"] = at(100)
        cursor.saved["me/$NOTICES_SOURCE"] = at(100)
        results.value = listOf(ReservationConfirmedNotification("while-closed", "res", at(150)))
        val job = launch { watcher(now = 200).watch("me") }
        runCurrent()

        assertEquals(listOf("me" to "while-closed"), posted)
        job.cancel()
    }

    /** The two Inbox streams deliver independently, so a notice reaching the app late still alerts. */
    @Test fun aNoticeDeliveredAfterANewerResultStillAlerts() = runTest {
        val job = launch { watcher(now = 100).watch("me") }
        runCurrent()
        results.value = listOf(LotteryNotification("won", LotteryResult.WON, "offer", at(130)))
        runCurrent()
        notices.value = listOf(OwnerNotice("fire", "owner", "lot", "Fire ban", listOf("me"), at(120)))
        runCurrent()

        assertEquals(listOf("me" to "won", "me" to "notice-fire"), posted)
        job.cancel()
    }

    private class MemoryCursor : AlertCursor {
        val saved = mutableMapOf<String, Timestamp>()
        override fun since(userId: String, source: String) = saved["$userId/$source"]
        override fun save(userId: String, source: String, at: Timestamp) { saved["$userId/$source"] = at }
    }
}
