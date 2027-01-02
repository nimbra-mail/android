package com.riangle.nimbra.model

import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.InboxCategories
import com.riangle.nimbra.core.InboxCategory
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Inbox categories per account: off until chosen, on Gmail too, and nothing moves on Gmail unless asked. */
@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesTest {
    private val choices = listOf(InboxCategory.PEOPLE, InboxCategory.FORUMS, InboxCategory.NEWSLETTERS)

    private fun FakeEngine.wrote() = calls.filter { it.startsWith("set") || it.startsWith("choose") }

    @Test fun everyInboxIsWholeUntilAStyleIsChosen() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        val state = model.state.value
        assertTrue(state.splits("g1").isEmpty())
        assertTrue(state.splits("i1").isEmpty())
        assertTrue("nothing is chosen for anyone", engine.wrote().isEmpty())
        assertFalse(state.categories.getValue("g1").sortOnGmail)
        assertFalse(state.sortsSender(ThreadKey("g1", "t1")))
    }

    @Test fun anImapAccountIsDividedOnceChosenAndWholeAgainOff() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.setCategoryStyle("i1", CategoryStyle.CATEGORIES)
        assertEquals(InboxSplit.gmail, model.state.value.splits("i1"))
        model.setCategoryStyle("i1", CategoryStyle.IMPORTANT_OTHER)
        assertEquals(listOf(Mailbox.Priority, Mailbox.Other), model.state.value.splits("i1").map { it.mailbox })
        model.setCategoryStyle("i1", CategoryStyle.OFF)
        assertTrue(model.state.value.splits("i1").isEmpty())
    }

    @Test fun aCategoryNoLongerThereFallsBackToTheInbox() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.divide("g1")
        val model = FakeEngine.model(engine, this)
        model.start()
        model.selectSplit(InboxSplit.PROMOTIONS)
        advanceUntilIdle()
        assertEquals(InboxSplit.PROMOTIONS.mailbox, model.state.value.inboxMailbox)
        model.setCategoryStyle("g1", CategoryStyle.OFF)
        advanceUntilIdle()
        assertNull(model.state.value.shownSplit)
        assertEquals(Mailbox.Inbox, model.state.value.inboxMailbox)
        assertNotNull(model.state.value.listings[ListingKey("g1", Mailbox.Inbox)])
    }

    @Test fun aRefusedChangeIsSaidAndNotShown() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        engine.fail("setCategoryStyle", NimbraException.Invalid("No."))
        model.setCategoryStyle("i1", CategoryStyle.CATEGORIES)
        assertNotNull(model.state.value.alert)
        assertTrue(model.state.value.splits("i1").isEmpty())
    }

    @Test fun choosingAStyleNeverSortsOnGmail() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        for (style in CategoryStyle.entries) model.setCategoryStyle("g1", style)
        model.setImportantOnly("g1", true)
        assertFalse(engine.calls.any { it.startsWith("setSortOnGmail") })
        // Not for an account that is not Gmail's, either.
        model.setSortsOnGmail("i1", true)
        assertFalse(engine.calls.any { it.startsWith("setSortOnGmail") })
        model.setSortsOnGmail("g1", true)
        assertEquals(listOf("setSortOnGmail g1 true"), engine.calls.filter { it.startsWith("setSortOnGmail") })
    }

    @Test fun importantOnlyIsTheAccountsOwn() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.setImportantOnly("g1", true)
        assertTrue(model.state.value.categories.getValue("g1").importantOnly)
        assertFalse(model.state.value.categories.getValue("i1").importantOnly)
    }

    @Test fun aSenderIsPutInACategoryAndTheToastClaimsNoMoveOnGmail() = runTest {
        for ((account, onGmail) in listOf(gmail to true, imap to false)) {
            val engine = FakeEngine(listOf(account))
            engine.categories[account.id] = InboxCategories(CategoryStyle.CATEGORIES, onGmail, false, choices)
            engine.cached[ListingKey(account.id, Mailbox.Inbox)] = listOf(row("t1"))
            val model = FakeEngine.model(engine, this)
            model.start()
            advanceUntilIdle()
            val key = ThreadKey(account.id, "t1")
            assertTrue(model.state.value.sortsSender(key))
            val sorting = model.senderSorting(key)!!
            assertEquals("mira@example.com", sorting.address)
            assertNull(sorting.chosen)
            model.chooseCategory(sorting, InboxCategory.NEWSLETTERS)
            assertEquals(Toast.What.SenderSorted("Mira", InboxCategory.NEWSLETTERS, onGmail, CategoryStyle.CATEGORIES), model.state.value.toast?.what)
            assertEquals(InboxCategory.NEWSLETTERS, model.senderSorting(key)!!.chosen)
            model.chooseCategory(sorting, null)
            assertNull(model.senderSorting(key)!!.chosen)
        }
    }

    @Test fun aRefusedSenderIsNotSaidToBeMoved() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.categories["i1"] = InboxCategories(CategoryStyle.CATEGORIES, false, false, choices)
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = FakeEngine.model(engine, this)
        model.start()
        val sorting = model.senderSorting(ThreadKey("i1", "t1"))!!
        engine.fail("chooseSenderCategory", NimbraException.Offline())
        model.chooseCategory(sorting, InboxCategory.PEOPLE)
        assertNull(model.state.value.toast)
    }

    @Test fun aCategoryCountsItsOwnLabels() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.divide("g1")
        engine.counts["g1"] = listOf(LabelCount("INBOX", 9u, 20u), LabelCount("CATEGORY_PROMOTIONS", 4u, 8u), LabelCount("CATEGORY_UPDATES", 2u, 3u))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        assertEquals(4, model.state.value.count(InboxSplit.PROMOTIONS.mailbox, "g1"))
        assertEquals(9, model.state.value.count(Mailbox.Inbox, "g1"))
    }

    @Test fun onceReadTheNextBoxWithUnreadMailIsOffered() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.counts["g1"] = listOf(LabelCount("CATEGORY_PERSONAL", 0u, 3u), LabelCount("CATEGORY_UPDATES", 0u, 2u), LabelCount("CATEGORY_PROMOTIONS", 5u, 5u))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        model.setCategoryStyle("g1", CategoryStyle.CATEGORIES)
        advanceUntilIdle()
        // Notifications has none: past it.
        assertEquals(InboxSplit.PROMOTIONS, model.state.value.copy(split = InboxSplit.PRIMARY).nextUnreadSplit)
        assertNull(model.state.value.copy(split = InboxSplit.PROMOTIONS).nextUnreadSplit)
    }

    @Test fun anAccountRemovedLeavesNoChoiceBehind() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.setCategoryStyle("i1", CategoryStyle.CATEGORIES)
        model.removeAccountNow("i1")
        assertNull(model.state.value.categories["i1"])
    }
}
