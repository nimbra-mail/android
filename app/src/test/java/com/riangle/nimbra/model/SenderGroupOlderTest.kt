package com.riangle.nimbra.model

import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SharedPlace
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sender's older conversations, which only the open group's search has: every action takes
 * them for mail of the group's mailbox, and gives them back to the group.
 */
class SenderGroupOlderTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val shop = "news@shop.example.com"
    private val travel = MailLabel(id = "L1", name = "Travel", index = 0, color = null)
    private val o1 = ThreadKey("g1", "o1")

    private fun from(id: String, at: Long, sender: String = shop) = row(id, seconds = at).copy(senderAddress = sender)

    /**
     * The shop's group open in [mailbox]: "s2" and "s1" of its list, "o1" and "o2" older ones,
     * and "a" from a friend beside it.
     */
    private suspend fun TestScope.opened(
        mailbox: Mailbox = Mailbox.Inbox,
        shared: List<SharedFolder> = emptyList(),
        labels: List<String> = listOf("INBOX"),
    ): Pair<AppModel, FakeEngine> {
        val base = FakeEngine(listOf(gmail))
        val rows = listOf(from("s2", 40), from("a", 30, "ben@example.com"), from("s1", 20))
        val key = ListingKey("g1", mailbox)
        base.cached[key] = rows
        base.pages[key] = ThreadPage(rows, "2")
        base.senderPages["g1 first"] = ThreadPage(listOf(from("o1", 10), from("o2", 5)).map { it.copy(labels = labels) }, null)
        base.prefs = base.prefs.copy(groupBySender = true, doneAfterAnswer = true)
        engine = AreaEngine(base)
        val model = model(engine, this).also { it.start() }
        if (shared.isNotEmpty()) model._state.value = model.state.value.copy(sharedFolders = mapOf("g1" to shared))
        model.show(key)
        val ref = SenderGroupRef(key, shop)
        model.openSenderGroup(ref)
        model.loadOlderMail(ref)
        assertEquals(listOf("s2", "s1", "o1", "o2"), members(model, mailbox))
        return model to base
    }

    private lateinit var engine: AreaEngine

    private fun members(model: AppModel, mailbox: Mailbox = Mailbox.Inbox) = ids(model.state.value.members(shop, ListingKey("g1", mailbox)))

    private fun ids(threads: List<ThreadRow>) = threads.map { it.id }

    private fun calls(engine: FakeEngine, name: String) = engine.calls.filter { it.startsWith("$name ") }

    // Where it is

    @Test
    fun anOlderOneMovedLeavesTheInbox() = runTest {
        val (model, engine) = opened()
        assertEquals(Mailbox.Inbox, model.state.value.source(o1))
        model.move(o1, travel)
        assertEquals(listOf("moveToLabel o1 L1 inbox"), calls(engine, "moveToLabel"))
        assertEquals(listOf("s2", "s1", "o2"), members(model))
        // The server may still list it for a while.
        model.loadOlderMail(SenderGroupRef(inbox, shop))
        assertEquals(listOf("s2", "s1", "o2"), members(model))
    }

    @Test
    fun aMoveOfManyLedByAnOlderOneLeavesTheInbox() = runTest {
        val (model, engine) = opened()
        // As the Move to sheet asks for a selection: from where its first one is.
        val action = BulkAction.Move(travel, leavesInbox = model.state.value.source(o1).isInboxLike)
        model.runBulk(action, listOf(o1, ThreadKey("g1", "s2")))
        assertEquals(listOf("applyMany o1,s2 DONE"), calls(engine, "applyMany"))
        assertEquals(listOf("s1", "o2"), members(model))
    }

    @Test
    fun blockingFromAnOlderOneLeavesTheInbox() = runTest {
        val (model, engine) = opened()
        model.blockSender(o1)
        assertEquals(listOf("block $shop o1 inbox"), calls(engine, "block"))
    }

    @Test
    fun anOlderOneInTrashOrSpamIsThere() = runTest {
        for ((mailbox, bin) in listOf(Mailbox.Trash to MessageBin.TRASH, Mailbox.Spam to MessageBin.SPAM)) {
            val (model, engine) = opened(mailbox)
            assertEquals(mailbox, model.state.value.source(o1))
            assertEquals(mailbox, model.state.value.outsideInbox(o1))
            assertEquals(bin, model.state.value.bin(o1))
            assertFalse(model.state.value.canReportSpam(o1))
            model.moveToInbox(o1)
            assertEquals(listOf("moveToInbox o1 ${mailbox.routeId}"), calls(engine, "moveToInbox"))
            assertEquals(listOf("s2", "s1", "o2"), members(model, mailbox))
        }
    }

    @Test
    fun aReplyToAnOlderOneMarksItDone() = runTest {
        val (model, engine) = opened()
        val composer = Composer(Composer.Kind.Reply, "g1", FakeFunctions())
        composer.answers = o1
        model.doneAfterAnswer(composer)
        assertEquals(listOf("apply o1 DONE"), calls(engine, "apply"))
        assertEquals(listOf("s2", "s1", "o2"), members(model))
    }

    @Test
    fun anOlderOneOfASharedMailboxIsThere() = runTest {
        val shared = SharedFolder.of(
            listOf(
                Label("s-inbox", "Inbox", shared = SharedPlace("g", "Support", SharedRole.INBOX)),
                Label("s-trash", "Bin", shared = SharedPlace("g", "Support", SharedRole.TRASH)),
            ),
        )
        val (model, engine) = opened(Mailbox.Label("s-inbox"), shared)
        assertEquals("g", model.state.value.sharedGroup(o1))
        assertTrue(model.state.value.isListedInInbox(o1))
        model.move(o1, travel)
        assertEquals(listOf("moveToLabel o1 L1 inbox"), calls(engine, "moveToLabel"))
        assertEquals(listOf("s2", "s1", "o2"), members(model, Mailbox.Label("s-inbox")))

        val (trash, trashEngine) = opened(Mailbox.Label("s-trash"), shared)
        assertEquals(Mailbox.Trash, trash.state.value.outsideInbox(o1))
        assertNull(trash.state.value.bin(o1))
        trash.moveToInbox(o1)
        assertEquals(listOf("moveToInbox o1 trash"), calls(trashEngine, "moveToInbox"))
        assertEquals(listOf("s2", "s1", "o2"), members(trash, Mailbox.Label("s-trash")))
    }

    // Back in its group

    private fun search(model: AppModel, mailbox: Mailbox = Mailbox.Inbox) =
        model.state.value.groupSearches.getValue(SenderGroupRef(ListingKey("g1", mailbox), shop))

    /** A page of the group's older mail asked for meanwhile. */
    private fun loading(model: AppModel, mailbox: Mailbox) = model._state.update { state ->
        val ref = SenderGroupRef(ListingKey("g1", mailbox), shop)
        state.copy(groupSearches = state.groupSearches + (ref to state.groupSearches.getValue(ref).copy(step = 7, token = 99)))
    }

    @Test
    fun aRefusedActionGivesTheOlderOneBackToItsGroup() = runTest {
        class Case(val name: String, val call: String, val mailbox: Mailbox = Mailbox.Inbox, val error: NimbraException = NimbraException.Offline(), val act: suspend (AppModel) -> Unit)
        val cases = listOf(
            Case("done", "apply") { it.markDoneFromThread(o1) },
            Case("star", "apply") { it.toggleStar(o1) },
            Case("move", "moveToLabel") { it.move(o1, travel) },
            Case("label on", "relabel") { it.toggleLabel(travel, o1) },
            Case("label off", "relabel", Mailbox.Label("L1")) { it.toggleLabel(travel, o1) },
            Case("snooze", "snooze") { it.snooze(o1, 1) },
            Case("block", "blockSender") { it.blockSender(o1) },
            Case("delete forever", "delete", Mailbox.Trash) { it.deleteForever(o1) },
            Case("no full access", "delete", Mailbox.Trash, NimbraException.NeedsFullAccess()) { it.deleteForever(o1) },
            Case("move to inbox", "moveToInbox", Mailbox.Trash) { it.moveToInbox(o1) },
        )
        for (case in cases) {
            val (model, base) = opened(case.mailbox, labels = if (case.name == "label off") listOf("L1") else listOf("INBOX"))
            base.fail(case.call, case.error)
            engine.fail(case.call, case.error)
            // The search goes on while the engine is asked.
            engine.onFail = { loading(model, case.mailbox) }
            base.onFail = engine.onFail
            val row = search(model, case.mailbox).found.first { it.id == "o1" }
            case.act(model)
            assertEquals(case.name, listOf("s2", "s1", "o1", "o2"), members(model, case.mailbox))
            assertEquals(case.name, row, search(model, case.mailbox).found.first { it.id == "o1" })
            assertEquals(case.name, 7 to 99L, search(model, case.mailbox).let { it.step to it.token })
            assertTrue(case.name, model.left.none { it.thread == o1 })
        }
    }

    @Test
    fun anOlderOneUnlabelledLeavesTheLabelsGroup() = runTest {
        val label = Mailbox.Label("L1")
        val (model, _) = opened(label, labels = listOf("L1"))
        model.toggleLabel(travel, o1)
        assertEquals(listOf("s2", "s1", "o2"), members(model, label))
        // The server may still list it for a while.
        model.loadOlderMail(SenderGroupRef(ListingKey("g1", label), shop))
        assertEquals(listOf("s2", "s1", "o2"), members(model, label))
        // Labelled again, it is listed as the server brings it.
        model.toggleLabel(travel, o1)
        assertTrue(model.left.none { it.thread == o1 })
    }

    @Test
    fun undoGivesTheOlderOneBackToItsGroup() = runTest {
        val undoable = listOf<Pair<Mailbox, suspend (AppModel) -> Unit>>(
            Mailbox.Inbox to { it.markDoneFromThread(o1) },
            Mailbox.Inbox to { it.trash(o1) },
            Mailbox.Inbox to { it.reportSpam(o1) },
            Mailbox.Inbox to { it.snooze(o1, 1) },
            Mailbox.Trash to { it.moveToInbox(o1) },
        )
        for ((index, case) in undoable.withIndex()) {
            val (mailbox, act) = case
            val (model, _) = opened(mailbox)
            act(model)
            assertEquals("$index", listOf("s2", "s1", "o2"), members(model, mailbox))
            loading(model, mailbox)
            model.undoToast()
            assertEquals("$index", listOf("s2", "s1", "o1", "o2"), members(model, mailbox))
            assertEquals("$index", 7 to 99L, search(model, mailbox).let { it.step to it.token })
        }
    }

    @Test
    fun undoOpensNoSearchForgottenSince() = runTest {
        val (model, _) = opened()
        model.markDoneFromThread(o1)
        model.closeSenderGroup(inbox)
        model.forgetFoundMail(inbox)
        model.undoToast()
        assertTrue(model.state.value.groupSearches.isEmpty())
    }

    // Beside the list (a tablet, an unfolded phone)

    private fun key(id: String) = ThreadKey("g1", id)

    /** The thread column's previous and next. */
    private fun around(model: AppModel, id: String) = neighbours(model.state.value.threadKeys(ListChoice.Inbox, key(id)), key(id))

    /** The conversation beside the list once [act] changed it. */
    private suspend fun beside(model: AppModel, id: String, act: suspend () -> Unit): ThreadKey? {
        val before = model.state.value.threadKeys(ListChoice.Inbox, key(id))
        val older = model.state.value.isOlder(key(id), ListChoice.Inbox)
        act()
        return model.selectionBeside(ListChoice.Inbox, before, key(id), older)
    }

    @Test
    fun theNextAndThePreviousAreTheOpenGroups() = runTest {
        val (model, _) = opened()
        assertEquals(null to key("s1"), around(model, "s2"))
        assertEquals(key("s1") to key("o2"), around(model, "o1"))
        // Not of the group, its list's go on.
        assertEquals(null to null, around(model, "a"))
    }

    @Test
    fun afterDoneInAGroupComesTheGroupsNext() = runTest {
        for (act in listOf<suspend (AppModel) -> Unit>({ it.markDoneFromThread(o1) }, { it.snooze(o1, 1) }, { it.move(o1, travel) })) {
            val (model, _) = opened()
            assertEquals(key("o2"), beside(model, "o1") { act(model) })
        }
        val (model, _) = opened()
        assertEquals(o1, beside(model, "s1") { model.markDoneFromThread(key("s1")) })
    }

    @Test
    fun inTheGroupedListTheNextHasARowOfItsOwn() = runTest {
        val (model, base) = opened()
        model.closeSenderGroup(inbox)
        val rows = listOf(from("b", 50, "eve@example.com"), from("s2", 40), from("a", 30, "ben@example.com"), from("s1", 20), from("c", 4, "ada@example.com"))
        base.cached[inbox] = rows
        base.pages[inbox] = ThreadPage(rows, null)
        model.refresh(inbox)
        assertEquals(key("b") to key("a"), around(model, "s1"))
        assertEquals(key("b") to key("c"), around(model, "a"))
        assertEquals(key("a"), beside(model, "s1") { model.markDoneFromThread(key("s1")) })
    }

    @Test
    fun theOneBesideStaysAsItJoinsAGroup() = runTest {
        val (model, base) = opened()
        val rows = listOf(from("a2", 60, "ben@example.com"), from("s2", 40), from("a", 30, "ben@example.com"), from("s1", 20))
        val stays = beside(model, "a") {
            model.closeSenderGroup(inbox)
            base.cached[inbox] = rows
            base.pages[inbox] = ThreadPage(rows, null)
            model.refresh(inbox)
        }
        assertEquals(2, model.state.value.entries(inbox).size)
        assertEquals(key("a"), stays)
    }

    @Test
    fun anOlderOneBesideStaysAfterItsGroupIsClosed() = runTest {
        val (model, base) = opened()
        base.failing["readThread"] = NimbraException.Offline()
        val stays = beside(model, "o1") {
            model.loadMessages(o1)
            model.closeSenderGroup(inbox)
            assertEquals(o1, beside(model, "o1") {})
            // A mail check forgets what the closed group found.
            model.forgetFoundMail(inbox)
        }
        assertEquals(o1, stays)
        assertEquals("o1", model.state.value.thread(o1)?.id)
    }

    @Test
    fun oneThatIsNoLongerListedStillGivesWay() = runTest {
        val (model, base) = opened()
        val rows = listOf(from("s2", 40), from("s1", 20))
        val next = beside(model, "a") {
            base.cached[inbox] = rows
            base.pages[inbox] = ThreadPage(rows, null)
            model.refresh(inbox)
        }
        assertFalse(next == key("a"))
    }

    /** What opens beside the list is marked read: only a tap opens one of a group. */
    @Test
    fun noneOfAGroupOpensByItself() = runTest {
        val (model, base) = opened()
        // The one beside has gone, and only the open group is left.
        assertNull(beside(model, "a") { model.markDoneFromThread(key("a")) })
        // Nothing beside a list of groups alone, and one is opened.
        assertNull(model.selectionBeside(ListChoice.Inbox, emptyList(), null, older = false))
        assertTrue(base.calls.none { it.endsWith("MARK_READ") })
    }

    @Test
    fun withoutGroupsTheFirstOpensByItself() = runTest {
        val (model, _) = opened()
        model.closeSenderGroup(inbox)
        model._state.update { it.copy(preferences = it.preferences?.copy(groupBySender = false)) }
        assertEquals(key("s2"), model.selectionBeside(ListChoice.Inbox, emptyList(), null, older = false))
    }
}
