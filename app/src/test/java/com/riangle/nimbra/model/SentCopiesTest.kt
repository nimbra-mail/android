package com.riangle.nimbra.model

import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.ScheduledOutcome
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.core.SentCopy
import com.riangle.nimbra.core.UnsentReport
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What became of a sent message's copy in Sent (core's `SentCopy`), and Send later whose server
 * never answered: a quiet note when a copy is not in Sent yet, a scheduled message never sent
 * twice, and the copies an IMAP account kept filed after a check and when Sent opens. No network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SentCopiesTest {
    private val functions = FakeFunctions()
    private var clock = 1_800_000_000_000L

    // Send later whose answer never came

    @Test fun aScheduledMessageThatMayHaveGoneAsksToCheckSentOnce() = runTest {
        val (model, engine) = started(listOf(gmail))
        engine.dueReports += ScheduledReport("d1", "Plan", ScheduledOutcome.Unknown)
        model.catchUpOutbox()
        val toast = model.state.value.toast
        assertEquals(Toast.What.MaybeSent("Plan", inDrafts = true), toast?.what)
        assertEquals(Toast.TELLING_MS, toast?.durationMs)

        // It left the list: the next catch-up says nothing more about it.
        model.dismissToast()
        model.catchUpOutbox()
        assertNull(model.state.value.toast)
    }

    @Test fun severalThatMayHaveGoneAreToldTogether() = runTest {
        val (model, engine) = started(listOf(gmail))
        engine.dueReports += listOf(
            ScheduledReport("d1", "Plan", ScheduledOutcome.Unknown),
            ScheduledReport("d2", "Notes", ScheduledOutcome.Unknown),
            ScheduledReport("d3", "Lunch", ScheduledOutcome.Sent(SentCopy.PROVIDER_MANAGED)),
        )
        model.catchUpOutbox()
        assertEquals(
            Toast.What.ScheduledOutcomes(listOf(Toast.What.ScheduledMaybeSent(2), Toast.What.ScheduledSent(1))),
            model.state.value.toast?.what,
        )
    }

    @Test fun oneThatWentIsSaid() = runTest {
        val (model, engine) = started(listOf(gmail))
        engine.dueReports += ScheduledReport("d1", "Plan", ScheduledOutcome.Sent(SentCopy.PROVIDER_MANAGED))
        model.catchUpOutbox()
        assertEquals(Toast.What.ScheduledSent(1), model.state.value.toast?.what)
        assertTrue("sendDue g1" in engine.base.calls)
    }

    @Test fun oneWhoseDraftIsGoneIsNeverSaidToBeSent() = runTest {
        val (model, engine) = started(listOf(gmail))
        engine.dueReports += ScheduledReport("d1", "Plan", ScheduledOutcome.Gone)
        model.catchUpOutbox()
        assertEquals(Toast.What.ScheduledGone("Plan"), model.state.value.toast?.what)
        assertEquals(Toast.TELLING_MS, model.state.value.toast?.durationMs)
    }

    /** One toast: a second would take the first one's place. */
    @Test fun aMixIsSaidTogetherAndCountsOnlyWhatWasSent() = runTest {
        val (model, engine) = started(listOf(gmail))
        engine.dueReports += listOf(
            ScheduledReport("a", "Lunch", ScheduledOutcome.Sent(SentCopy.PROVIDER_MANAGED)),
            ScheduledReport("b", "Plan", ScheduledOutcome.Gone),
            ScheduledReport("c", "Invoice", ScheduledOutcome.Unknown),
            ScheduledReport("d", "Dinner", ScheduledOutcome.Sent(SentCopy.PROVIDER_MANAGED)),
        )
        model.catchUpOutbox()
        assertEquals(
            Toast.What.ScheduledOutcomes(
                listOf(Toast.What.ScheduledGone("Plan"), Toast.What.MaybeSent("Invoice", inDrafts = true), Toast.What.ScheduledSent(2)),
            ),
            model.state.value.toast?.what,
        )
    }

    // The note about the copy in Sent

    @Test fun aSentMessageWhoseCopyIsKeptSaysSoQuietly() = runTest {
        val (model, engine) = started(listOf(gmail), undo = 0u)
        engine.sentCopy = SentCopy.SAVED_LOCALLY
        model.send(writing(model))
        val toast = model.state.value.toast
        assertEquals(Toast.What.MessageSent(SentCopy.SAVED_LOCALLY), toast?.what)
        assertEquals(Toast.TELLING_MS, toast?.durationMs)
        assertNull(model.state.value.alert)
    }

    @Test fun aCopyInSentOrTheProvidersSaysNothingMore() = runTest {
        for (copy in listOf(SentCopy.PROVIDER_MANAGED, SentCopy.CONFIRMED, null)) {
            val (model, engine) = started(listOf(gmail), undo = 0u)
            engine.sentCopy = copy
            model.send(writing(model))
            assertEquals(Toast.What.MessageSent(), model.state.value.toast?.what)
        }
    }

    @Test fun anUnconfirmedCopyIsNotedOnWhatWasWaiting() = runTest {
        val (model, engine) = started(listOf(gmail))
        val left = SampleSend("g1", message("Left"), 0) { com.riangle.nimbra.core.SendOutcome.Sent }
        left.copy = SentCopy.UNCONFIRMED
        engine.unsent = UnsentReport(listOf(left), emptyList())
        model.catchUpOutbox()
        assertEquals(Toast.What.SentWaiting("Left", SentCopy.UNCONFIRMED), model.state.value.toast?.what)
    }

    @Test fun aCatchUpCarriesItsCopyAndAScheduledOneItsWorst() = runTest {
        val (model, engine) = started(listOf(gmail))
        engine.waiting["g1"] = 1
        engine.catchUp = CatchUpResult(0u, 1u, emptyList(), true, SentCopy.SAVED_LOCALLY)
        model.catchUpOutbox()
        val back = model.state.value.toast?.what as Toast.What.BackOnline
        assertEquals(SentCopy.SAVED_LOCALLY, back.done.sentCopy)

        model.dismissToast()
        engine.dueReports += listOf(
            ScheduledReport("d1", "Plan", ScheduledOutcome.Sent(SentCopy.SAVED_LOCALLY)),
            ScheduledReport("d2", "Notes", ScheduledOutcome.Sent(SentCopy.UNCONFIRMED)),
        )
        model.catchUpOutbox()
        assertEquals(Toast.What.ScheduledSent(2, SentCopy.UNCONFIRMED), model.state.value.toast?.what)
    }

    // Filing the copies an IMAP account kept

    @Test fun aCheckFilesKeptCopiesAtMostEveryFewMinutes() = runTest {
        val (model, engine) = started(listOf(imap))
        val inbox = ListingKey("i1", Mailbox.Inbox)
        clock += 10 * 60_000
        engine.base.calls.clear()

        model.refreshCountingNew(inbox)
        model.refreshCountingNew(inbox)
        assertEquals(1, engine.base.calls.count { it == "fileSentCopies i1" })

        clock += FILE_COPIES_EVERY_MS
        model.refreshCountingNew(inbox)
        assertEquals(2, engine.base.calls.count { it == "fileSentCopies i1" })
    }

    @Test fun sentIsListedAgainWhenCopiesWereFiled() = runTest {
        val (model, engine) = started(listOf(imap))
        val sent = ListingKey("i1", Mailbox.Sent)
        model.showListing(sent)
        assertTrue("fileSentCopies i1" in engine.base.calls)
        fun sentRefreshes() = engine.base.calls.count { it == "refreshMailbox i1 sent" }

        // Nothing kept: Sent stays as it was.
        clock += 10 * 60_000
        val before = sentRefreshes()
        model.refreshCountingNew(ListingKey("i1", Mailbox.Inbox))
        assertEquals(before, sentRefreshes())

        // Some kept and filed after the next check: Sent is listed again.
        clock += 10 * 60_000
        engine.keptCopies["i1"] = SentCopy.CONFIRMED
        model.refreshCountingNew(ListingKey("i1", Mailbox.Inbox))
        assertEquals(before + 1, sentRefreshes())
    }

    @Test fun openingSentFilesAtOnceAndOnlyForImap() = runTest {
        val (model, engine) = started(listOf(imap, gmail))
        clock += 10 * 60_000
        model.refreshCountingNew(ListingKey("i1", Mailbox.Inbox))
        engine.base.calls.clear()

        // Just after a check, opening Sent still files.
        model.showListing(ListingKey("i1", Mailbox.Sent))
        assertEquals(1, engine.base.calls.count { it == "fileSentCopies i1" })
        model.showListing(ListingKey("g1", Mailbox.Sent))
        assertFalse(engine.base.calls.any { it == "fileSentCopies g1" })
    }

    @Test fun aFailedFilingStaysQuiet() = runTest {
        val (model, engine) = started(listOf(imap))
        engine.fail("fileSentCopies", com.riangle.nimbra.core.NimbraException.Offline())
        model.showListing(ListingKey("i1", Mailbox.Sent))
        assertNull(model.state.value.alert)
        assertFalse(model.state.value.isOffline)
    }

    private fun TestScope.started(
        accounts: List<com.riangle.nimbra.core.Account>,
        undo: UInt = 10u,
    ): Pair<AppModel, ComposeEngine> {
        val base = FakeEngine(accounts)
        base.prefs = standardPreferences.copy(undoSendSeconds = undo)
        val engine = ComposeEngine(base) { clock }
        val model = model(engine, this, functions)
        model.now = { clock }
        model.start()
        return model to engine
    }

    private fun writing(model: AppModel): Composer {
        val composer = Composer(Composer.Kind.New, "g1", functions)
        composer.to = listOf("ana@example.com")
        composer.subject = "Lunch"
        composer.text = "Friday?"
        model.present(composer)
        return composer
    }

    private fun message(subject: String) = OutgoingMessage("a@b.co", "", "", subject, "", null, emptyList(), emptyList(), null)
}
