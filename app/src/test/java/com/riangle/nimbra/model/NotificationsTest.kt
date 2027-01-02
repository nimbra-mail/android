package com.riangle.nimbra.model

import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NoteText
import com.riangle.nimbra.background.NotificationButton
import com.riangle.nimbra.background.NotificationId
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.NotificationResponder
import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SyncResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** New mail, snoozes coming back, the badge, the permission flow and the answers to a notification (iOS: NotificationsTests). */
class NotificationsTest {
    private val gmail = FakeEngine.gmail
    private val imap = FakeEngine.imap

    private suspend fun signedIn(engine: NotifyEngine, scope: TestScope, permission: NotificationPermission = NotificationPermission.Allowed): Pair<AppModel, FakeNotifier> {
        val notifier = FakeNotifier().apply { status = permission }
        val model = notifyingModel(engine, scope, notifier)
        model.start()
        model.loadNotificationSettings()
        return model to notifier
    }

    // Rules

    @Test fun threeNamedThenACount() {
        val notes = MailNotification.newMail(NotifyEngine.news(listOf("a", "b", "c"), more = 2u), "g1", muted = false, sound = true)
        assertEquals(listOf("acct:g1:a", "acct:g1:b", "acct:g1:c", "acct:g1:more"), notes.map { it.id })
        assertEquals(NoteText.Verbatim("Ben"), notes[0].title)
        assertEquals("Subject a", notes[0].subtitle)
        assertEquals(NoteText.Verbatim("Snippet"), notes[0].body)
        assertTrue(notes[0].hasActions && notes[0].group == "acct:g1" && notes[0].sound)
        assertEquals(NoteText.MoreNew(2), notes[3].body)
        assertFalse(notes[3].hasActions)
        val one = MailNotification.newMail(NotifyEngine.news(emptyList(), more = 1u), "g1", muted = false, sound = false)
        assertEquals(listOf<NoteText>(NoteText.MoreNew(1)), one.map { it.body })
        assertTrue(one.none { it.sound })
    }

    @Test fun nothingWhenOffOrTheAccountIsSwitchedOff() {
        assertTrue(MailNotification.newMail(NotifyEngine.news(listOf("a"), notify = false), "g1", muted = false, sound = true).isEmpty())
        assertTrue(MailNotification.newMail(NotifyEngine.news(listOf("a")), "g1", muted = true, sound = true).isEmpty())
    }

    @Test fun idsReadBackAsTheMacWritesThem() {
        assertEquals("g1", NotificationId.parse("acct:g1:t1")?.account)
        assertEquals("t1", NotificationId.parse("acct:g1:t1")?.thread)
        assertNull(NotificationId.parse("acct:g1:more")!!.thread)
        assertNull(NotificationId.parse("test"))
        assertNull(NotificationId.parse("acct::t"))
    }

    @Test fun aSnoozeComesBackAsBackFromSnoozeAndAReminderAsNoReplyYet() {
        val back = MailNotification.snoozeReturn(NotifyEngine.snoozed("s", "g1", 0), "g1", sound = true)
        assertEquals(NoteText.BackFromSnooze, back.title)
        assertEquals(NoteText.Verbatim("Subject s"), back.body)
        assertTrue(back.isReturn)
        assertEquals(NoteText.NoReplyYet, MailNotification.snoozeReturn(NotifyEngine.snoozed("r", "g1", 0, reminder = true), "g1", sound = true).title)
    }

    // New mail

