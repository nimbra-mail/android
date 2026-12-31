package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What stays of a sender's group, and of what was asked about it, as the Space or its accounts change. */
class SenderGroupSpacesTest {
    private val shop = "news@shop.example.com"
    private val all = SenderGroupRef(ListingKey.allInboxes, shop)
    private val trashed = SenderGroupRef(ListingKey.every(Mailbox.Trash), shop)

    private fun from(id: String, at: Long, account: String) = row(id, account = account, seconds = at).copy(senderAddress = shop)

    /**
     * Work (shown) with g1 and g2, Personal with i1, or no Spaces: the shop wrote to g1 and g2,
     * "o1" and "o2" being older mail only its group's search finds.
     */
    private fun TestScope.started(spaces: Boolean = true): Pair<AppModel, FakeEngine> {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        val mail = listOf(from("s3", 50, "g1"), from("s2", 40, "g2"), from("s1", 30, "g1"))
        // As many of each as a page takes, so there may be more.
        val more = listOf("g1", "g2").flatMap { id -> (1..60).map { row("$id-$it", account = id, seconds = 20).copy(senderAddress = "$id-$it@example.com") } }
        base.allInboxRows = mail + more
        base.every[Mailbox.Trash] = mail
        base.senderPages["g1 first"] = ThreadPage(listOf(from("o1", 10, "g1")), null)
        base.senderPages["g2 first"] = ThreadPage(listOf(from("o2", 5, "g2")), null)
        for (id in listOf("g1", "g2")) {
            val key = ListingKey(id, Mailbox.Inbox)
            base.cached[key] = mail.filter { it.accountId == "g1" }.map { it.copy(id = "$id-${it.id}", accountId = null) }
            base.pages[key] = ThreadPage(base.cached.getValue(key), null)
        }
        base.prefs = base.prefs.copy(groupBySender = true)
        val keeper = if (spaces) SpacesEngine.three(work = listOf("g1", "g2"), personal = listOf("i1")) else SampleSpaces()
        base.divide("g1")
        val model = model(SpacesEngine(base, keeper), this).also { it.start() }
        model.setInboxMergesAccounts(true)
        return model to base
    }

    private suspend fun open(model: AppModel, ref: SenderGroupRef = all) {
        model.openSenderGroup(ref)
        while (model.state.value.hasOlderMail(ref)) model.loadOlderMail(ref)
    }

    private fun members(model: AppModel, ref: SenderGroupRef = all): List<ThreadRow> = model.state.value.members(shop, ref.key)

    @Test
    fun anOpenGroupClosesWithItsAccountsInbox() = runTest {
        val (model, _) = started()
        model.showInboxOf("g1")
        val ref = SenderGroupRef(ListingKey("g1", Mailbox.Inbox), shop)
        model.openSenderGroup(ref)
        assertEquals(2, members(model, ref).size)
        model.showInboxOf("g2")
        model.showInboxOf("g1")
        assertNull("the account menu", model.state.value.openGroup)
        model.openSenderGroup(ref)
        model.selectAccount("g2")
        model.selectAccount("g1")
        assertNull("the sidebar", model.state.value.openGroup)
        model.openSenderGroup(ref)
        model.selectSplit(InboxSplit.UPDATES)
        model.selectSplit(null)
        assertNull("a category", model.state.value.openGroup)
    }

    @Test
    fun whatWasAskedGoesWhenAnAccountLeavesTheSpace() = runTest {
        for (kind in GroupAsk.Kind.entries) {
            val (model, _) = started()
            model.setShowsEveryAccount(true)
            model.askGroup(kind, all, members(model))
            model.moveAccountToSpace("g2", "personal")
            assertNull("$kind", model.state.value.groupAsk)
        }
        val (model, _) = started()
        model.setShowsEveryAccount(true)
        model.moveGroup(all, members(model))
        model.moveAccountToSpace("g2", "personal")
        assertNull(model.state.value.groupMove)
    }

    @Test
    fun theAccessQuestionDoesNotFollowToAnotherSpace() = runTest {
        val (model, base) = started()
        model.showEvery(Mailbox.Trash)
        base.failingOnce["delete"] = NimbraException.NeedsFullAccess()
        base.onFail = { model.switchSpace("personal") }
        model.askGroup(GroupAsk.Kind.DeleteForever, trashed, members(model, trashed))
        model.confirmGroup(model.state.value.groupAsk!!)
        assertEquals("personal", model.state.value.activeSpace)
        assertNull(model.state.value.groupNeedsAccess)
    }

    @Test
    fun anAccountTurnedOnMayHaveMoreInAnOpenGroup() = runTest {
        val (model, base) = started(spaces = false)
        val mail = base.allInboxRows
        base.allInboxRows = mail.filter { it.accountId != "g2" }
        model.turnOffAccountNow("g2")
        open(model)
        assertFalse(model.state.value.hasOlderMail(all))
        base.allInboxRows = mail
        model.turnOnAccountNow("g2")
        assertTrue(model.state.value.hasOlderMail(all))
    }
}
