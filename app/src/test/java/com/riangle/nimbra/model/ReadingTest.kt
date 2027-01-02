package com.riangle.nimbra.model

import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.MessageSignature
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SharedPlace
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.core.SignatureVerdict
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.message
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading: opening a thread, marking it read, its images, the thread's actions and files (iOS: ReadingTests, AppModelTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingTest {
    private val key = ThreadKey("i1", "t1")

    /** A model with one unread thread "t1" in an IMAP inbox, and when it counts as read. */
    private fun TestScope.openable(after: UInt?, files: AttachmentFiles? = null): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(imap))
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1", unread = true))
        engine.markReadAfter = after
        val model = model(engine, this, files = files)
        model.start()
        return model to engine
    }

    private fun thread(id: String, html: String?) = MailThread(
        id,
        listOf(
            message(
                "m1", html = html, unsubscribe = "https://list.example/u",
                attachments = listOf(AttachmentInfo("m1", "att-1", "Plan.pdf", "application/pdf", 4u)),
            ),
        ),
    )

    // Opening a thread

    @Test fun openingReadsTheKeptThreadFirstWithItsHtmlAndFiles() = runTest {
        val (model, engine) = openable(after = null)
        engine.kept["t1"] = thread("t1", "<p>Hi</p>")
        engine.prefs = standardPreferences.copy(loadImages = false)
        model.open(key)
        val opened = model.state.value.opened[key]!!
        assertEquals("<p>Hi</p>", opened.messages.first().html)
        assertEquals("https://list.example/u", opened.messages.first().unsubscribe)
        assertEquals("att-1", opened.messages.first().attachments.first().attachmentId)
        assertFalse(engine.calls.contains("read t1"))
        assertFalse(model.state.value.readingOptions.loadImages)
    }

    @Test fun aThreadThatCannotBeReadSaysSoInPlace() = runTest {
        val (model, engine) = openable(after = null)
        // Still offline after trying again: it says so, in the thread.
        engine.failingTimes["read"] = NimbraException.Offline() to 2
        model.loadMessages(key)
        assertTrue(key in model.state.value.unreadable)
        assertNull(model.state.value.alert)
        assertTrue(model.state.value.isOffline)

        model.loadMessages(key)
        assertFalse(key in model.state.value.unreadable)
        assertEquals(1, model.state.value.opened[key]?.messages?.size)
    }

    @Test fun whyAThreadCouldNotBeReadIsKeptUntilItIsTriedAgain() = runTest {
        val (model, engine) = openable(after = null)
        engine.failingOnce["read"] = NimbraException.Failed("The server closed the connection.")
        model.loadMessages(key)
        assertTrue(key in model.state.value.unreadable)
        assertEquals(Words.Verbatim("The server closed the connection."), model.state.value.unreadableReasons[key])
        assertNull(model.state.value.alert)

        model.loadMessages(key)
        assertFalse(key in model.state.value.unreadable)
        assertNull(model.state.value.unreadableReasons[key])
    }

    @Test fun anUnreadableThreadOfflineHasNoReason() = runTest {
        val (model, engine) = openable(after = null)
        engine.failingTimes["read"] = NimbraException.Offline() to 2
        model.loadMessages(key)
        assertTrue(key in model.state.value.unreadable)
        assertNull(model.state.value.unreadableReasons[key])
    }

    @Test fun anOfflineReadIsTriedOnceMore() = runTest {
        val (model, engine) = openable(after = null)
        engine.failingOnce["read"] = NimbraException.Offline()
        model.loadMessages(key)
        assertFalse(key in model.state.value.unreadable)
        assertEquals(1, model.state.value.opened[key]?.messages?.size)
    }

    @Test fun whatCouldNotBeLoadedIsReadAgainOnceBackOnline() = runTest {
        val (model, engine) = openable(after = null)
        engine.failingTimes["read"] = NimbraException.Offline() to 2
        model.loadMessages(key)
        assertTrue(key in model.state.value.unreadable)
        model.retryUnreadable()
        assertTrue(model.state.value.unreadable.isEmpty())
        assertEquals(1, model.state.value.opened[key]?.messages?.size)
    }

    @Test fun aBusyMailServiceIsWaitedOutNotShownAsAFailure() = runTest {
        val (model, engine) = openable(after = null)
        engine.failingTimes["read"] = NimbraException.Busy() to 2
        model.loadMessages(key)
        assertFalse(key in model.state.value.unreadable)
        assertEquals(1, model.state.value.opened[key]?.messages?.size)
        assertNull(model.state.value.alert)
    }

    @Test fun anActionStillBusyAfterEveryWaitIsUndoneAndSaysSo() = runTest {
        val (model, engine) = openable(after = null)
        engine.failingTimes["apply"] = NimbraException.Busy() to 99
        model.toggleStar(key)
        assertEquals(MailError.Busy, model.state.value.alert)
        assertEquals(false, model.state.value.thread(key)?.starred)
    }

    @Test fun theNeighboursAreKeptBeforeTheyAreOpened() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"), row("t2"), row("t3"))
        val model = model(engine, this)
        model.start()
        assertEquals(listOf(ThreadKey("i1", "t3"), ThreadKey("i1", "t1")), model.state.value.neighbours(ThreadKey("i1", "t2")))
        model.prepareNeighbours(ThreadKey("i1", "t2"))
        assertTrue(engine.calls.contains("read t1"))
        assertTrue(engine.calls.contains("read t3"))
    }

    @Test fun neighboursAreInTheListShownLastThenTheInboxAndAtItsEnds() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("a"), row("b"), row("c"))
        engine.cached[ListingKey("i1", Mailbox.Starred)] = listOf(row("x"), row("b"), row("y"))
        val model = model(engine, this)
        model.start()
        model.loadCached(ListingKey("i1", Mailbox.Starred))
        val id = { thread: String -> ThreadKey("i1", thread) }
        // Nothing shown but the inbox yet: the inbox's neighbours.
        assertEquals(listOf(id("c"), id("a")), model.state.value.neighbours(id("b")))
        assertEquals(listOf(id("b")), model.state.value.neighbours(id("a")))
        assertEquals(listOf(id("b")), model.state.value.neighbours(id("c")))
        assertTrue(model.state.value.neighbours(id("z")).isEmpty())
        // Starred shown last: its neighbours, though the inbox lists it too.
        model.listShown(ListingKey("i1", Mailbox.Starred))
        assertEquals(listOf(id("y"), id("x")), model.state.value.neighbours(id("b")))
    }

    @Test fun searchResultsAndSnoozedThreadsHaveNeighboursToo() = runTest {
        val (model, _) = openable(after = null)
        val state = model.state.value
        model._state.value = state.copy(
            search = state.search.copy(results = listOf(row("s1", account = "i1"), row("s2", account = "i1"))),
            snoozes = mapOf("i1" to listOf("z1", "z2", "z3").map { NotifyEngine.snoozed(it, "i1", 0) }),
        )
        assertEquals(listOf(ThreadKey("i1", "s1")), model.state.value.neighbours(ThreadKey("i1", "s2")))
        assertEquals(listOf(ThreadKey("i1", "z3"), ThreadKey("i1", "z1")), model.state.value.neighbours(ThreadKey("i1", "z2")))
    }

    @Test fun theInboxsNewestThreadsAreKeptBeforeTheyAreOpened() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = (1..12).map { row("t$it") }
        engine.kept["t2"] = thread("t2", null)
        val model = model(engine, this)
        model.start()
        engine.calls.clear()
        model.readInboxAhead()
        // The ten newest, but not those the device keeps already.
        assertEquals((1..10).filter { it != 2 }.map { "read t$it" }, engine.calls.filter { it.startsWith("read") })
        assertTrue(model.state.value.opened.isEmpty())
    }

    @Test fun aRefreshReadsTheInboxAhead() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"), row("t2"))
        val model = notifyingModel(engine, this)
        model.start()
        engine.base.calls.clear()
        model.refreshAll()
        assertTrue("read t1" in engine.base.calls)
        assertTrue("read t2" in engine.base.calls)
    }

    /** A model like [openable]'s, over [network], whose first [failures] reads find the app offline. */
    private fun TestScope.waitingForNetwork(network: FakeNetwork, failures: Int): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(imap))
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1", unread = true))
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            upkeep = Upkeep(network = network),
        )
        model.start()
        engine.failingTimes["read"] = NimbraException.Offline() to failures
        return model to engine
    }

    @Test fun offlineAnOpenedThreadWaitsForTheNetworkBeforeReadingAgain() = runTest {
        val network = FakeNetwork(available = false)
        val (model, engine) = waitingForNetwork(network, failures = 1)
        val loading = launch { model.loadMessages(key) }
        runCurrent()
        // Waiting for the network: read once, nothing said yet.
        assertEquals(1, engine.calls.count { it == "read t1" })
        assertFalse(key in model.state.value.unreadable)
        network.available.value = true
        runCurrent()
        assertTrue(loading.isCompleted)
        assertEquals(1, model.state.value.opened[key]?.messages?.size)
    }

    @Test fun aNetworkThatDoesNotComeBackIsWaitedForTenSeconds() = runTest {
        val (model, engine) = waitingForNetwork(FakeNetwork(available = false), failures = 2)
        val loading = launch { model.loadMessages(key) }
        advanceTimeBy(READ_NETWORK_WAIT_MS - 1)
        assertFalse(loading.isCompleted)
        advanceTimeBy(2)
        assertTrue(loading.isCompleted)
        assertEquals(2, engine.calls.count { it == "read t1" })
        assertTrue(key in model.state.value.unreadable)
    }

    // Showing a message

    @Test fun remoteImagesFollowPreferencesInTheOriginalAndAskInTheReader() = runTest {
        val (model, _) = openable(after = null)
        val functions = model.functions
        val html = message("h", html = "<img src=https://a/x>")
        val plain = message("p")
        model._state.value = model.state.value.copy(readingOptions = ReadingOptions(loadImages = true))
        assertTrue(model.state.value.showsOriginal(html) && model.state.value.loadsImages(html, key, functions))
        assertFalse(model.state.value.loadsImages(plain, key, functions))
        model._state.value = model.state.value.copy(readingOptions = ReadingOptions(loadImages = false))
        assertFalse(model.state.value.loadsImages(html, key, functions))
        model.allowImages(html)
        assertTrue(model.state.value.loadsImages(html, key, functions))
        // Switching one message to the reader, and back.
        model.switchView(html)
        assertFalse(model.state.value.showsOriginal(html))
        model.switchView(html)
        assertTrue(model.state.value.showsOriginal(html))
        assertFalse(model.state.value.showsOriginal(plain))
    }

    @Test fun alwaysFromIsOfferedOnlyForAVouchedSenderAndIsKept() = runTest {
        val (model, engine) = openable(after = null)
        val passed = message("h", html = "<img src=https://a/x>", authenticity = Authenticity.PASS)
        val unknown = message("u", html = "<img src=https://a/x>")
        val functions = model.functions
        assertTrue(model.state.value.alwaysLoadChoices(unknown, key, functions).isEmpty())
        assertEquals(
            listOf(ImagesSource("ana@example.com", false), ImagesSource("example.com", true)),
            model.state.value.alwaysLoadChoices(passed, key, functions),
        )
        model.alwaysLoadImages(ImagesSource("example.com", true), passed, key)
        assertEquals(listOf("example.com"), engine.prefs.imagesFrom)
        assertEquals(listOf("example.com"), model.state.value.readingOptions.imagesFrom)
        assertTrue("h" in model.state.value.imagesAllowed)
        // Listed now: nothing more to offer.
        assertTrue(model.state.value.alwaysLoadChoices(passed, key, functions).isEmpty())
    }

    /**
     * The model with a conversation of [messages] open, listed in [mailbox] (null: in no list,
     * as from a search), with Load remote images on.
     */
    private fun AppModel.open(messages: List<MailMessage>, mailbox: Mailbox?, imagesFrom: List<String> = emptyList()): AppState {
        _state.value = state.value.copy(
            readingOptions = ReadingOptions(loadImages = true, imagesFrom = imagesFrom),
            listings = mailbox?.let { mapOf(ListingKey("i1", it) to Listing(listOf(row("t1")))) }.orEmpty(),
        )
        val thread = OpenedThread(row("t1")).arranged(messages, state.value.bin(openedIn = key))
        _state.value = state.value.copy(opened = mapOf(key to thread))
        return state.value
    }

    private fun pictured(
        id: String = "m", authenticity: Authenticity = Authenticity.PASS, bin: MessageBin? = null, security: MessageSecurity? = null,
    ) = message(id, html = "<img src=https://a/x>", authenticity = authenticity).copy(bin = bin, security = security)

    private val smime = MessageSecurity(SecurityScheme.SMIME, null, EncryptionState.DECRYPTED, signerKeyChanged = false)

    @Test fun imagesWaitInSpamAndTrashWhereverTheyAreOpen() = runTest {
        val (model, _) = openable(after = null)
        val functions = model.functions
        val kept = pictured()
        assertTrue(model.open(listOf(kept), Mailbox.Inbox).loadsImages(kept, key, functions))
        for ((bin, mailbox) in listOf(MessageBin.SPAM to Mailbox.Spam, MessageBin.TRASH to Mailbox.Trash)) {
            val binned = pictured(bin = bin)
            // From its list, and from a search.
            for (place in listOf(mailbox, null)) {
                val state = model.open(listOf(binned), place)
                assertFalse(state.loadsImages(binned, key, functions))
                assertTrue(state.alwaysLoadChoices(binned, key, functions).isEmpty())
            }
            // One that does not say where it is: its list does.
            assertFalse(model.open(listOf(kept), mailbox).loadsImages(kept, key, functions))
        }
    }

    @Test fun aSharedMailboxsSpamAndTrashWaitToo() = runTest {
        val (model, _) = openable(after = null)
        val folders = SharedFolder.of(
            listOf(
                Label("s-inbox", "Inbox", shared = SharedPlace("g", "Support", SharedRole.INBOX)),
                Label("s-spam", "Junk", shared = SharedPlace("g", "Support", SharedRole.SPAM)),
            ),
        )
        model._state.value = model.state.value.copy(sharedFolders = mapOf("i1" to folders))
        val message = pictured()
        assertTrue(model.open(listOf(message), Mailbox.Label("s-inbox")).loadsImages(message, key, model.functions))
        assertFalse(model.open(listOf(message), Mailbox.Label("s-spam")).loadsImages(message, key, model.functions))
    }

    @Test fun aPartlyDeletedConversationLoadsInTheInbox() = runTest {
        val (model, _) = openable(after = null)
        val functions = model.functions
        val deleted = pictured("old", bin = MessageBin.TRASH)
        val reply = pictured("reply")
        val state = model.open(listOf(deleted, reply), Mailbox.Inbox)
        assertTrue(state.loadsImages(reply, key, functions))
        // The deleted one, shown on asking, waits.
        assertFalse(state.loadsImages(deleted, key, functions))
        // With one in Spam, all of it waits.
        val spam = pictured("old", bin = MessageBin.SPAM)
        assertFalse(model.open(listOf(spam, reply), Mailbox.Inbox).loadsImages(reply, key, functions))
    }

    @Test fun aListedSenderWaitsInSpamAndLoadImagesStillLoads() = runTest {
        val (model, _) = openable(after = null)
        val functions = model.functions
        val spam = pictured("spam", bin = MessageBin.SPAM)
        val other = pictured("other", bin = MessageBin.SPAM)
        assertFalse(model.open(listOf(spam, other), Mailbox.Spam, listOf("example.com")).loadsImages(spam, key, functions))
        // Load images: that message's alone.
        model.allowImages(spam)
        assertTrue(model.state.value.loadsImages(spam, key, functions))
        assertFalse(model.state.value.loadsImages(other, key, functions))
    }

    @Test fun alwaysFromIsRefusedInSpam() = runTest {
        val (model, engine) = openable(after = null)
        val spam = pictured(bin = MessageBin.SPAM)
        model.open(listOf(spam), Mailbox.Spam)
        model.alwaysLoadImages(ImagesSource("example.com", true), spam, key)
        assertTrue(engine.prefs.imagesFrom.isEmpty())
        assertFalse(model.state.value.loadsImages(spam, key, model.functions))
    }

    @Test fun imagesWaitInAConversationDecryptedWithSmime() = runTest {
        val (model, _) = openable(after = null)
        val functions = model.functions
        val sealed = pictured("sealed", security = smime)
        val plain = pictured("plain")
        val own = pictured("own", security = smime).copy(ownCopy = true)
        val state = model.open(listOf(sealed, plain, own), Mailbox.Inbox)
        for (message in listOf(sealed, plain, own)) assertFalse(message.id, state.loadsImages(message, key, functions))
        assertFalse(state.alwaysLoadChoices(sealed, key, functions).isEmpty())
        model.allowImages(sealed)
        assertTrue(model.state.value.loadsImages(sealed, key, functions))
        // OpenPGP refuses mail that was changed, and a signature alone hides nothing.
        val signature = MessageSignature(SignatureVerdict.TRUSTED, SecurityFixture.certificate)
        for (security in listOf(smime.copy(scheme = SecurityScheme.OPEN_PGP), smime.copy(signature = signature, encryption = EncryptionState.NONE))) {
            val message = pictured("other", security = security)
            assertTrue(model.open(listOf(message), Mailbox.Inbox).loadsImages(message, key, functions))
        }
    }

    @Test fun aListedSendersSmimeMailLoadsOnlyWhenItPassedDmarc() = runTest {
        val (model, _) = openable(after = null)
        // By address, which ordinary mail nothing could be told of is let in by.
        val listed = listOf("ana@example.com")
        for ((authenticity, loads) in listOf(Authenticity.PASS to true, Authenticity.UNKNOWN to false, Authenticity.FAIL to false)) {
            val sealed = pictured(authenticity = authenticity, security = smime)
            assertEquals(loads, model.open(listOf(sealed), Mailbox.Inbox, listed).loadsImages(sealed, key, model.functions))
        }
        // Never in Spam.
        val spam = pictured(bin = MessageBin.SPAM, security = smime)
        assertFalse(model.open(listOf(spam), Mailbox.Spam, listed).loadsImages(spam, key, model.functions))
    }

    @Test fun remoteImagesComeFromTheEngineOnce() = runTest {
        val functions = FakeFunctions()
        val model = model(FakeEngine(listOf(imap)), this, functions)
        model.start()
        assertNotNull(model.remoteImage("https://a.example/x.png"))
        assertNotNull(model.remoteImage("https://a.example/x.png"))
        assertEquals(listOf("https://a.example/x.png"), functions.fetched)
    }

    // Marking read

    @Test fun markingReadWaitsAsPreferencesSayAndNotAfterLeaving() = runTest {
        val (model, engine) = openable(after = 2000u)
        val asked = mutableListOf<Long>()
        var wake = CompletableDeferred<Unit>()
        model.readingSleep = { asked += it; wake.await() }

        val opening = launch { model.open(key) }
        runCurrent()
        assertEquals(listOf(2000L), asked)
        assertEquals(true, model.state.value.thread(key)?.unread)
        wake.complete(Unit)
        opening.join()
        assertEquals(false, model.state.value.thread(key)?.unread)
        assertTrue(engine.calls.contains("apply t1 MARK_READ"))

        // Left before the delay: not marked read.
        model.update(key) { it.copy(unread = true) }
        wake = CompletableDeferred()
        val left = launch { model.open(key) }
        runCurrent()
        left.cancel()
        left.join()
        assertEquals(true, model.state.value.thread(key)?.unread)
    }

    @Test fun markedUnreadWhileOpenStaysUnread() = runTest {
        val (model, engine) = openable(after = 2000u)
        val wake = CompletableDeferred<Unit>()
        model.readingSleep = { wake.await() }
        val opening = launch { model.open(key) }
        runCurrent()
        model.keepUnread(key)
        wake.complete(Unit)
        opening.join()
        assertEquals(true, model.state.value.thread(key)?.unread)
        assertFalse(engine.calls.contains("apply t1 MARK_READ"))
    }

    @Test fun markingReadAtOnceOrNever() = runTest {
        val (now, nowEngine) = openable(after = 0u)
        now.readingSleep = { error("no wait for at once") }
        now.open(key)
        assertTrue(nowEngine.calls.contains("apply t1 MARK_READ"))

        val (never, neverEngine) = openable(after = null)
        never.open(key)
        assertEquals(true, never.state.value.thread(key)?.unread)
        assertFalse(neverEngine.calls.any { it.startsWith("apply") })
    }

    // Actions

    @Test fun readingShowsAtOnceAndGoesToTheEngine() = runTest {
        val (model, engine) = openable(after = null)
        model.markRead(key)
        assertEquals(false, model.state.value.thread(key)?.unread)
        assertTrue(engine.calls.contains("apply t1 MARK_READ"))
    }

    @Test fun anActionQueuedOfflineStaysShown() = runTest {
        val (model, engine) = openable(after = null)
        engine.outcome = ActionOutcome.QUEUED
        model.toggleStar(key)
        assertEquals(true, model.state.value.thread(key)?.starred)
        assertTrue(model.state.value.isOffline)
        assertNull(model.state.value.alert)

        model.trash(key)
        assertNull(model.state.value.thread(key))
        assertTrue(engine.calls.contains("apply t1 TRASH"))
    }

    @Test fun aRefusedActionIsPutBackAndSaysWhy() = runTest {
        val (model, engine) = openable(after = null)
        engine.failing["apply"] = NimbraException.Failed("No.")
        model.trash(key)
        assertNotNull(model.state.value.thread(key))
        assertEquals(MailError.Failed("No."), model.state.value.alert)
        model.markDone(key)
        assertEquals(listOf("t1"), model.state.value.inboxListing?.threads?.map { it.id })
    }

    @Test fun moveToInboxRestoresFromTrashAndSpam() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = model(engine, this)
        model.start()
        model._state.value = model.state.value.copy(
            listings = model.state.value.listings +
                (ListingKey("i1", Mailbox.Trash) to Listing(listOf(row("x")))) +
                (ListingKey("i1", Mailbox.Spam) to Listing(listOf(row("y")))) +
                (ListingKey("i1", Mailbox.Done) to Listing(listOf(row("z")))),
        )
        assertEquals(Mailbox.Trash, model.state.value.outsideInbox(ThreadKey("i1", "x")))
        model.moveToInbox(ThreadKey("i1", "x"))
        model.moveToInbox(ThreadKey("i1", "y"))
        model.moveToInbox(ThreadKey("i1", "z"))
        assertEquals(listOf("moveToInbox x trash", "moveToInbox y spam", "moveToInbox z done"), engine.calls.filter { it.startsWith("moveToInbox") })
        assertNull(model.state.value.thread(ThreadKey("i1", "z")))
    }

    @Test fun moveToInboxLeavesOnlyTheListItLeaves() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = model(engine, this)
        model.start()
        val done = ListingKey("i1", Mailbox.Done)
        val starred = ListingKey("i1", Mailbox.Starred)
        model._state.value = model.state.value.copy(
            listings = model.state.value.listings + (done to Listing(listOf(row("z")))) + (starred to Listing(listOf(row("z")))),
        )
        val removal = model.moveToInbox(ThreadKey("i1", "z"))!!
        assertEquals("moveToInbox z done", engine.calls.last { it.startsWith("moveToInbox") })
        assertTrue(model.state.value.listings[done]!!.threads.isEmpty())
        assertEquals(listOf("z"), model.state.value.listings[starred]!!.threads.map { it.id })
        assertEquals(Toast.What.MovedToInbox, model.state.value.toast?.what)
        model.undo(removal)
        assertEquals(listOf("z"), model.state.value.listings[done]!!.threads.map { it.id })
    }

    @Test fun moveToInboxFromALabelStaysInTheInbox() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = model(engine, this)
        model.start()
        val inbox = ListingKey("i1", Mailbox.Inbox)
        model._state.value = model.state.value.copy(
            listings = model.state.value.listings + (inbox to Listing(listOf(row("z")))) +
                (ListingKey("i1", Mailbox.Label("L1")) to Listing(listOf(row("z")))),
        )
        model.moveToInbox(ThreadKey("i1", "z"))
        assertEquals("moveToInbox z inbox", engine.calls.last { it.startsWith("moveToInbox") })
        assertEquals(listOf("z"), model.state.value.listings[inbox]!!.threads.map { it.id })
    }

    @Test fun undoPutsTheThreadBackAndMakesTheInverse() = runTest {
        val (model, engine) = openable(after = null)
        val removal = model.trash(key)!!
        assertNull(model.state.value.thread(key))
        assertEquals(ThreadAction.UNTRASH, removal.inverse)
        assertEquals(Toast.What.MovedToTrash, model.state.value.toast?.what)
        model.undoToast()
        assertEquals(listOf("t1"), model.state.value.inboxListing?.threads?.map { it.id })
        assertEquals("apply t1 UNTRASH", engine.calls.last { it.startsWith("apply") })
        assertNull(model.state.value.toast)

        // Done's Undo is Move to Inbox; refused, the thread leaves again.
        val done = model.markDoneFromThread(key)!!
        assertEquals(ThreadAction.MOVE_TO_INBOX, done.inverse)
        engine.failing["apply"] = NimbraException.Failed("No.")
        model.undo(done)
        assertNull(model.state.value.thread(key))
    }

    @Test fun aRefusedRemovalOffersNoUndo() = runTest {
        val (model, engine) = openable(after = null)
        engine.failing["apply"] = NimbraException.Failed("No.")
        assertNull(model.markDoneFromThread(key))
        assertNotNull(model.state.value.thread(key))
        assertNull(model.state.value.toast)
    }

    @Test fun aThreadInTheInboxIsNotMovedThere() = runTest {
        val (model, _) = openable(after = null)
        assertNull(model.state.value.outsideInbox(key))
        assertTrue(model.state.value.isListedInInbox(key))
    }

    // Trash

    @Test fun deleteForeverLeavesEveryListOrComesBack() = runTest {
        val (model, engine) = openable(after = null)
        assertEquals(DeleteOutcome.Deleted, model.deleteForever(key))
        assertNull(model.state.value.thread(key))
        assertEquals(Toast.What.DeletedForever, model.state.value.toast?.what)
        assertTrue(engine.calls.contains("delete t1"))

        val (needs, needsEngine) = openable(after = null)
        needsEngine.failing["delete"] = NimbraException.NeedsFullAccess()
        assertEquals(DeleteOutcome.NeedsFullAccess, needs.deleteForever(key))
        assertNotNull(needs.state.value.thread(key))

        val (gone, goneEngine) = openable(after = null)
        goneEngine.failing["delete"] = NimbraException.NotFound()
        assertEquals(DeleteOutcome.Deleted, gone.deleteForever(key))
    }

    @Test fun afterTheSignInDeleteForeverAsksAgainWhenAccessIsStillNeeded() = runTest {
        // The sign-in went through, but the full access was not granted on Google's page.
        val (model, engine) = openable(after = null)
        engine.failing["delete"] = NimbraException.NeedsFullAccess()
        val first = async { model.deleteAfterSignIn(key) }
        model._state.value = model.state.value.copy(isSigningIn = true)
        runCurrent()
        model._state.value = model.state.value.copy(isSigningIn = false)
        assertEquals(DeleteOutcome.NeedsFullAccess, first.await())
        assertNotNull(model.state.value.thread(key))

        // Granted this time: deleted.
        engine.failing.remove("delete")
        val second = async { model.deleteAfterSignIn(key) }
        model._state.value = model.state.value.copy(isSigningIn = true)
        runCurrent()
        model._state.value = model.state.value.copy(isSigningIn = false)
        assertEquals(DeleteOutcome.Deleted, second.await())
        assertNull(model.state.value.thread(key))
    }

    @Test fun aSignInThatFailedDeletesNothing() = runTest {
        val (model, engine) = openable(after = null)
        val outcome = async { model.deleteAfterSignIn(key) }
        model._state.value = model.state.value.copy(isSigningIn = true)
        runCurrent()
        model._state.value = model.state.value.copy(isSigningIn = false, alert = MailError.Offline)
        assertNull(outcome.await())
        assertFalse(engine.calls.contains("delete t1"))
    }

    @Test fun gmailLinksOnlyPlainIds() = runTest {
        val engine = FakeEngine(listOf(FakeEngine.gmail, imap))
        val model = model(engine, this)
        model.start()
        assertEquals("https://mail.google.com/mail/?authuser=ana%40gmail.com#all/18c2a", model.state.value.gmailUrl(ThreadKey("g1", "18c2a")))
        assertNull(model.state.value.gmailUrl(ThreadKey("g1", "../x")))
        assertNull(model.state.value.gmailUrl(ThreadKey("i1", "18c2a")))
    }

    // Files

    @Test fun attachmentsAreWrittenOwnerOnlyAndRemovedWithTheThread() = runTest {
        val root = Files.createTempDirectory("attachments").toFile()
        val files = AttachmentFiles(File(root, "attachments"), "Attachment")
        val (model, engine) = openable(after = null, files = files)
        engine.files["att-1"] = "%PDF".toByteArray()
        val attachment = AttachmentInfo("m1", "att-1", "../../Plan.pdf", "application/pdf", 4u)
        engine.threads["t1"] = thread("t1", null)
        model.open(key)
        val file = (model.attachmentFile(attachment, key) as HandedFile.OnDisk).file
        assertEquals("Plan.pdf", file.name)
        assertTrue(file.path.startsWith(files.folder(key).path))
        assertArrayEquals("%PDF".toByteArray(), file.readBytes())
        assertTrue(engine.calls.contains("download m1 att-1"))
        // Readable by the app alone.
        val permissions = Files.getPosixFilePermissions(file.toPath()).map { it.name }.toSet()
        assertEquals(setOf("OWNER_READ", "OWNER_WRITE"), permissions)

        files.remove(key)
        assertFalse(file.exists())
        root.deleteRecursively()
    }

    @Test fun attachmentNamesStayInTheirFolder() {
        assertEquals("passwd", AttachmentFiles.safeName("../../etc/passwd", "Attachment"))
        assertEquals("Attachment", AttachmentFiles.safeName("..", "Attachment"))
        assertEquals("hidden.txt", AttachmentFiles.safeName(".hidden.txt", "Attachment"))
        assertEquals("c.pdf", AttachmentFiles.safeName("a\\b:c.pdf", "Attachment"))
        assertEquals("Q4 plan.pdf", AttachmentFiles.safeName("Q4 plan.pdf", "Attachment"))
        assertEquals("Attachment", AttachmentFiles.safeName("", "Attachment"))
    }

    // The words shown

    @Test fun theReaderNamesSendersAsTheMacDoes() {
        val words = SenderWords(me = "Me", draft = "Draft", unknownSender = "Unknown sender")
        val own = listOf("luan@example.com")
        assertEquals("Mira", shownFrom(com.riangle.nimbra.core.Person("Mira", "m@example.com"), own, false, words))
        assertEquals("Me", shownFrom(com.riangle.nimbra.core.Person("", "Luan@Example.com"), own, false, words))
        assertEquals("m@example.com", shownFrom(com.riangle.nimbra.core.Person("Unknown sender", "m@example.com"), own, false, words))
        assertEquals("Draft", shownFrom(com.riangle.nimbra.core.Person("", ""), own, true, words))
        assertEquals("Untitled", shownSubject(" (no subject) ", "Untitled"))
        assertEquals("Hi", shownSubject("Hi", "Untitled"))
    }

    @Test fun rowsNameTheirSenderAsTheMacDoes() {
        val words = SenderWords(me = "Me", draft = "Draft", unknownSender = "Unknown sender")
        fun row(name: String, address: String?) = FakeEngine.row("t").copy(sender = name, senderAddress = address)
        assertEquals("Mira", row("  Mira ", "m@example.com").shownSender(drafts = false, words))
        // No name, or the stand-in a listing put for none: the address, trimmed.
        assertEquals("m@example.com", row(" ", " m@example.com ").shownSender(drafts = false, words))
        assertEquals("m@example.com", row("Unknown sender", "m@example.com").shownSender(drafts = false, words))
        // No one at all: "Draft" in Drafts, else "Unknown sender".
        assertEquals("Draft", row("Unknown sender", " ").shownSender(drafts = true, words))
        assertEquals("Unknown sender", row("", null).shownSender(drafts = false, words))
        assertFalse(row("", "  ").namesSomeone(words))
        assertTrue(row("", "m@example.com").namesSomeone(words))
    }

    @Test fun anEmptyDraftHasNoContent() {
        assertTrue(message("a").copy(text = " ", html = "<style>p{}</style><p>&nbsp;</p>").hasNoContent)
        assertFalse(message("b").copy(text = "", html = "<img src=x>").hasNoContent)
        assertFalse(message("c").hasNoContent)
    }
}
