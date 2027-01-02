package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.features.thread.Folding
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.message
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipe Actions as chosen in Settings ([Swipes]), as on the Mac (iOS: DesktopParityBTests' SwipeChoiceTests). */
class SwipeChoiceTest {
    private fun inbox(swipes: Swipes, right: Boolean) = swipes.buttons(right, Mailbox.Inbox, isUnread = true, isStarred = false)

    @Test fun theDefaultsAreTodaysDoneRightSnoozeAndTrashLeft() {
        val swipes = Swipes.read { null }
        assertEquals(Swipes.standard, swipes)
        assertEquals(listOf(SwipeChoice.Done), swipes.rightChoices)
        assertEquals(listOf(SwipeChoice.Snooze, SwipeChoice.Trash), swipes.leftChoices)
        assertEquals(listOf(SwipeButtonKind.Done), inbox(swipes, true))
        assertEquals(listOf(SwipeButtonKind.Snooze, SwipeButtonKind.Trash), inbox(swipes, false))
        assertTrue(Swipes.fullSwipes(inbox(swipes, true), towardsRight = true))
        assertTrue(Swipes.fullSwipes(inbox(swipes, false), towardsRight = false))
    }

    @Test fun aChoiceIsKeptAndAnUnknownOneReadsAsTheDefault() {
        val chosen = Swipes(right = SwipeChoice.Read, left = SwipeChoice.None, leftFull = SwipeChoice.Star)
        val kept = chosen.kept.toMutableMap()
        assertEquals(chosen, Swipes.read { kept[it] })
        // A newer version's action: that place has its default.
        kept[Swipes.Key.RIGHT] = "archive"
        assertEquals(SwipeChoice.Done, Swipes.read { kept[it] }.right)
        assertEquals(SwipeChoice.Star, Swipes.read { kept[it] }.leftFull)
        // Kept on the phone across launches.
        val settings = DeviceSettings()
        settings.swipes = chosen
        assertEquals(chosen, settings.swipes)
    }

    @Test fun noneLeavesItsPlaceOutAndOneActionTwiceIsOneButton() {
        assertTrue(Swipes(SwipeChoice.None, SwipeChoice.Snooze, SwipeChoice.Trash).rightChoices.isEmpty())
        assertEquals(listOf(SwipeChoice.Trash), Swipes(SwipeChoice.Done, SwipeChoice.None, SwipeChoice.Trash).leftChoices)
        assertEquals(listOf(SwipeChoice.Star), Swipes(SwipeChoice.Done, SwipeChoice.Star, SwipeChoice.Star).leftChoices)
        assertTrue(Swipes(SwipeChoice.Done, SwipeChoice.None, SwipeChoice.None).leftChoices.isEmpty())
        assertFalse(Swipes.fullSwipes(emptyList(), towardsRight = false))
    }

    @Test fun readAndStarSayWhatTheyWouldChangeTheThreadTo() {
        val swipes = Swipes(right = SwipeChoice.Read, left = SwipeChoice.Read, leftFull = SwipeChoice.Star)
        assertEquals(listOf(SwipeButtonKind.Read), swipes.buttons(true, Mailbox.Inbox, isUnread = true, isStarred = false))
        assertEquals(listOf(SwipeButtonKind.Unread), swipes.buttons(true, Mailbox.Inbox, isUnread = false, isStarred = false))
        assertEquals(listOf(SwipeButtonKind.Unread, SwipeButtonKind.Unstar), swipes.buttons(false, Mailbox.Sent, isUnread = false, isStarred = true))
        assertEquals(listOf(SwipeButtonKind.Read, SwipeButtonKind.Star), swipes.buttons(false, Mailbox.Sent, isUnread = true, isStarred = false))
    }

    @Test fun eachMailboxHasTheButtonsThatApplyThere() {
        fun buttons(mailbox: Mailbox, right: Boolean) = Swipes.standard.buttons(right, mailbox, isUnread = false, isStarred = false)
        // A split category is an inbox.
        val promotions = Mailbox.Split(SplitCategory.PROMOTIONS)
        assertEquals(listOf(SwipeButtonKind.Done), buttons(promotions, true))
        assertEquals(listOf(SwipeButtonKind.Snooze, SwipeButtonKind.Trash), buttons(promotions, false))
        // Done takes it back to the inbox from Done, Spam and Trash; nowhere else.
        assertEquals(listOf(SwipeButtonKind.MoveToInbox), buttons(Mailbox.Done, true))
        assertEquals(listOf(SwipeButtonKind.MoveToInbox), buttons(Mailbox.Spam, true))
        assertTrue(buttons(Mailbox.Sent, true).isEmpty())
        assertTrue(buttons(Mailbox.Label("L1"), true).isEmpty())
        // Snooze is the inbox's only.
        assertEquals(listOf(SwipeButtonKind.Trash), buttons(Mailbox.Sent, false))
        // In Trash, Trash deletes forever, which asks first: never on a full swipe.
        val trash = buttons(Mailbox.Trash, false)
        assertEquals(listOf(SwipeButtonKind.DeleteForever), trash)
        assertFalse(Swipes.fullSwipes(trash, towardsRight = false))
        assertTrue(Swipes.fullSwipes(buttons(Mailbox.Trash, true), towardsRight = true))
    }
}

/** Starred first (Settings › Appearance): the Inbox's starred threads above the rest (iOS: StarredFirstTests). */
class StarredFirstTest {
    private val zone = ZoneOffset.UTC
    private val now = Instant.ofEpochSecond(1_765_000_000)

    private fun thread(id: String, hoursAgo: Double, starred: Boolean) =
        row(id, seconds = now.epochSecond - (hoursAgo * 3600).toLong()).copy(starred = starred)

    private val threads = listOf(
        thread("a", hoursAgo = 0.5, starred = false),
        thread("b", hoursAgo = 1.0, starred = true),
        thread("c", hoursAgo = 72.0, starred = false),
        thread("d", hoursAgo = 400.0, starred = true),
    )

    @Test fun starredFirstPutsTheStarredAboveTheRestWithoutGroups() {
        val layout = ThreadGroup.inbox(threads, starredFirst = true, now = now, zone = zone)
        assertEquals(listOf("b", "d"), layout.starred?.map { it.id })
        assertEquals(listOf(ThreadGroup.Title.Today, ThreadGroup.Title.ThisWeek), layout.groups.map { it.title })
        assertEquals(listOf(listOf("a"), listOf("c")), layout.groups.map { group -> group.threads.map { it.id } })
    }

    @Test fun offOrWithNothingStarredItIsThePlainList() {
        val off = ThreadGroup.inbox(threads, starredFirst = false, now = now, zone = zone)
        assertNull(off.starred)
        assertEquals(listOf(listOf("a", "b"), listOf("c"), listOf("d")), off.groups.map { group -> group.threads.map { it.id } })
        val none = ThreadGroup.inbox(threads.filter { !it.starred }, starredFirst = true, now = now, zone = zone)
        assertNull(none.starred)
        assertEquals(listOf(listOf("a"), listOf("c")), none.groups.map { group -> group.threads.map { it.id } })
    }

    @Test fun everythingStarredLeavesNoGroups() {
        val layout = ThreadGroup.inbox(threads.filter { it.starred }, starredFirst = true, now = now, zone = zone)
        assertEquals(2, layout.starred?.size)
        assertTrue(layout.groups.isEmpty())
    }

    @Test fun theTypeIsKeptOnThePhoneAndAnUnknownOneIsDefault() = runTest {
        val settings = DeviceSettings()
        val app = settingsModel(FakeEngine(), this, settings = settings)
        assertEquals(InboxType.Standard, app.state.value.inboxType)
        app.setInboxType(InboxType.StarredFirst)
        assertEquals(InboxType.StarredFirst, settingsModel(FakeEngine(), this, settings = settings).state.value.inboxType)
        assertEquals(InboxType.Standard, InboxType.of("newer"))
    }
}

/** A long conversation's middle folding into one line ([Folding.hidden]), as on the Mac (iOS: LongThreadFoldingTests). */
class LongThreadFoldingTest {
    private val people = listOf("Mira Kovač", "Jonah Reyes", "Ana Petrović", "Noor Haddad", "Luan Gjokaj").map {
        Person(it, "${it.substringBefore(' ').lowercase()}@example.com")
    }

    /** English, as the resources word it. */
    private val words = object : Folding.NameWords {
        override fun two(a: String, b: String) = "$a and $b"
        override fun three(a: String, b: String, c: String) = "$a, $b and $c"
        override fun others(a: String, b: String, count: Int) = "$a, $b and $count ${if (count == 1) "other" else "others"}"
    }

    private fun messages(count: Int, from: List<Int>? = null): List<MailMessage> = (0 until count).map { index ->
        message("m$index", from = people[(from?.get(index) ?: index) % people.size])
    }

    @Test fun fiveOrMoreHideAllButTheOldestAndTheLastTwo() {
        assertTrue(Folding.hidden(messages(4), emptySet(), revealed = false).isEmpty())
        assertEquals(1 until 3, Folding.hidden(messages(5), emptySet(), revealed = false))
        assertEquals(1 until 7, Folding.hidden(messages(9), emptySet(), revealed = false))
        assertTrue(Folding.hidden(messages(0), emptySet(), revealed = false).isEmpty())
        assertTrue(Folding.hidden(messages(1), emptySet(), revealed = false).isEmpty())
    }

    @Test fun shownOnceTappedAndFromTheOldestOpenOneOn() {
        val nine = messages(9)
        assertTrue(Folding.hidden(nine, emptySet(), revealed = true).isEmpty())
        // m4 open (unread, or opened): it and those after it show.
        assertEquals(1 until 4, Folding.hidden(nine, setOf("m4", "m6"), revealed = false))
        // Fewer than two left to hide: none are.
        assertTrue(Folding.hidden(nine, setOf("m2"), revealed = false).isEmpty())
        // The oldest, the one before the latest and the latest never count.
        assertEquals(1 until 7, Folding.hidden(nine, setOf("m0", "m7", "m8"), revealed = false))
    }

    @Test fun theLineNamesEachSenderOnceOldestFirst() {
        val all = messages(8, from = listOf(0, 1, 0, 1, 2, 3, 4, 0))
        val hidden = all.slice(Folding.hidden(all, emptySet(), revealed = false))
        val senders = Folding.senders(hidden)
        assertEquals(listOf("Jonah", "Mira", "Ana", "Noor"), senders.map { it.firstName })
        assertEquals("Jonah, Mira and 2 others", Folding.names(senders, words))
        assertEquals("Jonah, Mira and Ana", Folding.names(senders.take(3), words))
        assertEquals("Jonah and Mira", Folding.names(senders.take(2), words))
        assertEquals("Jonah", Folding.names(senders.take(1), words))
        assertEquals("ops", Folding.names(listOf(Person("", "ops@example.com")), words))
    }

    @Test fun theSampleHasALongThreadAndAStarredOne() {
        val items = SampleData.mail()
        val website = items.first { it.row.id == "website" }.thread.messages
        assertEquals(4, Folding.hidden(website, emptySet(), revealed = false).count())
        assertTrue(items.any { it.row.starred })
    }
}

/** The signature edited for one message ([Composer.Signature]), the saved one unchanged (iOS: SignatureEditTests). */
class SignatureEditTest {
    private val work = SignatureInfo("s-g", "g1", "Work", "<div>G</div><div>+382 69</div>", true)

    @Test fun anEditIsToldAndResetPutsTheSavedOneBack() {
        var signature = Composer.Signature(work)
        assertFalse(signature.isEdited)
        signature = signature.copy(html = "<div>G</div>")
        assertTrue(signature.isEdited)
        assertEquals(work.html, signature.reset.html)
        assertFalse(signature.reset.isEdited)
        assertEquals("s-g", signature.reset.id)
        // A reopened draft's: not known to be edited, nothing to reset to.
        val draft = Composer.Signature(null, "<div>X</div>")
        assertFalse(draft.isEdited)
        assertEquals("<div>X</div>", draft.reset.html)
    }

    @Test fun theMessageGoesWithItsOwnSignatureAndSettingsKeepTheirs() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail)))
        engine.signatureLists["g1"] = mutableListOf(work)
        val app = model(engine, this).also { it.start() }
        app.startCompose()
        val composer = app.state.value.composer!!
        assertEquals(false, composer.signature?.isEdited)

        app.editSignature("<div>G</div>", composer)
        assertEquals(true, composer.signature?.isEdited)
        assertFalse(composer.outgoing.html!!.contains("+382 69"))
        assertTrue(composer.outgoing.html!!.contains("<div>G</div>"))
        // Settings' signature is as it was.
        assertEquals(work.html, app.signatures("g1").first().html)

        app.resetSignature(composer)
        assertEquals(work.html, composer.signature?.html)
        assertEquals(false, composer.signature?.isEdited)
    }

    @Test fun changingFromKeepsAnEditedSignature() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail, imap)))
        engine.signatureLists["g1"] = mutableListOf(work)
        engine.signatureLists["i1"] = mutableListOf(SignatureInfo("s-i", "i1", "Home", "<div>I</div>", true))
        val app = model(engine, this).also { it.start() }
        app.startCompose()
        val composer = app.state.value.composer!!
        app.editSignature("<div>Only G</div>", composer)

        app.setFrom("i1", null, composer)
        assertEquals("<div>Only G</div>", composer.signature?.html)
        assertEquals(true, composer.signature?.isEdited)
    }
}
