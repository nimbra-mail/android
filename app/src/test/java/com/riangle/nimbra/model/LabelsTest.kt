package com.riangle.nimbra.model

import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Labels made, renamed, deleted, put on and taken off, and Move to, as iOS's MailboxesTests. */
class LabelsTest {
    @Test fun createsALabelOnceAndNeverABlankOne() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        val model = AreaEngine.model(engine, this)

        val made = model.createLabel("  Receipts ", "g1")
        assertEquals("Receipts", made?.name)
        assertEquals(listOf("Travel", "Receipts"), model.state.value.labels("g1").map { it.name })
        assertEquals(Toast.What.LabelCreated("Receipts"), model.state.value.toast?.what)

        // Already there, in any case: that one, and nothing asked of the server.
        assertEquals("L1", model.createLabel("travel", "g1")?.id)
        assertNull(model.createLabel("   ", "g1"))
        assertEquals(listOf("createLabel Receipts"), engine.base.calls.filter { it.startsWith("createLabel") })
    }

    @Test fun openingMailboxesFetchesTheLabelsFromTheServer() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        val model = AreaEngine.model(engine, this)
        engine.base.calls.clear()
        engine.labelLists["g1"]!! += Label("L2", "Receipts")

        model.showMailboxes("g1")
        assertEquals(listOf("labels g1"), engine.base.calls.filter { it.startsWith("labels") })
        assertEquals(listOf("Travel", "Receipts"), model.state.value.labels("g1").map { it.name })
    }

    @Test fun renamingAndDeletingALabelFollowsItsThreads() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        val travel = ListingKey("g1", Mailbox.Label("L1"))
        engine.base.cached[travel] = listOf(row("t1", labels = listOf("L1")))
        val model = AreaEngine.model(engine, this)
        model.showListing(travel)
        val label = model.state.value.labels("g1").first()

        assertTrue(model.renameLabel(label, "Trips", "g1"))
        assertEquals(listOf("Trips"), model.state.value.labels("g1").map { it.name })
        assertEquals(listOf("Trips"), model.state.value.labelNames(model.state.value.listings[travel]!!.threads.first(), "g1"))

        engine.fail("deleteLabel", NimbraException.NotFound())
        model.deleteLabel(model.state.value.labels("g1")[0], "g1")
        // Already gone counts as deleted: the list and the threads forget it.
        assertNull(model.state.value.alert)
        assertNull(model.state.value.listings[travel])
        assertEquals(Toast.What.LabelDeleted(folder = false), model.state.value.toast?.what)
    }

    @Test fun aRenamedFolderTakesItsThreadsToItsNewId() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1", labels = listOf("INBOX", "L1")))
        // A server's folder is named by its path: renamed, its id changes.
        val server = object : MailEngine by engine {
            override fun renameLabel(accountId: String, labelId: String, name: String) {
                engine.labelLists[accountId] = mutableListOf(Label("L2", name))
            }
        }
        val model = AreaEngine.model(server, this)
        model.renameLabel(model.state.value.labels("i1").first(), "Trips", "i1")
        assertEquals(listOf("INBOX", "L2"), model.state.value.inboxListing!!.threads.first().labels)
    }

    @Test fun togglesALabelAndPutsItBackWhenRefused() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = AreaEngine.model(engine, this)
        val key = ThreadKey("i1", "t1")
        val travel = model.state.value.labels("i1")[0]

        model.toggleLabel(travel, key)
        assertEquals(setOf("L1"), model.state.value.labelIds(key))
        assertTrue("relabel t1 +[L1] -[]" in engine.base.calls)

        model.toggleLabel(travel, key)
        assertTrue(model.state.value.labelIds(key).isEmpty())

        engine.fail("relabel", NimbraException.Offline())
        model.toggleLabel(travel, key)
        assertTrue(model.state.value.labelIds(key).isEmpty())
    }

    @Test fun movingToALabelFromTheInboxTakesItOut() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"), row("t2"))
        val model = AreaEngine.model(engine, this)

        model.move(ThreadKey("i1", "t1"), model.state.value.labels("i1")[0])
        assertEquals(listOf("t2"), model.state.value.inboxListing!!.threads.map { it.id })
        assertTrue("moveToLabel t1 L1 inbox" in engine.base.calls)
        assertEquals(Toast.What.MovedToLabel("Travel"), model.state.value.toast?.what)
    }

    @Test fun aRefusedMovePutsTheThreadBack() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"), row("t2"))
        val model = AreaEngine.model(engine, this)
        engine.fail("moveToLabel", NimbraException.Failed("No."))

        model.move(ThreadKey("i1", "t1"), model.state.value.labels("i1")[0])
        assertEquals(listOf("t1", "t2"), model.state.value.inboxListing!!.threads.map { it.id })
        assertTrue(model.state.value.labelIds(ThreadKey("i1", "t1")).isEmpty())
    }

    @Test fun aNewLabelFromTheSheetGoesOnItsThread() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = AreaEngine.model(engine, this)

        model.saveLabel(LabelEdit.New("g1", thread = ThreadKey("g1", "t1"), inside = "Travel"), "Travel/2026", color = null)
        assertTrue("createLabel Travel/2026" in engine.base.calls)
        assertEquals(setOf("new-Travel/2026"), model.state.value.labelIds(ThreadKey("g1", "t1")))
    }

    @Test fun theSampleRenamesTheLabelsInsideAndTheirThreads() {
        val engine = SampleEngine()
        val work = SampleData.work.id
        engine.renameLabel(work, SampleData.labelId("Finance"), "Money")
        val names = engine.labels(work).map { it.name }
        assertTrue("Money/Investing/Bonds" in names)
        assertTrue(names.none { it.startsWith("Finance") })

        engine.relabel(work, "launch", add = listOf(SampleData.labelId("Money")), remove = listOf(SampleData.labelId("Product")))
        val launch = engine.cachedThreads(work, Mailbox.Inbox).first { it.id == "launch" }
        assertTrue(SampleData.labelId("Money") in launch.labels)
        assertTrue(SampleData.labelId("Product") !in launch.labels)

        engine.moveToLabel(work, "launch", SampleData.labelId("Travel"), Mailbox.Inbox)
        assertTrue(engine.cachedThreads(work, Mailbox.Inbox).none { it.id == "launch" })
        assertTrue(engine.cachedThreads(work, Mailbox.Label(SampleData.labelId("Travel"))).any { it.id == "launch" })
    }
}