    @Test fun newMailNotifiesWhatTheEngineNamesNeverBlockedSenders() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val (model, notifier) = signedIn(engine, this)
        // The first look starts from now: nothing to notify, and the cursor is kept.
        model.checkForNewMail(canAsk = true)
        assertTrue("check g1 -" in engine.base.calls)
        assertTrue(notifier.shown.isEmpty())
        // "blocked" got new mail, but the engine put it away and did not name it.
        engine.changes["g1"] = NotifyEngine.news(listOf("a"), unread = listOf("a", "blocked"))
        model.checkForNewMail(canAsk = true)
        assertTrue("check g1 c-g1" in engine.base.calls)
        assertEquals(listOf("acct:g1:a"), notifier.shown.map { it.id })
        // The next look reads from where this one ended.
        model.checkForNewMail(canAsk = true)
        assertTrue("check g1 c2" in engine.base.calls)
    }

    @Test fun whatWasDecryptedNeverShowsInANotification() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val (model, notifier) = signedIn(engine, this)
        model.checkForNewMail(canAsk = true)
        val sealed = FakeEngine.message("m1").copy(security = MessageSecurity(SecurityScheme.OPEN_PGP, null, EncryptionState.DECRYPTED, false))
        engine.base.kept["a"] = MailThread("a", listOf(sealed))
        engine.base.kept["b"] = MailThread("b", listOf(FakeEngine.message("m2").copy(protectedSubject = "Offer")))
        engine.base.kept["c"] = MailThread("c", listOf(FakeEngine.message("m3")))
        engine.changes["g1"] = NotifyEngine.news(listOf("a", "b", "c"), unread = listOf("a", "b", "c"))
        model.checkForNewMail(canAsk = true)
        val shown = notifier.shown.associateBy { it.thread }
        assertEquals(NoteText.EncryptedMessage, shown["a"]!!.body)
        assertEquals("", shown["a"]!!.subtitle)
        assertEquals(NoteText.EncryptedMessage, shown["b"]!!.body)
        assertTrue(shown["c"]!!.body is NoteText.Verbatim)
        // A thread that cannot be looked at says no more than one that is encrypted.
        engine.base.failing["cachedThread"] = NimbraException.Failed("no")
        engine.changes["g1"] = NotifyEngine.news(listOf("d"), unread = listOf("d"))
        model.checkForNewMail(canAsk = true)
        assertEquals(NoteText.EncryptedMessage, notifier.shown.last().body)
    }

    @Test fun anEncryptedSnoozeComesBackWithoutItsSubject() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val sealed = FakeEngine.message("m1").copy(security = MessageSecurity(SecurityScheme.OPEN_PGP, null, EncryptionState.DECRYPTED, false))
        engine.base.kept["a"] = MailThread("a", listOf(sealed))
        engine.base.snoozedThreads["g1"] = listOf(NotifyEngine.snoozed("a", "g1", 1_800_000_000_000 + 3_600_000))
        val (model, notifier) = signedIn(engine, this)
        model.scheduleSnoozeReturns()
        val back = notifier.pending.values.single()
        assertEquals(NoteText.BackFromSnooze, back.title)
        assertEquals(NoteText.EncryptedMessage, back.body)
    }

    @Test fun aSnoozeNotKeptHereNamesItsSenderNotItsSubject() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        engine.base.kept["b"] = MailThread("b", listOf(FakeEngine.message("m2")))
        engine.base.snoozedThreads["g1"] = listOf("a", "b").map { NotifyEngine.snoozed(it, "g1", 1_800_000_000_000 + 3_600_000) }
        val (model, notifier) = signedIn(engine, this)
        model.scheduleSnoozeReturns()
        val back = notifier.pending.values.associateBy { it.thread }
        // Its messages are gone, so its subject may be one that was decrypted.
        assertEquals(NoteText.Verbatim("Ben"), back["a"]!!.body)
        assertEquals(NoteText.Verbatim("Subject b"), back["b"]!!.body)
    }

    @Test fun soundFollowsPreferencesAndAnAccountCanBeSwitchedOff() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        engine.settings = engine.settings.copy(notificationSound = false)
        val (model, notifier) = signedIn(engine, this)
        engine.changes["g1"] = NotifyEngine.news(listOf("a"))
        model.checkForNewMail(canAsk = true)
        assertEquals(listOf(false), notifier.shown.map { it.sound })

        model.setNotifies(false, "g1")
        assertFalse(model.state.value.notifies("g1"))
        assertTrue("mute g1 true" in engine.base.calls)
        engine.changes["g1"] = NotifyEngine.news(listOf("b"))
        model.checkForNewMail(canAsk = true)
        assertEquals(1, notifier.shown.size)
    }

    // Every folder (Notify about: All folders)

    @Test fun withAllFoldersTheCheckNotifiesFiledMailWithTheInboxs() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.settings = engine.settings.copy(notifyAllFolders = true)
        val (model, notifier) = signedIn(engine, this)
        val t1 = FakeEngine.row("t1", unread = true)
        val f1 = FakeEngine.row("f1", unread = true, labels = listOf("Receipts"))
        // The engine named t1 and f1, counted one more filed, and left the blocked sender's out.
        engine.changes["i1"] = SyncResult(
            cursor = "c2", changedThreads = listOf("t1", "f1", "f2", "blocked"), newUnreadInbox = listOf("t1"),
            named = listOf(t1, f1), moreNew = 1u, notify = true, expired = false, newUnreadElsewhere = listOf("f1", "f2"),
        )
        model.checkForNewMail(canAsk = false)
        assertEquals(listOf("acct:i1:t1", "acct:i1:f1", "acct:i1:more"), notifier.shown.map { it.id })
        // The same look and buttons as the inbox's, marked as filed outside the inbox.
        assertEquals(MailNotification.thread(f1, "i1", sound = true).copy(elsewhere = true), notifier.shown[1])
        assertEquals(listOf(false, true, false), notifier.shown.map { it.elsewhere })
        assertTrue(notifier.shown[1].hasActions)
        assertEquals(NoteText.MoreNew(1), notifier.shown.last().body)
    }

    @Test fun filedMailOfASwitchedOffAccountShowsNothing() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.settings = engine.settings.copy(notifyAllFolders = true)
        val (model, notifier) = signedIn(engine, this)
        model.setNotifies(false, "i1")
        engine.changes["i1"] = SyncResult(
            cursor = "c2", changedThreads = listOf("f1"), newUnreadInbox = emptyList(),
            named = listOf(FakeEngine.row("f1", unread = true, labels = listOf("Receipts"))), moreNew = 0u,
            notify = true, expired = false, newUnreadElsewhere = listOf("f1"),
        )
        model.checkForNewMail(canAsk = false)
        assertTrue(notifier.shown.isEmpty())
    }

    @Test fun aBackgroundRefreshNotifiesFiledMailToo() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        engine.settings = engine.settings.copy(notifyAllFolders = true)
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, this, notifier)
        val f1 = FakeEngine.row("f1", unread = true, labels = listOf("Label_1"))
        engine.changes["g1"] = SyncResult(
            cursor = "c2", changedThreads = listOf("f1"), newUnreadInbox = emptyList(), named = listOf(f1),
            moreNew = 0u, notify = true, expired = false, newUnreadElsewhere = listOf("f1"),
        )
        model.runBackgroundRefresh()
        assertEquals(listOf("acct:g1:f1"), notifier.shown.map { it.id })
    }

    @Test fun oneCheckAtATime() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val (model, _) = signedIn(engine, this)
        model.upkeep.store.checking.set(true)
        model.checkForNewMail(canAsk = true)
        assertFalse(engine.base.calls.any { it.startsWith("check ") })
    }

    // Permission

    @Test fun theFirstNewMailAsksOnceThenTheSystemPrompt() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val (model, notifier) = signedIn(engine, this, NotificationPermission.NotAsked)
        assertFalse(model.state.value.notifications.isAsking)

        // In the background it never asks.
        engine.changes["g1"] = NotifyEngine.news(listOf("a"))
        model.checkForNewMail(canAsk = false)
        assertFalse(model.state.value.notifications.isAsking)

        engine.changes["g1"] = NotifyEngine.news(listOf("b"))
        model.checkForNewMail(canAsk = true)
        assertTrue(model.state.value.notifications.isAsking)
        assertTrue(notifier.shown.isEmpty())
        assertEquals(0, notifier.requests)

        model.turnOnNotifications()
        assertEquals(1, notifier.requests)
        assertEquals(NotificationPermission.Allowed, model.state.value.notifications.permission)
        assertFalse(model.state.value.notifications.isAsking)
        assertTrue(model.upkeep.store.asked)
    }

    @Test fun notNowDoesNotAskAgain() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val (model, notifier) = signedIn(engine, this, NotificationPermission.NotAsked)
        engine.changes["g1"] = NotifyEngine.news(listOf("a"))
        model.checkForNewMail(canAsk = true)
        model.notNowNotifications()
        assertFalse(model.state.value.notifications.isAsking)
        engine.changes["g1"] = NotifyEngine.news(listOf("b"))
        model.checkForNewMail(canAsk = true)
        assertFalse(model.state.value.notifications.isAsking)
        assertEquals(0, notifier.requests)
    }

    // Snoozes

    @Test fun wakingNotifiesWhatCameBackAndTakesBackAnsweredReminders() = runTest {
        val now = 1_800_000_000_000
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        val (model, notifier) = signedIn(engine, this)
        val back = NotifyEngine.snoozed("back", "i1", now - 1)
        val answered = NotifyEngine.snoozed("answered", "i1", now - 1, reminder = true)
        val later = NotifyEngine.snoozed("later", "i1", now + 60_000)
        engine.base.snoozedThreads["i1"] = listOf(back, answered, later)
        engine.waking["i1"] = listOf(back)
        // The reminder was answered: the engine drops it without bringing it back.
        engine.dropping["i1"] = listOf("answered")
        notifier.delivered += "acct:i1:answered"

        model.wakeDueSnoozes()
        assertEquals(listOf("acct:i1:back"), notifier.shown.map { it.id })
        assertEquals(NoteText.BackFromSnooze, notifier.shown.single().title)
        assertFalse("acct:i1:answered" in notifier.delivered)
        assertEquals(listOf(later), model.state.value.snoozes["i1"])
    }

    @Test fun returnsAreTheSnoozesAheadSoonestFirstWithinTheLimit() {
        val now = 1_800_000_000_000
        val snoozed = listOf(
            "g1" to NotifyEngine.snoozed("later", "g1", now + 7_200_000),
            "g1" to NotifyEngine.snoozed("past", "g1", now - 1),
            "g1" to NotifyEngine.snoozed("soon", "g1", now + 60_000, reminder = true),
            "i1" to NotifyEngine.snoozed("muted", "i1", now + 60_000),
        )
        val returns = MailNotification.returns(snoozed, now, muted = setOf("i1"), sound = true, limit = 2)
        assertEquals(listOf("acct:g1:soon", "acct:g1:later"), returns.map { it.id })
        assertEquals(NoteText.NoReplyYet, returns[0].title)
        assertEquals(NoteText.BackFromSnooze, returns[1].title)
        assertEquals(NoteText.Verbatim("Subject later"), returns[1].body)
        assertEquals(now + 60_000, returns[0].fireAtMs)
        assertTrue(returns.all { it.isReturn })
        assertEquals(64, MailNotification.RETURNS_LIMIT)
    }

    @Test fun snoozeReturnsAreScheduledAndKeptInStep() = runTest {
        val now = 1_800_000_000_000
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        engine.base.snoozedThreads["g1"] = listOf(NotifyEngine.snoozed("a", "g1", now + 3_600_000))
        val (model, notifier) = signedIn(engine, this)
        model.scheduleSnoozeReturns()
        assertEquals(listOf("acct:g1:a"), notifier.pending.keys.toList())
        assertEquals(now + 3_600_000, notifier.pending["acct:g1:a"]?.fireAtMs)
        assertTrue(notifier.shown.isEmpty())

        // Unsnoozed: its return goes too.
        engine.base.snoozedThreads["g1"] = emptyList()
        model.scheduleSnoozeReturns()
        assertTrue(notifier.pending.isEmpty())

        // The account switched off: nothing waits for it.
        engine.base.snoozedThreads["g1"] = listOf(NotifyEngine.snoozed("b", "g1", now + 60_000))
        model.setNotifies(false, "g1")
        assertTrue(notifier.pending.isEmpty())
        model.setNotifies(true, "g1")
        assertEquals(listOf("acct:g1:b"), notifier.pending.keys.toList())

        // Notifications off in Preferences: nothing waits.
        engine.settings = engine.settings.copy(notifications = false)
        model.notificationPreferencesChanged()
        assertTrue(notifier.pending.isEmpty())
    }

    @Test fun wakingShowsOnlyReturnsThatDidNotShowAndTakesBackAnsweredReminders() = runTest {
        var now = 1_800_000_000_000
        val soon = now + 60_000
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val scheduled = NotifyEngine.snoozed("scheduled", "g1", soon)
        val late = NotifyEngine.snoozed("late", "g1", soon)
        val answered = NotifyEngine.snoozed("answered", "g1", soon, reminder = true)
        engine.base.snoozedThreads["g1"] = listOf(scheduled, late, answered)
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, this, notifier, now = { now })
        model.start()
        model.loadNotificationSettings()
        model.scheduleSnoozeReturns()
        assertEquals(3, notifier.pending.size)

        // Their time comes: two alarms go off; the late one's has not yet (the phone dozes).
        now += 120_000
        for (id in listOf("acct:g1:scheduled", "acct:g1:answered")) {
            notifier.post(notifier.pending.remove(id)!!.copy(fireAtMs = null))
        }
        // One the app never scheduled is due too.
        val unscheduled = NotifyEngine.snoozed("unscheduled", "g1", soon)
        engine.base.snoozedThreads["g1"] = engine.base.snoozedThreads["g1"].orEmpty() + unscheduled
        engine.waking["g1"] = listOf(scheduled, late, unscheduled)
        // Somebody replied to the reminder's thread: the engine drops it without waking it.
        engine.dropping["g1"] = listOf("answered")
        notifier.shown.clear()
        model.wakeDueSnoozes()

        assertTrue("wakeDue g1" in engine.base.calls)
        // The one that showed is not shown again; the late one shows now, its alarm taken back.
        assertEquals(listOf("acct:g1:late", "acct:g1:unscheduled"), notifier.shown.map { it.id })
        assertTrue(notifier.pending.isEmpty())
        assertFalse("acct:g1:answered" in notifier.delivered)
        assertTrue(model.upkeep.store.scheduledReturns.isEmpty())
    }

    @Test fun theMutesKeptOnThePhoneMoveToTheEngineOnce() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail, imap)))
        val model = notifyingModel(engine, this)
        val store = model.upkeep.store
        store.keptMutes = setOf("i1", "gone")
        model.start()
        assertNull(store.keptMutes)
        assertEquals(listOf("mute i1 true"), engine.base.calls.filter { it.startsWith("mute") })
        assertFalse(model.state.value.notifies("i1"))
        assertTrue(model.state.value.notifies("g1"))
        // Unmuted since: never muted again from the phone's old list.
        model.setNotifies(true, "i1")
        model.reloadAccounts()
        assertTrue(model.state.value.notifies("i1"))
    }

    @Test fun aMuteTheEngineCouldNotTakeWaitsForTheNextStart() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail, imap)))
        engine.base.failing["mute"] = NimbraException.Failed("Disk full")
        val model = notifyingModel(engine, this)
        model.upkeep.store.keptMutes = setOf("i1")
        model.start()
        assertEquals(setOf("i1"), model.upkeep.store.keptMutes)
        engine.base.failing.clear()
        model.reloadAccounts()
        assertNull(model.upkeep.store.keptMutes)
        assertFalse(model.state.value.notifies("i1"))
    }

    @Test fun aRefusedMuteGoesBackAndSaysWhy() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        val (model, _) = signedIn(engine, this)
        engine.base.fail("mute", NimbraException.Failed("Disk full"))
        model.setNotifies(false, "g1")
        assertTrue(model.state.value.notifies("g1"))
        assertNotNull(model.state.value.alert)
    }

    /**
     * Three unread in the inbox, one marked done: what Undo starts from. The engine counts the
     * inbox again when the server takes a change, not when it waits offline.
     */
    private suspend fun threeUnreadThenDone(scope: TestScope, outcome: ActionOutcome = ActionOutcome.DONE): Undoing {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf("a", "b", "c").map { FakeEngine.row(it, unread = true) }
        count(3, engine)
        val (model, notifier) = signedIn(engine, scope)
        model.updateBadge()
        assertEquals(3, model.state.value.inboxUnread("i1"))
        if (outcome == ActionOutcome.DONE) count(2, engine)
        engine.base.outcome = outcome
        return Undoing(model, engine, notifier, model.markDoneFromThread(ThreadKey("i1", "a"))!!)
    }

    private data class Undoing(val model: AppModel, val engine: NotifyEngine, val notifier: FakeNotifier, val removal: Removal)

    private fun count(unread: Int, engine: NotifyEngine) {
        engine.base.counts["i1"] = listOf(LabelCount("INBOX", unread.toUInt(), unread.toUInt()))
        engine.badge = unread.toUInt()
    }

    @Test fun undoOfDoneCountsTheThreadAgain() = runTest {
        val (model, engine, notifier, removal) = threeUnreadThenDone(this)
        assertEquals(2, model.state.value.inboxUnread("i1"))
        count(3, engine)
        model.undo(removal)
        assertEquals(3, model.state.value.inboxUnread("i1"))
        assertEquals(3, notifier.badge)
    }

    @Test fun undoOfflineCountsTheThreadAgain() = runTest {
        val (model, engine, notifier, removal) = threeUnreadThenDone(this)
        engine.base.outcome = ActionOutcome.QUEUED
        // The engine counts back an Undo that waits.
        count(3, engine)
        model.undo(removal)
        assertEquals(3, model.state.value.inboxUnread("i1"))
        assertEquals(3, notifier.badge)
    }

    @Test fun undoOfADoneThatNeverWentOutLeavesTheCount() = runTest {
        val (model, _, _, removal) = threeUnreadThenDone(this, ActionOutcome.QUEUED)
        assertEquals(3, model.state.value.inboxUnread("i1"))
        model.undo(removal)
        assertEquals(3, model.state.value.inboxUnread("i1"))
    }

    @Test fun aRefusedUndoLeavesTheCount() = runTest {
        val (model, engine, _, removal) = threeUnreadThenDone(this)
        engine.fail("apply", NimbraException.Failed("No."))
        model.undo(removal)
        assertEquals(2, model.state.value.inboxUnread("i1"))
    }

    @Test fun removingAnAccountForgetsItsNotifications() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail, imap)))
        val (model, _) = signedIn(engine, this)
        val store = model.upkeep.store
        store.setCursor("c9", "i1")
        store.keptMutes = setOf("i1", "g1")
        store.scheduledReturns = setOf("acct:i1:a", "acct:g1:b")
        model.removeAccountNow("i1")
        assertNull(store.cursor("i1"))
        // The other's mute is the engine's by now.
        assertNull(store.keptMutes)
        assertEquals(listOf("mute g1 true"), engine.base.calls.filter { it.startsWith("mute") })
        assertEquals(setOf("acct:g1:b"), store.scheduledReturns)
    }

    // Badge

    @Test fun theBadgeIsTheEnginesCount() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        engine.badge = 7u
        val (model, notifier) = signedIn(engine, this)
        model.updateBadge()
        assertEquals(7, notifier.badge)
    }

    // Answers

    @Test fun doneFromANotificationWakesWhatIsDueThenArchives() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(FakeEngine.row("a"), FakeEngine.row("b"))
        val (model, notifier) = signedIn(engine, this)
        notifier.delivered += "acct:i1:a"

        model.answerNotification("acct:i1:a", NotificationResponder.DONE)
        val calls = engine.base.calls
        val woke = calls.indexOf("wakeDue i1")
        val done = calls.indexOf("apply a DONE")
        assertTrue(woke >= 0 && done > woke)
        assertEquals(listOf("b"), model.state.value.inboxListing?.threads?.map { it.id })
        assertTrue(notifier.delivered.isEmpty())

        model.answerNotification("acct:i1:b", NotificationResponder.MARK_READ)
        assertTrue("apply b MARK_READ" in engine.base.calls)
        // The summary has nothing to act on.
        model.answerNotification("acct:i1:more", NotificationResponder.DONE)
        assertFalse(engine.base.calls.any { it.contains("more") })
    }

    @Test fun deleteFromANotificationMovesItToTrash() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(FakeEngine.row("a"), FakeEngine.row("b"))
        val (model, notifier) = signedIn(engine, this)
        notifier.delivered += "acct:i1:a"

        model.answerNotification("acct:i1:a", NotificationResponder.TRASH)
        assertTrue("apply a TRASH" in engine.base.calls)
        assertEquals(listOf("b"), model.state.value.inboxListing?.threads?.map { it.id })
        assertTrue(notifier.delivered.isEmpty())
    }

    // Buttons

    @Test fun notificationsShowDoneAndMarkReadUntilChosen() = runTest {
        val (model, _) = signedIn(NotifyEngine(FakeEngine(listOf(imap))), this)
        fun shown() = model.state.value.notifications.buttons
        assertEquals(listOf(NotificationButton.Done, NotificationButton.MarkRead), shown())

        model.setNotificationButton(NotificationButton.Trash, true)
        assertEquals(listOf(NotificationButton.Done, NotificationButton.MarkRead, NotificationButton.Trash), shown())
        assertEquals(shown(), model.upkeep.store.buttons)
        model.setNotificationButton(NotificationButton.Done, false)
        assertEquals(listOf(NotificationButton.MarkRead, NotificationButton.Trash), model.upkeep.store.buttons)
        // Turning one on again puts it back in its place.
        model.setNotificationButton(NotificationButton.Done, true)
        assertEquals(listOf(NotificationButton.Done, NotificationButton.MarkRead, NotificationButton.Trash), shown())
        model.setNotificationButton(NotificationButton.MarkRead, false)
        model.setNotificationButton(NotificationButton.Done, false)
        model.setNotificationButton(NotificationButton.Trash, false)
        assertTrue(shown().isEmpty())
        // None at all is a choice too, not the default again.
        assertTrue(model.upkeep.store.buttons.isEmpty())
    }

    @Test fun savedButtonsKeepTheirOrderAndLeaveOutWhatIsUnknown() {
        assertEquals(listOf(NotificationButton.Done, NotificationButton.Trash), NotificationButton.saved(listOf("trash", "snooze", "done", "trash")))
        assertTrue(NotificationButton.saved(emptyList()).isEmpty())
        assertEquals(
            listOf(NotificationButton.Done, NotificationButton.MarkRead, NotificationButton.Trash),
            NotificationButton.setting(NotificationButton.MarkRead, true, listOf(NotificationButton.Trash, NotificationButton.Done)),
        )
        assertTrue(NotificationButton.setting(NotificationButton.Trash, false, listOf(NotificationButton.Trash)).isEmpty())
        // The names kept on the device, as iOS keeps them, and each button's broadcast.
        assertEquals(listOf("done", "read", "trash"), NotificationButton.entries.map { it.saved })
        assertEquals(NotificationButton.Trash, NotificationButton.of(NotificationResponder.TRASH))
        assertNull(NotificationButton.of("something else"))
    }

    @Test fun tappingOpensTheThread() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(FakeEngine.row("a"))
        val (model, _) = signedIn(engine, this)
        model.answerNotification("acct:i1:a", NotificationResponder.OPEN)
        assertEquals(ThreadKey("i1", "a"), model.state.value.notifications.notifiedThread)
        model.notifiedThreadShown()
        assertNull(model.state.value.notifications.notifiedThread)
    }

    @Test fun tappingOpensANewThreadNotListedYetFromTheServer() = runTest {
        // New mail in another category of the inbox, or the app just started by the tap:
        // nothing lists the thread, so it is read from the server and named by the
        // notification's subject.
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        val (model, _) = signedIn(engine, this)
        val key = ThreadKey("i1", "new")
        assertNull(model.state.value.thread(key))
        model.answerNotification("acct:i1:new", NotificationResponder.OPEN, subject = "Lunch on Friday?")
        assertEquals(key, model.state.value.notifications.notifiedThread)
        assertEquals("Lunch on Friday?", model.state.value.thread(key)?.subject)
        assertTrue(model.state.value.opened[key]?.messages?.isNotEmpty() == true)
        assertTrue("read new" in engine.base.calls)
    }

    @Test fun aThreadThatCannotBeReadOpensNothing() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        val (model, _) = signedIn(engine, this)
        engine.fail("readThread", NimbraException.NotFound())
        model.answerNotification("acct:i1:gone", NotificationResponder.OPEN, subject = "Gone")
        assertNull(model.state.value.notifications.notifiedThread)
    }

    @Test fun aTapThatStartsTheAppOpensOnceItIsOpen() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(FakeEngine.row("a"))
        val model = notifyingModel(engine, this)
        model.openNotification("acct:i1:a", "a")
        assertNull(model.state.value.notifications.notifiedThread)
        model.start()
        assertEquals(ThreadKey("i1", "a"), model.state.value.notifications.notifiedThread)
    }
}
