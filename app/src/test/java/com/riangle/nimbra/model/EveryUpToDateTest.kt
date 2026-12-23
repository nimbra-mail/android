package com.riangle.nimbra.model

import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** All inboxes: the mail kept on the device replaced by the server's (core 0.1.119 keeps it across launches). */
@OptIn(ExperimentalCoroutinesApi::class)
class EveryUpToDateTest {
    private fun rows(account: String, from: Int, count: Int) =
        (from until from + count).map { row("$account-$it", account = account, seconds = 1_700_000_000L - it * 60) }

    private fun page(rows: List<ThreadRow>, vararg answered: String, failed: UInt = 0u) =
        AllInboxesPage(rows, answered.map { LabelCount(it, 0u, 0u) }, failed)

    @Test fun olderKeptRowsFollowTheFreshOnesOnceEach() {
        val merged = everyUpToDate(page(rows("g1", 0, 3), "g1"), rows("g1", 1, 6), perAccount = 3)
        assertEquals((0..6).map { "g1-$it" }, merged.map { it.id })
    }

    @Test fun anAccountListedWholeLosesWhatIsGone() {
        // Fewer than asked for: that is all of its inbox, so a kept row not in it is gone.
        val merged = everyUpToDate(page(rows("g1", 0, 2), "g1"), rows("g1", 0, 5), perAccount = 30)
        assertEquals(listOf("g1-0", "g1-1"), merged.map { it.id })
        assertTrue(everyUpToDate(page(emptyList(), "g1"), rows("g1", 0, 5), perAccount = 30).isEmpty())
    }

    @Test fun aRowGoneFromWithinTheFreshOnesIsNotKept() {
        val fresh = listOf(rows("g1", 0, 1), rows("g1", 2, 2)).flatten()
        val merged = everyUpToDate(page(fresh, "g1"), rows("g1", 0, 6), perAccount = 3)
        assertEquals(listOf("g1-0", "g1-2", "g1-3", "g1-4", "g1-5"), merged.map { it.id })
    }

    @Test fun keptRowsThatDoNotMeetTheFreshOnesGo() {
        val merged = everyUpToDate(page(rows("g1", 0, 3), "g1"), rows("g1", 50, 3), perAccount = 3)
        assertEquals(listOf("g1-0", "g1-1", "g1-2"), merged.map { it.id })
    }

    @Test fun anAccountThatDidNotAnswerKeepsItsRowsAndTheOthersAreTheirOwn() {
        // The same id in two accounts is two threads.
        val same = row("x", account = "i1", seconds = 1_700_000_000)
        val merged = everyUpToDate(page(listOf(same.copy(accountId = "g1")), "g1", failed = 1u), listOf(same), perAccount = 30)
        assertEquals(setOf("g1" to "x", "i1" to "x"), merged.map { it.accountId to it.id }.toSet())
        assertEquals(2, merged.size)
    }

    @Test fun theListAtLaunchIsReplacedWithoutShrinkingOrChangingAccounts() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        engine.keptInboxRows = (rows("g1", 1, 60) + rows("i1", 0, 40)).sortedByDescending { it.timestampMs }
        engine.allInboxRows = (rows("g1", 0, 100) + rows("i1", 0, 40)).sortedByDescending { it.timestampMs }
        engine.unreachable += "i1"
        val model = FakeEngine.model(engine, this)
        model.start()
        model.refreshEvery(com.riangle.nimbra.core.Mailbox.Inbox)
        advanceUntilIdle()
        val listed = model.state.value.listings[ListingKey.allInboxes]!!.threads
        assertEquals(listed.size, listed.distinctBy { it.accountId to it.id }.size)
        assertEquals((0..60).map { "g1-$it" }, listed.filter { it.accountId == "g1" }.map { it.id })
        assertEquals((0..39).map { "i1-$it" }, listed.filter { it.accountId == "i1" }.map { it.id })
        assertEquals(listed.sortedByDescending { it.timestampMs }, listed)
    }
}
