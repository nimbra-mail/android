package com.riangle.nimbra.model

import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A thread's notification goes once it is read: here, or elsewhere (iOS: ReadNotificationsTests). */
class ReadNotificationsTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val now = 1_800_000_000_000

    private suspend fun signedIn(rows: List<ThreadRow>, scope: TestScope): Triple<AppModel, FakeNotifier, NotifyEngine> {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.base.cached[inbox] = rows
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, scope, notifier, now = { now })
        model.start()
        model.loadNotificationSettings()
        return Triple(model, notifier, engine)
    }

    @Test fun readingAThreadHereTakesItsNotificationAway() = runTest {
        val (model, notifier, _) = signedIn(listOf(FakeEngine.row("a", unread = true), FakeEngine.row("b", unread = true)), this)
        notifier.delivered += listOf("acct:g1:a", "acct:g1:b")
        model.withdrawNotifications(setOf(ThreadKey("g1", "a")))
        assertEquals(setOf("acct:g1:b"), notifier.delivered)
    }

    @Test fun readDoneSnoozedOrMovedHereTakesItsNotificationAway() = runTest {
        val (model, notifier, engine) = signedIn(
            listOf(FakeEngine.row("a", unread = true), FakeEngine.row("b", unread = true), FakeEngine.row("c", unread = true)),
            this,
        )
        notifier.delivered += listOf("acct:g1:a", "acct:g1:b", "acct:g1:c")
        model.markRead(ThreadKey("g1", "a"))
        assertEquals(setOf("acct:g1:b", "acct:g1:c"), notifier.delivered)
        model.markDone(ThreadKey("g1", "b"))
        assertEquals(setOf("acct:g1:c"), notifier.delivered)
        model.snooze(ThreadKey("g1", "c"), now + 3_600_000)
        assertTrue(notifier.delivered.isEmpty())
        assertTrue("apply a MARK_READ" in engine.base.calls && "apply b DONE" in engine.base.calls)
    }

    @Test fun starringLeavesTheNotificationAndARefusalKeepsIt() = runTest {
        val (model, notifier, engine) = signedIn(listOf(FakeEngine.row("a", unread = true)), this)
        notifier.delivered += "acct:g1:a"
        model.toggleStar(ThreadKey("g1", "a"))
        assertEquals(setOf("acct:g1:a"), notifier.delivered)
        engine.fail("apply", NimbraException.NotFound())
        model.markDone(ThreadKey("g1", "a"))
        assertEquals(setOf("acct:g1:a"), notifier.delivered)
        // Refused: listed again where it was.
        assertEquals(listOf("a"), model.state.value.inboxListing?.threads?.map { it.id })
    }

    @Test fun readElsewhereGoesAfterTheInboxIsCurrent() = runTest {
        val (model, notifier, engine) = signedIn(
            listOf(
                FakeEngine.row("read", unread = false), FakeEngine.row("unread", unread = true),
                FakeEngine.row("back", unread = false), FakeEngine.row("reply", unread = false),
            ),
            this,
        )
        notifier.delivered += listOf("acct:g1:read", "acct:g1:unread", "acct:g1:back", "acct:g1:reply", "acct:g1:older")
        // Not listed (the inbox keeps its newest), unread further down: it stays.
        engine.remote["g1"] = mapOf("older" to FakeEngine.row("older", unread = true))
        notifier.returns += "acct:g1:back"
        // Shown after the inbox was last brought up to date: the reply is not listed yet.
        notifier.shownAt["acct:g1:reply"] = Long.MAX_VALUE

        // Never brought up to date: nothing is known to be read.
        model.upkeep.inboxCurrentSince.clear()
        model.withdrawReadNotifications()
        assertEquals(5, notifier.delivered.size)

        model.refresh(inbox)
        model.withdrawReadNotifications()
        assertEquals(setOf("acct:g1:unread", "acct:g1:back", "acct:g1:reply", "acct:g1:older"), notifier.delivered)
        assertTrue("refreshMailbox g1 inbox" in engine.base.calls)
    }

    @Test fun mailNotListedGoesOnceReadArchivedOrDeletedElsewhere() = runTest {
        val (model, notifier, engine) = signedIn(listOf(FakeEngine.row("listed", unread = true)), this)
        notifier.delivered += listOf("acct:g1:read", "acct:g1:archived", "acct:g1:deleted", "acct:g1:unread", "acct:g1:listed")
        engine.remote["g1"] = mapOf(
            "read" to FakeEngine.row("read", unread = false),
            "archived" to FakeEngine.row("archived", unread = true, labels = emptyList()),
            "unread" to FakeEngine.row("unread", unread = true),
        )
        model.refresh(inbox)
        model.withdrawReadNotifications()
        assertEquals(setOf("acct:g1:unread", "acct:g1:listed"), notifier.delivered)
        // Only the threads the inbox does not list are asked about, in one call.
        val asked = engine.base.calls.filter { it.startsWith("summaries g1 ") }
        assertEquals(1, asked.size)
        assertEquals(setOf("read", "archived", "deleted", "unread"), asked.single().removePrefix("summaries g1 ").split(",").toSet())
    }

    @Test fun whenTheAccountCannotBeAskedTheNotificationsStay() = runTest {
        val (model, notifier, engine) = signedIn(emptyList(), this)
        notifier.delivered += "acct:g1:gone"
        engine.fail("threadSummaries", NimbraException.Offline())
        model.refresh(inbox)
        model.withdrawReadNotifications()
        assertEquals(setOf("acct:g1:gone"), notifier.delivered)
    }

    @Test fun inTheBackgroundTheInboxIsBroughtUpToDateFirst() = runTest {
        val (model, notifier, engine) = signedIn(listOf(FakeEngine.row("a", unread = true)), this)
        notifier.delivered += "acct:g1:a"
        // Read on another device since.
        engine.base.pages[inbox] = ThreadPage(listOf(FakeEngine.row("a", unread = false)), null)
        engine.base.cached[inbox] = listOf(FakeEngine.row("a", unread = false))
        model.withdrawReadNotificationsInBackground()
        assertTrue(notifier.delivered.isEmpty())
    }
}
