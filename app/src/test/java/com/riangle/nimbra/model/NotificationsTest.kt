package com.riangle.nimbra.model

import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NoteText
import com.riangle.nimbra.background.NotificationId
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.NotificationResponder
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun soundFollowsPreferencesAndAnAccountCanBeSwitchedOff() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail)))
        engine.settings = engine.settings.copy(notificationSound = false)
        val (model, notifier) = signedIn(engine, this)
        engine.changes["g1"] = NotifyEngine.news(listOf("a"))
        model.checkForNewMail(canAsk = true)
        assertEquals(listOf(false), notifier.shown.map { it.sound })

        model.setNotifies(false, "g1")
        assertFalse(model.state.value.notifies("g1"))
        assertEquals(setOf("g1"), model.upkeep.store.muted)
        engine.changes["g1"] = NotifyEngine.news(listOf("b"))
        model.checkForNewMail(canAsk = true)
        assertEquals(1, notifier.shown.size)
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
