package com.riangle.nimbra.model

import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Mailboxes, any mailbox's listing, All inboxes and the accounts' order, as iOS's MailboxesTests. */
class MailboxesTest {
    private fun started(engine: FakeEngine, scope: TestScope) = model(engine, scope).also { it.start() }

    // Counts

    @Test fun mailboxRowsCountAsTheMacDoes() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.counts["g1"] = listOf(
            LabelCount("INBOX", 3u, 40u),
            LabelCount("IMPORTANT", 4u, 9u),
            LabelCount("DRAFT", 0u, 2u),
            LabelCount("L1", 1u, 5u),
        )
        engine.snoozedThreads["g1"] = listOf(
            SnoozedThread("s1", "g1", 1, false, "", "", ""),
            SnoozedThread("r1", "g1", 2, true, "", "", ""),
            SnoozedThread("r2", "g1", 3, true, "", "", ""),
        )
        val model = started(engine, this)
        model.showMailboxes("g1")
        val state = model.state.value

        assertEquals(3, state.count(Mailbox.Inbox, "g1"))
        assertEquals(4, state.count(Mailbox.Important, "g1"))
        // Drafts counts all of them, not the unread.
        assertEquals(2, state.count(Mailbox.Drafts, "g1"))
        assertEquals(1, state.count(Mailbox.Label("L1"), "g1"))
        assertEquals(1, state.count(Mailbox.Snoozed, "g1"))
        assertEquals(2, state.count(Mailbox.Reminders, "g1"))
        // Sent and Starred show no count.
        assertEquals(0, state.count(Mailbox.Sent, "g1"))
        assertEquals(0, state.count(Mailbox.Starred, "g1"))
        assertEquals(2L, state.wakeTime(ThreadKey("g1", "r1")))
    }

    @Test fun sectionsFollowTheEnginesOrder() = runTest {
        val state = started(FakeEngine(listOf(gmail)).apply { divide("g1") }, this).state.value
        assertEquals(listOf(Mailbox.Inbox) + InboxSplit.gmail.map { it.mailbox }, state.mailboxes("g1", MailboxSection.SPLIT).map { it.mailbox })
        assertEquals(listOf(Mailbox.Starred), state.mailboxes("g1", MailboxSection.MAILBOXES).map { it.mailbox })
        assertEquals(mapOf("L1" to "Travel"), state.labelNames("g1"))
    }

    // Any mailbox's listing

    @Test fun listsAnyMailboxFromTheDeviceThenUpToDate() = runTest {
        val engine = FakeEngine(listOf(imap))
        val sent = ListingKey("i1", Mailbox.Sent)
        engine.cached[sent] = listOf(row("old"))
        engine.pages[sent] = ThreadPage(listOf(row("old"), row("new")), "p2")
        val model = started(engine, this)

        model.showListing(sent)
        val listing = model.state.value.listings[sent]!!
        // After the refresh, the rows as the device keeps them, with the server's next page.
        assertEquals(listOf("old"), listing.threads.map { it.id })
        assertEquals("p2", listing.nextPage)
        assertTrue(listing.isFresh)
        assertFalse(listing.isRefreshing)
        assertTrue("refreshMailbox i1 sent" in engine.calls)
    }

    @Test fun loadsTheNextPageOnce() = runTest {
        val engine = FakeEngine(listOf(imap))
        val label = ListingKey("i1", Mailbox.Label("L1"))
        engine.cached[label] = listOf(row("a"), row("b"))
        engine.pages[label] = ThreadPage(emptyList(), "p2")
        engine.more[label] = ThreadPage(listOf(row("b"), row("c")), null)
        val model = started(engine, this)
        model.showListing(label)

        model.loadMoreMailbox(label)
        val listing = model.state.value.listings[label]!!
        // What was listed already is not listed twice.
        assertEquals(listOf("a", "b", "c"), listing.threads.map { it.id })
        assertNull(listing.nextPage)
        model.loadMoreMailbox(label)
        assertEquals(1, engine.calls.count { it.startsWith("loadMore") })
    }

    @Test fun anExpiredChangeFeedIsListedAfresh() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("a"))
        engine.failingOnce["refreshMailbox"] = NimbraException.HistoryExpired()
        val model = started(engine, this)
        assertEquals(2, engine.calls.count { it == "refreshMailbox i1 inbox" })
        assertTrue(model.state.value.inboxListing!!.isFresh)
    }

    /** "a" to "d" of Sent in two pages, [end]: the second is the last. Then checked with [kept] on the phone and [next] after it. */
    private suspend fun TestScope.checkedAgain(kept: List<String>, next: String?, end: Boolean): Listing {
        val engine = FakeEngine(listOf(imap))
        val sent = ListingKey("i1", Mailbox.Sent)
        engine.cached[sent] = listOf(row("a"), row("b"))
        engine.pages[sent] = ThreadPage(emptyList(), "p2")
        engine.more[sent] = ThreadPage(listOf(row("c"), row("d")), if (end) null else "p3")
        val model = started(engine, this)
        model.showListing(sent)
        model.loadMoreMailbox(sent)
        engine.cached[sent] = kept.map { row(it) }
        engine.pages[sent] = ThreadPage(emptyList(), next)
        model.refresh(sent)
        return model.state.value.listings.getValue(sent).also { listing -> assertEquals(kept, listing.threads.map { it.id }) }
    }

    @Test fun theEndStaysKnownWhileEveryRowDoes() = runTest {
        // Blocked mail is not listed, so the engine finds a page after fewer rows than the server has.
        assertNull(checkedAgain(listOf("new", "a", "b", "c", "d"), next = "p2", end = true).nextPage)
        assertEquals("p3", checkedAgain(listOf("new", "a", "b", "c", "d"), next = "p2", end = false).nextPage)
    }

    @Test fun aListThatLostItsOlderRowsHasMore() = runTest {
        assertEquals("p2", checkedAgain(listOf("new", "a"), next = "p2", end = true).nextPage)
    }

    @Test fun olderMailThatCameInMayHaveMoreAfterIt() = runTest {
        assertEquals("p2", checkedAgain(listOf("a", "b", "c", "d", "older"), next = "p2", end = true).nextPage)
    }

    @Test fun aListThatLostItsOlderRowsGoesOnRightAfterTheFirstPage() = runTest {
        assertEquals("p2", checkedAgain(listOf("new", "a"), next = "p2", end = false).nextPage)
    }

    @Test fun theEndOfAllInboxesStaysKnownAtAMailCheck() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        engine.allInboxRows = (1..40).map { row("g$it", account = "g1", seconds = 1_800_000_000L - it) } + row("i", account = "i1")
        val inbox = ListingKey("g1", Mailbox.Inbox)
        engine.cached[inbox] = engine.allInboxRows.filter { it.accountId == "g1" }.take(30)
        engine.pages[inbox] = ThreadPage(emptyList(), "p2")
        val model = started(engine, this)
        model.showListing(ListingKey.allInboxes)
        assertNotNull(model.state.value.listings[ListingKey.allInboxes]?.nextPage)
        model.loadMoreListing(ListingKey.allInboxes)
        assertNull(model.state.value.listings[ListingKey.allInboxes]?.nextPage)
        // One account's check, then every account's.
        model.refresh(inbox)
        assertNull(model.state.value.listings[ListingKey.allInboxes]?.nextPage)
        model.refreshAll()
        assertNull(model.state.value.listings[ListingKey.allInboxes]?.nextPage)
        assertEquals(41, model.state.value.listings[ListingKey.allInboxes]?.threads?.size)
    }

    // All inboxes

    @Test fun allInboxesMergesEveryAccountNewestFirst() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        engine.allInboxRows = listOf(
            row("b", account = "g1", unread = true, seconds = 1_800_000_000),
            row("a", account = "i1", seconds = 1_700_000_000, labels = listOf("INBOX", "L1")),
        )
        val model = started(engine, this)

        model.showListing(ListingKey.allInboxes)
        val state = model.state.value
        val threads = state.listings[ListingKey.allInboxes]!!.threads
        assertEquals(listOf("b", "a"), threads.map { it.id })
        // Each row names its own account's labels, and carries its account.
        assertEquals(listOf("Travel"), state.labelNames(threads.last(), ""))
        assertEquals("ana@gmail.com", state.account(threads.first().accountId!!)?.email)
        assertEquals(1, state.inboxUnread("g1"))
        assertEquals(1, state.allInboxesUnread)
        assertTrue(state.listings[ListingKey.allInboxes]!!.isFresh)
        assertTrue("allInboxes 30" in engine.calls)
        // A thread of a merged list is found by its own account.
        assertEquals("a", state.row(ThreadKey("i1", "a"))?.id)
    }

    @Test fun theInboxTabMergesEveryAccountOnThePhone() = runTest {
        val model = model(SampleEngine(), this)
        model.start()
        model.setInboxMergesAccounts(true)
        var state = model.state.value
        assertTrue(state.isInboxMerged)
        assertEquals(ListingKey.allInboxes, state.inboxKey)
        assertEquals(listOf("launch", "payout", "audit", "offsite", "issues", "website", "moodboard"), state.inboxListing?.threads?.map { it.id })
        assertEquals(3, state.unreadCount(null))

        // A category lists every Gmail account's.
        model.selectSplit(InboxSplit.UPDATES)
        assertEquals(listOf("payout", "issues"), model.state.value.inboxListing?.threads?.map { it.id })

        // The account menu picks one account's inbox, at its whole Inbox.
        model.showInboxOf(SampleData.personal.id)
        state = model.state.value
        assertFalse(state.isInboxMerged)
        assertNull(state.split)
        assertEquals(ListingKey(SampleData.personal.id, Mailbox.Inbox), state.inboxKey)
        assertEquals(listOf("moodboard"), state.inboxListing?.threads?.map { it.id })

        model.showInboxOf(null)
        assertTrue(model.state.value.isInboxMerged)
    }

    @Test fun everyAccountsMailboxesAddUp() = runTest {
        val model = model(SampleEngine(), this)
        model.start()
        model.showEveryAccountsMailboxes()
        val state = model.state.value
        assertEquals(
            listOf(Mailbox.Starred, Mailbox.Important, Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts, Mailbox.Sent, Mailbox.Spam, Mailbox.Trash),
            state.everyAccountMailboxes,
        )
        assertEquals(3, state.everyCount(Mailbox.Drafts))
        assertEquals(3, state.everyCount(Mailbox.Reminders))
        assertFalse(state.showsEveryAccount)

        model.showListing(ListingKey.every(Mailbox.Sent))
        val sent = model.state.value.listings[ListingKey.every(Mailbox.Sent)]!!.threads
        assertEquals(listOf("sent-launch", "sent-audit", "sent-offsite"), sent.map { it.id })
        assertTrue(sent.all { it.accountId == SampleData.work.id })
    }

    @Test fun withoutGmailEveryAccountHasNoImportant() = runTest {
        val other = imap.copy(id = "i2", email = "ben@example.org")
        val state = started(FakeEngine(listOf(imap, other)), this).state.value
        assertFalse(Mailbox.Important in state.everyAccountMailboxes)
    }

    @Test fun sampleMailboxesListAsTheFramesShowThem() = runTest {
        val model = model(SampleEngine(), this)
        model.start()
        val work = SampleData.work.id
        model.showListing(ListingKey(work, Mailbox.Drafts))
        model.showListing(ListingKey(work, Mailbox.Label(SampleData.labelId("Travel"))))
        model.showListing(ListingKey(work, Mailbox.Reminders))
        val state = model.state.value
        assertEquals(listOf("draft-launch", "draft-audit", "draft-holiday"), state.listings[ListingKey(work, Mailbox.Drafts)]?.threads?.map { it.id })
        assertEquals(listOf("offsite", "sent-offsite"), state.listings[ListingKey(work, Mailbox.Label("Label_Travel"))]?.threads?.map { it.id })
        assertEquals(3, state.listings[ListingKey(work, Mailbox.Reminders)]?.threads?.size)
        assertNotNull(state.wakeTime(ThreadKey(work, "sent-launch")))
        // Rows carry label ids; the list names them.
        val launch = state.inboxListing!!.threads.first { it.id == "launch" }
        assertEquals(listOf("Needs reply", "Product", "Due Fri"), state.labelNames(launch, work))
    }

    // The accounts' order

    @Test fun movesAnAccountAndKeepsTheEnginesOrder() = runTest {
        val engine = FakeEngine(listOf(gmail, gmail2, imap))
        val model = started(engine, this)
        // The last to the top.
        model.moveAccount(2, 0)
        assertTrue("moveAccount i1 0" in engine.calls)
        assertEquals(listOf("i1", "g1", "g2"), model.state.value.accounts.map { it.id })
        // The first past the second.
        model.moveAccount(0, 1)
        assertTrue("moveAccount i1 1" in engine.calls)
        assertEquals(listOf("g1", "i1", "g2"), model.state.value.accounts.map { it.id })
        // Dropped where it was: nothing to keep.
        val before = engine.calls.size
        model.moveAccount(1, 1)
        assertEquals(before, engine.calls.size)
    }

    @Test fun aRefusedMoveShowsTheEnginesOrder() = runTest {
        val engine = FakeEngine(listOf(gmail, gmail2))
        val model = started(engine, this)
        engine.failing["moveAccount"] = NimbraException.Failed("Disk full")
        model.moveAccount(1, 0)
        assertEquals(listOf("g1", "g2"), model.state.value.accounts.map { it.id })
        assertEquals(MailError.Failed("Disk full"), model.state.value.alert)
    }

    // Groups and routes

    @Test fun listsGroupAsTheFramesDo() {
        // Thursday, November 26, 2026, 9:41.
        val now = Instant.parse("2026-11-26T09:41:00Z")
        fun day(days: Long) = row("d$days", seconds = now.plusSeconds(days * 86_400).epochSecond)
        fun group(rows: List<com.riangle.nimbra.core.ThreadRow>, kind: ThreadGroup.Kind) =
            ThreadGroup.group(rows, kind, now = now, zone = ZoneOffset.UTC, locale = Locale.US)

        val past = group(listOf(day(0), day(-2), day(-23), day(-40)), ThreadGroup.Kind.Past)
        assertEquals(listOf(ThreadGroup.Title.ThisWeek, ThreadGroup.Title.ThisMonth, ThreadGroup.Title.Earlier), past.map { it.title })
        assertEquals(listOf("d0", "d-2"), past[0].threads.map { it.id })

        val upcoming = group(listOf(day(1), day(4), day(20)), ThreadGroup.Kind.Upcoming)
        assertEquals(listOf(ThreadGroup.Title.Tomorrow, ThreadGroup.Title.NextWeek, ThreadGroup.Title.Later), upcoming.map { it.title })

        val inbox = group(listOf(day(0), day(-1)), ThreadGroup.Kind.Inbox)
        assertEquals(listOf(ThreadGroup.Title.Today, ThreadGroup.Title.Earlier), inbox.map { it.title })
    }

    @Test fun everyMailboxHasARoute() {
        val all = listOf(
            Mailbox.Inbox, Mailbox.Starred, Mailbox.Important, Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts,
            Mailbox.Sent, Mailbox.Done, Mailbox.AllMail, Mailbox.Spam, Mailbox.Trash, Mailbox.Label("Label_a:b"),
        ) + InboxSplit.gmail.map { it.mailbox }
        for (mailbox in all) assertEquals(mailbox, mailboxOf(mailbox.routeId))
        assertNull(mailboxOf("nowhere"))
    }

    @Test fun theInboxFilterKeepsTheUnread() {
        val rows = listOf(row("a", unread = true), row("b"))
        assertEquals(listOf("a"), InboxFilter.Unread.apply(rows).map { it.id })
        assertEquals(rows, InboxFilter.All.apply(rows))
    }

    // Cancellation

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun ioModel(engine: MailEngine, scope: TestScope) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.IO, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun aCancelledRefreshDoesNotBlockLaterRefreshes() = runTest {
        val base = FakeEngine(listOf(imap))
        val inbox = ListingKey("i1", Mailbox.Inbox)
        base.cached[inbox] = listOf(row("old"))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var blockNext = false
        val engine = object : MailEngine by base {
            override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage {
                if (blockNext) {
                    blockNext = false
                    entered.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                return base.refreshMailbox(accountId, mailbox)
            }
        }
        val model = ioModel(engine, this)
        model.openEngine()
        model.reloadAccounts()
        model.refresh(inbox)
        assertEquals(listOf("old"), model.state.value.listings[inbox]?.threads?.map { it.id })

        blockNext = true
        val cancelled = launch { model.refresh(inbox) }
        runCurrent()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertTrue(model.state.value.listings[inbox]?.isRefreshing == true)
        cancelled.cancel()
        release.countDown()
        cancelled.join()

        assertFalse(model.state.value.listings[inbox]?.isRefreshing == true)
        base.cached[inbox] = listOf(row("new"), row("old"))
        model.refresh(inbox)
        assertEquals(listOf("new", "old"), model.state.value.listings[inbox]?.threads?.map { it.id })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun aCancelledEveryAccountRefreshDoesNotBlockLaterRefreshes() = runTest {
        val base = FakeEngine(listOf(gmail, imap))
        base.allInboxRows = listOf(row("old", account = "g1"))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var blockNext = false
        val engine = object : MailEngine by base {
            override fun allInboxes(perAccount: UInt): AllInboxesPage {
                if (blockNext) {
                    blockNext = false
                    entered.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                return base.allInboxes(perAccount)
            }
        }
        val model = ioModel(engine, this)
        model.openEngine()
        model.reloadAccounts()
        model.refreshEvery(Mailbox.Inbox)
        assertEquals(listOf("old"), model.state.value.listings[ListingKey.allInboxes]?.threads?.map { it.id })

        blockNext = true
        val cancelled = launch { model.refreshEvery(Mailbox.Inbox) }
        runCurrent()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertTrue(model.state.value.listings[ListingKey.allInboxes]?.isRefreshing == true)
        cancelled.cancel()
        release.countDown()
        cancelled.join()

        assertFalse(model.state.value.listings[ListingKey.allInboxes]?.isRefreshing == true)
        base.allInboxRows = listOf(row("new", account = "i1"), row("old", account = "g1"))
        model.refreshEvery(Mailbox.Inbox)
        assertEquals(listOf("new", "old"), model.state.value.listings[ListingKey.allInboxes]?.threads?.map { it.id })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun aCancelledLoadMoreDoesNotBlockLaterPages() = runTest {
        val base = FakeEngine(listOf(imap))
        val label = ListingKey("i1", Mailbox.Label("L1"))
        base.cached[label] = listOf(row("a"))
        base.pages[label] = ThreadPage(listOf(row("a")), "p2")
        base.more[label] = ThreadPage(listOf(row("b")), null)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var blockNext = true
        val engine = object : MailEngine by base {
            override fun loadMore(accountId: String, mailbox: Mailbox, page: String): ThreadPage {
                if (blockNext) {
                    blockNext = false
                    entered.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                return base.loadMore(accountId, mailbox, page)
            }
        }
        val model = ioModel(engine, this)
        model.openEngine()
        model.reloadAccounts()
        model.refresh(label)

        val cancelled = launch { model.loadMore(label) }
        runCurrent()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertTrue(model.state.value.listings[label]?.isLoadingMore == true)
        cancelled.cancel()
        release.countDown()
        cancelled.join()

        assertFalse(model.state.value.listings[label]?.isLoadingMore == true)
        model.loadMore(label)
        assertEquals(listOf("a", "b"), model.state.value.listings[label]?.threads?.map { it.id })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun aCancelledEveryAccountLoadMoreDoesNotBlockLaterPages() = runTest {
        val base = FakeEngine(listOf(gmail, imap))
        base.allInboxRows = (1..ALL_INBOXES_PAGE.toInt()).map { row("t$it", account = "g1") }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var blockNext = false
        val engine = object : MailEngine by base {
            override fun allInboxes(perAccount: UInt): AllInboxesPage {
                if (blockNext) {
                    blockNext = false
                    entered.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                return base.allInboxes(perAccount)
            }
        }
        val model = ioModel(engine, this)
        model.openEngine()
        model.reloadAccounts()
        model.refreshEvery(Mailbox.Inbox)
        assertNotNull(model.state.value.listings[ListingKey.allInboxes]?.nextPage)

        blockNext = true
        val cancelled = launch { model.loadMoreEvery(Mailbox.Inbox) }
        runCurrent()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertTrue(model.state.value.listings[ListingKey.allInboxes]?.isLoadingMore == true)
        cancelled.cancel()
        release.countDown()
        cancelled.join()

        assertFalse(model.state.value.listings[ListingKey.allInboxes]?.isLoadingMore == true)
        assertFalse(model.state.value.listings[ListingKey.allInboxes]?.isRefreshing == true)
        base.allInboxRows = base.allInboxRows + row("older", account = "g1")
        model.loadMoreEvery(Mailbox.Inbox)
        assertTrue("older" in model.state.value.listings[ListingKey.allInboxes]?.threads.orEmpty().map { it.id })
    }
}
