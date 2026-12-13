package com.riangle.nimbra.model

import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.AvatarSourceId
import com.riangle.nimbra.core.ImageKind
import com.riangle.nimbra.core.SenderPicture
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import java.util.concurrent.Semaphore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sender's picture on a new-mail notification: who a notification is from, which picture it
 * gets (own, kept, then the sources), and none for mail that failed its checks (iOS:
 * NotificationPicturesTests).
 */
class NotificationPicturesTest {
    private fun row(id: String, from: String?, authenticity: Authenticity = Authenticity.UNKNOWN): ThreadRow =
        FakeEngine.row(id, unread = true).copy(sender = "Ben", senderAddress = from, authenticity = authenticity)

    /** An engine with Settings' answers and notifications' both: the pictures, and what the next check finds. */
    private class Both(val pictures: SettingsEngine, val notify: NotifyEngine) : MailEngine by notify {
        override fun cachedSenderPictures(requests: List<com.riangle.nimbra.core.SenderPictureRequest>) = pictures.cachedSenderPictures(requests)
        override fun senderPicture(address: String, authenticity: Authenticity, pixels: UInt) = pictures.senderPicture(address, authenticity, pixels)
        override fun ownPicture(address: String, held: com.riangle.nimbra.core.MailHeld) = pictures.ownPicture(address, held)
    }

    private fun engines(): Both {
        val base = FakeEngine(listOf(FakeEngine.gmail))
        return Both(SettingsEngine(base), NotifyEngine(base))
    }

    private suspend fun checked(
        engine: Both,
        rows: List<ThreadRow>,
        scope: TestScope,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Unconfined,
        sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    ): FakeNotifier {
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val app = settingsModel(engine, scope, notifier = notifier, dispatcher = dispatcher, sleep = sleep)
        app.start()
        app.state.first { it.phase == Phase.SignedIn }
        app.loadNotificationSettings()
        app.checkForNewMail(canAsk = true)
        engine.notify.changes["g1"] = NotifyEngine.news(emptyList(), more = 1u).copy(named = rows, newUnreadInbox = rows.map { it.id })
        app.checkForNewMail(canAsk = true)
        return notifier
    }

    @Test fun aThreadsNotificationNamesItsSenderTheSummaryNoOne() {
        val rows = listOf(row("a", "Ben@Shop.com ", Authenticity.PASS), row("b", null))
        val notes = MailNotification.newMail(NotifyEngine.news(emptyList(), more = 1u).copy(named = rows), "g1", muted = false, sound = true)
        assertEquals(MailNotification.From("Ben", "Ben@Shop.com", Authenticity.PASS), notes[0].sender)
        // No address (a row kept before rows had one), and the summary of the rest.
        assertNull(notes[1].sender)
        assertNull(notes[2].sender)
        assertTrue(notes.all { it.picture == null })
    }

    @Test fun newMailWearsItsSendersPicture() = runTest {
        val engine = engines()
        engine.pictures.pictures["ben@shop.com"] = SenderPicture(SettingsEngine.png, ImageKind.PNG, AvatarSourceId.BUSINESS)
        val notifier = checked(engine, listOf(row("a", "ben@shop.com", Authenticity.PASS)), this)
        assertNotNull(notifier.shown.first { it.thread == "a" }.picture)
        assertEquals(listOf(NOTIFICATION_PICTURE_PIXELS), engine.pictures.pictureRequests.map { it.pixels })
        // The summary has no one to show.
        assertNull(notifier.shown.first { it.thread == null }.picture)
    }

    @Test fun aKeptPictureAsksNothingOfTheNetwork() = runTest {
        val engine = engines()
        engine.pictures.keptPictures["ben@shop.com"] = SenderPicture(SettingsEngine.png, ImageKind.PNG, AvatarSourceId.GRAVATAR)
        val notifier = checked(engine, listOf(row("a", "ben@shop.com")), this)
        assertNotNull(notifier.shown.first().picture)
        assertTrue(engine.pictures.pictureRequests.isEmpty())
    }

    @Test fun aSlowPictureNeverHoldsTheNotificationBack() = runTest {
        // A source that does not answer (a slow site): the notification is posted first.
        val engine = engines()
        val gate = Semaphore(0)
        engine.pictures.pictures["ben@shop.com"] = SenderPicture(SettingsEngine.png, ImageKind.PNG, AvatarSourceId.GRAVATAR)
        engine.pictures.pictureGate = gate
        // The wait passes at once; the engine is on threads of its own.
        val notifier = checked(engine, listOf(row("a", "ben@shop.com", Authenticity.PASS)), this, Dispatchers.IO, sleep = {})
        assertEquals("acct:g1:a", notifier.shown.first().id)
        assertNull(notifier.shown.first().picture)
        gate.release(10)
    }

    @Test fun mailThatFailedItsChecksGetsNoPicture() = runTest {
        val engine = engines()
        engine.pictures.pictures["ben@shop.com"] = SenderPicture(SettingsEngine.png, ImageKind.PNG, AvatarSourceId.GRAVATAR)
        val notifier = checked(engine, listOf(row("a", "ben@shop.com", Authenticity.FAIL)), this)
        assertEquals(listOf("acct:g1:a", "acct:g1:more"), notifier.shown.map { it.id })
        assertTrue(notifier.shown.all { it.picture == null })
        assertTrue(engine.pictures.pictureRequests.isEmpty())
    }

    @Test fun noPictureFoundShowsTheNotificationAsBefore() = runTest {
        val engine = engines()
        val notifier = checked(engine, listOf(row("a", "ben@shop.com", Authenticity.PASS)), this)
        assertEquals("acct:g1:a", notifier.shown.first().id)
        assertNull(notifier.shown.first().picture)
    }

    @Test fun theUsersOwnAddressWearsTheirAccountPicture() = runTest {
        val engine = engines()
        engine.pictures.keptPhotos["g1"] = SettingsEngine.png
        val notifier = checked(engine, listOf(row("a", "ana@gmail.com", Authenticity.PASS)), this)
        assertNotNull(notifier.shown.first().picture)
        assertTrue(engine.pictures.pictureRequests.isEmpty())
    }
}
