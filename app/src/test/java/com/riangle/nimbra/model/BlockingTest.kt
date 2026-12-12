package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Blocking a thread's sender, Undo, and the Blocked senders list, as iOS's MailboxesTests. */
class BlockingTest {
    @Test fun blocksTheSenderAndUndoPutsItBack() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1"), row("t2"))
        val model = AreaEngine.model(engine, this)

        model.blockSender(ThreadKey("g1", "t1"))
        assertEquals(listOf("t2"), model.state.value.inboxListing!!.threads.map { it.id })
        assertTrue("block mira@example.com t1 inbox" in engine.base.calls)
        assertEquals(listOf("mira@example.com"), model.state.value.blockedSenders["g1"])
        val toast = model.state.value.toast!!
        assertEquals(Toast.What.Blocked("Mira"), toast.what)
        assertEquals(6_000L, toast.durationMs)

        // The toast's Undo.
        model.undoToast()
        assertTrue("unblock mira@example.com t1" in engine.base.calls)
        assertEquals(emptyList<String>(), model.state.value.blockedSenders["g1"])
    }

    @Test fun blocksTheRowsSenderWithoutReadingTheThread() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1").copy(senderAddress = "ben@example.com"))
        val model = AreaEngine.model(engine, this)
        model.blockSender(ThreadKey("g1", "t1"))
        assertTrue("block ben@example.com t1 inbox" in engine.base.calls)
        assertFalse(engine.base.calls.any { it.startsWith("readThread") || it.startsWith("cachedThread ") })
    }

    @Test fun aRefusedBlockLeavesTheThreadWhereItWas() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = AreaEngine.model(engine, this)
        engine.fail("blockSender", NimbraException.Failed("No."))

        model.blockSender(ThreadKey("i1", "t1"))
        assertEquals(listOf("t1"), model.state.value.inboxListing!!.threads.map { it.id })
        assertEquals(MailError.Failed("No."), model.state.value.alert)
    }

    @Test fun unblocksFromTheList() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.blocked["i1"] = mutableListOf("spam@example.com", "deals@example.com")
        val model = AreaEngine.model(engine, this)
        model.loadAllBlocked()
        assertEquals(listOf("deals@example.com", "spam@example.com"), model.state.value.blockedSenders["i1"])

        model.unblock("spam@example.com", "i1")
        assertEquals(listOf("deals@example.com"), model.state.value.blockedSenders["i1"])
        assertTrue("unblock spam@example.com -" in engine.base.calls)
    }

    @Test fun aThreadInBlockedOffersUnblock() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        engine.labelLists["g1"] = mutableListOf(com.riangle.nimbra.core.Label("B", BLOCKED_LABEL))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1", labels = listOf("B")), row("t2"))
        val model = AreaEngine.model(engine, this)
        assertTrue(model.state.value.isBlocked(ThreadKey("g1", "t1")))
        assertFalse(model.state.value.isBlocked(ThreadKey("g1", "t2")))

        model.unblockSender(ThreadKey("g1", "t1"))
        assertTrue("unblock mira@example.com t1" in engine.base.calls)
        assertEquals(Toast.What.Unblocked("Mira"), model.state.value.toast?.what)
    }

    @Test fun theSampleBlocksIntoBlockedAndBack() {
        val engine = SampleEngine()
        val work = SampleData.work.id
        engine.blockSender(work, SampleData.linear.address, "issues", Mailbox.Inbox)
        assertTrue(SampleData.linear.address in engine.blockedSenders(work))
        assertTrue(engine.cachedThreads(work, Mailbox.Inbox).none { it.id == "issues" })
        assertTrue(engine.cachedThreads(work, Mailbox.Label(SampleData.labelId(BLOCKED_LABEL))).any { it.id == "issues" })

        engine.unblockSender(work, SampleData.linear.address, "issues")
        assertFalse(SampleData.linear.address in engine.blockedSenders(work))
        assertTrue(engine.cachedThreads(work, Mailbox.Inbox).any { it.id == "issues" })
    }
}
