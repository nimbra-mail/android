package com.riangle.nimbra.model

import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.NotificationResponder
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.design.contrast
import com.riangle.nimbra.design.spaceInk
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Spaces: what the Space shown scopes, where a Space opens, its changes, muting and the dot (iOS: SpacesTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class SpacesTest {
    private fun model(engine: SpacesEngine, scope: TestScope, settings: DeviceSettings = DeviceSettings()) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        device = Device(settings = settings),
    )

    /** g1 and g2 in Work (shown), i1 in Personal, nothing in Side project. */
    private fun threeSpaces(base: FakeEngine = FakeEngine(listOf(gmail, gmail2, imap))) =
        SpacesEngine(base, SpacesEngine.three(work = listOf("g1", "g2"), personal = listOf("i1")))

    private fun AppModel.ids() = state.value.spaceAccounts.map { it.id }

    @Test fun aSearchEndsWithItsSpace() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.searchOpened(everyAccount = true)
        model.find("lunch plans")
        model.hiddenSearch = "what was looked for"
        val run = model.searchRun
        model.switchSpace("personal")
        // What a server still answers to it is left out, and nothing says it is under way.
        assertTrue(model.searchRun > run)
        assertNull(model.hiddenSearch)
        assertFalse(model.state.value.search.isFinding)
        assertNull(model.state.value.search.answered)
    }

    // Scoping

    @Test fun withoutSpacesEveryAccountIsListed() = runTest {
        val model = model(SpacesEngine(FakeEngine(listOf(gmail, gmail2, imap))), this).also { it.start() }
        val state = model.state.value
        assertTrue(state.spaces.isEmpty())
        assertEquals("", state.activeSpace)
        assertEquals(listOf("g1", "g2", "i1"), model.ids())
        assertEquals(listOf("g1", "g2", "i1"), state.fromAccounts(null).map { it.id })
        model.setInboxMergesAccounts(true)
        assertTrue(model.state.value.isInboxMerged)
    }

    @Test fun scopedListsFollowTheSpaceShown() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        base.counts["g1"] = listOf(LabelCount("INBOX", 2u, 0u))
        base.counts["g2"] = listOf(LabelCount("INBOX", 1u, 0u))
        base.counts["i1"] = listOf(LabelCount("INBOX", 5u, 0u))
        // The engine's All inboxes reports each inbox's unread as its counts do: the fake counts
        // the unread rows it lists, so each account lists as many as its count says.
        base.allInboxRows = listOf("g1" to 2, "g2" to 1, "i1" to 5).flatMap { (account, unread) ->
            (1..unread).map { FakeEngine.row("$account-$it", account = account, unread = true) }
        }
        val model = model(threeSpaces(base), this).also { it.start() }
        model.setInboxMergesAccounts(true)
        var state = model.state.value
        assertEquals("the Space shown at first", "work", state.activeSpace)
        assertEquals("Work's accounts", listOf("g1", "g2"), model.ids())
        assertTrue("the account shown is Work's: ${state.accountId}", state.accountId in listOf("g1", "g2"))
        assertTrue("Work's two inboxes are merged", state.isInboxMerged)
        // All inboxes counts the Space's inboxes only.
        assertEquals("All inboxes' unread in Work", 3, state.allInboxesUnread)
        assertEquals("the merged Inbox's unread in Work", 3, state.unreadCount(null))

        model.switchSpace("personal")
        state = model.state.value
        assertEquals("the Space shown after switching", "personal", state.activeSpace)
        assertEquals("Personal's accounts", listOf("i1"), model.ids())
        assertEquals("the account shown in Personal", "i1", state.accountId)
        // One account: no All inboxes, no merging.
        assertFalse("All inboxes with one account", state.showsEveryAccount)
        assertFalse("a merged Inbox with one account", state.isInboxMerged)
        assertEquals("All inboxes' unread in Personal", 5, state.allInboxesUnread)
    }

    @Test fun fromOffersTheSpacesAccountsAndTheCurrentOne() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        val state = model.state.value
        assertEquals(listOf("g1", "g2"), state.fromAccounts(null).map { it.id })
        assertEquals(listOf("g1", "g2"), state.fromAccounts("g2").map { it.id })
        // A reply from another Space's account keeps that account in the menu.
        assertEquals(listOf("g1", "g2", "i1"), state.fromAccounts("i1").map { it.id })
        assertTrue(state.defaultFrom in listOf("g1", "g2"))
    }

    // Where a Space opens

    @Test fun aSpaceOpensWhereItWasLeft() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.setShowsEveryAccount(true)
        model.switchSpace("personal")
        model.switchSpace("work")
        assertTrue(model.state.value.showsEveryAccount)

        model.setShowsEveryAccount(false)
        model.selectAccount("g2")
        model.switchSpace("personal")
        assertEquals("i1", model.state.value.accountId)
        model.switchSpace("work")
        assertEquals("g2", model.state.value.accountId)
        assertFalse(model.state.value.showsEveryAccount)
    }

    @Test fun aSpaceNeverLeftOpensAllInboxesItsInboxOrEmpty() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        val keeper = SpacesEngine.three(work = listOf("g1"), personal = listOf("g2", "i1"))
        val model = model(SpacesEngine(base, keeper), this).also { it.start() }
        // Two accounts: All inboxes.
        model.switchSpace("personal")
        assertTrue(model.state.value.showsEveryAccount)
        assertTrue(model.state.value.accountId in listOf("g2", "i1"))
        // One account: its Inbox.
        model.switchSpace("work")
        assertEquals("g1", model.state.value.accountId)
        assertFalse(model.state.value.showsEveryAccount)
        // None: the empty Space, no account shown.
        model.switchSpace("side")
        assertNull(model.state.value.accountId)
        assertTrue(model.state.value.spaceAccounts.isEmpty())
        assertNull(model.state.value.inboxKey)
    }

    @Test fun swipingStopsAtEitherEnd() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.switchSpaceBy(-1)
        assertEquals("work", model.state.value.activeSpace)
        model.switchSpaceBy(1)
        assertEquals("personal", model.state.value.activeSpace)
        model.switchSpaceBy(1)
        model.switchSpaceBy(1)
        assertEquals("side", model.state.value.activeSpace)
    }

    // Changing

    @Test fun theFirstSpaceLeavesTheOtherAccountsInPersonal() = runTest {
        val engine = SpacesEngine(FakeEngine(listOf(gmail, gmail2, imap)))
        val model = model(engine, this).also { it.start() }
        model.createSpace("Personal", "Work", "briefcase", "#4a86e8", moving = listOf("g2"), switches = true)
        val state = model.state.value
        assertEquals(listOf("Personal", "Work"), state.spaces.map { it.name })
        assertEquals(state.spaces[1].id, state.activeSpace)
        assertEquals(listOf("house", "briefcase"), state.spaces.map { it.icon })
        assertEquals(listOf("g2"), model.ids())
        assertEquals("g2", state.accountId)
        // The rest stay in the first Space.
        assertEquals(listOf("g1", "i1"), state.accountsIn(state.spaces[0].id).map { it.id })
    }

    @Test fun theFirstSpaceWithEveryAccountStandsAlone() = runTest {
        val model = model(SpacesEngine(FakeEngine(listOf(gmail, gmail2, imap))), this).also { it.start() }
        model.createSpace("Personal", "Work", "briefcase", null, moving = listOf("g1", "g2", "i1"), switches = true)
        val state = model.state.value
        assertEquals(listOf("Work"), state.spaces.map { it.name })
        assertEquals(state.spaces[0].id, state.activeSpace)
        assertEquals(listOf("g1", "g2", "i1"), model.ids())
    }

    @Test fun aNewSpaceFromSettingsDoesNotSwitch() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.createSpace("Personal", "Family", null, null, moving = emptyList(), switches = false)
        assertEquals("work", model.state.value.activeSpace)
        assertEquals(4, model.state.value.spaces.size)
    }

    @Test fun aNewSpaceTakesTheFirstColourNoSpaceWears() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        val palette = FakeFunctions().colorPalette().map { it.hex }
        // Blue, Mint and Orange are taken: Red is the first free.
        assertEquals("#fb4c2f", model.state.value.freeSpaceColor(palette))
    }

    @Test fun deletingOneOfTwoKeepsTheOtherWithEveryAccount() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        val keeper = SampleSpaces(
            list = listOf(
                com.riangle.nimbra.core.Space("work", "Work", null, null, false),
                com.riangle.nimbra.core.Space("personal", "Personal", null, null, false),
            ),
            accountSpaces = mutableMapOf("g1" to "work", "g2" to "work", "i1" to "personal"),
            active = "personal",
        )
        val model = model(SpacesEngine(base, keeper), this).also { it.start() }
        assertEquals(listOf("i1"), model.ids())
        model.removeSpace("work")
        assertEquals(listOf("personal"), model.state.value.spaces.map { it.id })
        assertEquals("personal", model.state.value.activeSpace)
        assertEquals(listOf("g1", "g2", "i1"), model.ids())
        // The last one deleted: no Spaces.
        model.removeSpace("personal")
        assertTrue(model.state.value.spaces.isEmpty())
        assertEquals(listOf("g1", "g2", "i1"), model.ids())
    }

    @Test fun deletingTheSpaceShownOpensTheFirstLeft() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.switchSpace("personal")
        model.removeSpace("personal")
        val state = model.state.value
        assertEquals("work", state.activeSpace)
        assertEquals(listOf("work", "side"), state.spaces.map { it.id })
        // Its account went to the first Space, now shown where it was left (g1's Inbox).
        assertEquals(listOf("g1", "g2", "i1"), model.ids())
        assertEquals("g1", state.accountId)
        assertFalse(state.showsEveryAccount)
    }

    @Test fun movingAnAccountIntoAnEmptySpaceOpensOnIt() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.switchSpace("side")
        assertNull(model.state.value.accountId)
        model.setAccountSpace("i1", "side")
        assertEquals("side", model.state.value.activeSpace)
        assertEquals("i1", model.state.value.accountId)
        assertEquals(listOf("i1"), model.ids())
    }

    @Test fun theAccountShownMovedAwayIsFollowed() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.setShowsEveryAccount(false)
        model.selectAccount("g2")
        model.setAccountSpace("g2", "personal")
        assertEquals("personal", model.state.value.activeSpace)
        assertEquals("g2", model.state.value.accountId)
    }

    @Test fun withoutSpacesMovingAnAccountKeepsAllInboxes() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        base.allInboxRows = listOf(FakeEngine.row("a", account = "g1"))
        val model = model(SpacesEngine(base), this).also { it.start() }
        model.refreshEvery(Mailbox.Inbox)
        assertEquals(listOf("a"), model.state.value.listings[ListingKey.allInboxes]?.threads?.map { it.id })
        model.moveAccount(0, 2)
        assertEquals(listOf("g2", "i1", "g1"), model.state.value.accounts.map { it.id })
        // Nothing is scoped without Spaces: the list stays as it was.
        assertEquals(listOf("a"), model.state.value.listings[ListingKey.allInboxes]?.threads?.map { it.id })
        assertFalse("cachedAllInboxes" in base.calls.drop(base.calls.indexOfLast { it.startsWith("moveAccount") }))
    }

    @Test fun reorderingAccountsInASpaceKeepsItsLists() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        base.allInboxRows = listOf(FakeEngine.row("a", account = "g1"))
        val model = model(threeSpaces(base), this).also { it.start() }
        model.refreshEvery(Mailbox.Inbox)
        model.moveListedAccount(1, 0)
        assertEquals(listOf("g2", "g1"), model.ids())
        assertEquals(listOf("a"), model.state.value.listings[ListingKey.allInboxes]?.threads?.map { it.id })
    }

    @Test fun theOnlyAccountMovedAwayIsFollowedNotLeftInAnEmptySpace() = runTest {
        val model = model(threeSpaces(), this).also { it.start() }
        model.switchSpace("personal")
        assertEquals("i1", model.state.value.accountId)
        // From Settings: Work's sheet takes Personal's only account.
        model.updateSpace("work", "Work", "briefcase", "#4a86e8", moving = listOf("i1"))
        assertEquals("work", model.state.value.activeSpace)
        assertEquals("i1", model.state.value.accountId)
    }

    @Test fun aSpaceMadeOrMovedFirstMovesNoAccount() {
        val keeper = SampleSpaces()
        val ids = listOf("g1", "i1")
        keeper.adopt(ids)
        val work = keeper.add("Personal", "Work", null, null, emptySet(), ids)
        val first = keeper.spaces()[0].id
        assertEquals(first, keeper.spaceOf("g1"))
        // Work first: the accounts stay in Personal, which stays shown.
        keeper.move(work, 0u, ids)
        assertEquals(first, keeper.spaceOf("g1"))
        assertEquals(first, keeper.active())
        // An account added now joins the Space shown.
        keeper.switch(work)
        keeper.adopt(ids + "new")
        assertEquals(work, keeper.spaceOf("new"))
    }

    @Test fun puttingAccountsInOrderWithinASpace() = runTest {
        val base = FakeEngine(listOf(gmail, imap, gmail2))
        val keeper = SpacesEngine.three(work = listOf("g1", "g2"), personal = listOf("i1"))
        val model = model(SpacesEngine(base, keeper), this).also { it.start() }
        assertEquals(listOf("g1", "g2"), model.ids())
        // g2 first among Work's: it takes g1's place among every account.
        model.moveListedAccount(1, 0)
        assertEquals(listOf("g2", "g1"), model.ids())
        assertTrue("moveAccount g2 0" in base.calls)
    }

    // Every account's lists

    @Test fun anEveryAccountLoadStartedInOneSpaceNeverLandsInAnother() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        base.counts["g1"] = listOf(LabelCount("INBOX", 7u, 9u))
        base.allInboxRows = listOf(FakeEngine.row("personal", account = "g1", unread = true))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var blockNext = false
        val gated = object : MailEngine by base {
            override fun allInboxes(perAccount: UInt): AllInboxesPage {
                if (!blockNext) return AllInboxesPage(emptyList(), emptyList(), 0u)
                blockNext = false
                // Personal's All inboxes, held on its way.
                val page = base.allInboxes(perAccount)
                entered.countDown()
                release.await(5, TimeUnit.SECONDS)
                return page
            }
        }
        val keeper = SpacesEngine.three(work = listOf("g2"), personal = listOf("g1", "i1")).also { it.switch("personal") }
        val model = AppModel(
            open = { EngineHost(SpacesEngine(gated, keeper), OAuthConfig.make("", "", "x"), Dispatchers.IO, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )
        model.openEngine()
        model.reloadAccounts()
        // Listed once, so the held refresh goes straight to the network: a first one reads the
        // device first, and its answer would wait for this thread, held on `entered` below.
        model.refreshEvery(Mailbox.Inbox)
        assertEquals("g1's inbox unread before the race", 7, model.state.value.inboxUnread("g1"))

        blockNext = true
        val refreshing = launch { model.refreshEvery(Mailbox.Inbox) }
        runCurrent()
        assertTrue("Personal's All inboxes reached the engine", entered.await(5, TimeUnit.SECONDS))
        // Work is shown while Personal's list is on its way.
        base.allInboxRows = emptyList()
        model.switchSpaceNow("work")
        release.countDown()
        refreshing.join()

        val state = model.state.value
        assertEquals("the Space shown after the race", "work", state.activeSpace)
        // Nothing of it landed in Work: no rows, no unread.
        val rows = state.listings[ListingKey.allInboxes]?.threads.orEmpty().map { it.id }
        assertTrue("Personal's row landed in Work's All inboxes: $rows", "personal" !in rows)
        assertEquals("g1's inbox unread after the race", 7, state.inboxUnread("g1"))
    }

    // Emptying a bin

    @Test fun emptyingEveryAccountsTrashEmptiesOnlyTheSpaceShown() = runTest {
        val parity = ParityEngine(FakeEngine(listOf(gmail, gmail2, imap)))
        parity.binned["g1"] = mutableMapOf(MessageBin.TRASH to 2u)
        parity.binned["g2"] = mutableMapOf(MessageBin.TRASH to 1u)
        parity.binned["i1"] = mutableMapOf(MessageBin.TRASH to 3u)
        val model = model(SpacesEngine(parity, SpacesEngine.three(work = listOf("g1", "g2"), personal = listOf("i1"))), this).also { it.start() }
        val every = ListingKey.every(Mailbox.Trash)
        assertEquals(listOf("g1", "g2"), model.state.value.binAccounts(every))
        assertEquals(EmptyBinOutcome.Emptied(3), model.emptyBin(every))
        assertTrue("emptyBin g1 TRASH" in parity.base.calls)
        assertTrue("emptyBin g2 TRASH" in parity.base.calls)
        // Personal's Trash is never touched from Work's.
        assertFalse(parity.base.calls.any { it.startsWith("emptyBin i1") })
    }

    // The dot

    @Test fun theDotSumsOnlyAnotherSpacesUnreadAndIsGreyWhenMuted() = runTest {
        val base = FakeEngine(listOf(gmail, gmail2, imap))
        base.counts["g1"] = listOf(LabelCount("INBOX", 2u, 0u))
        base.counts["i1"] = listOf(LabelCount("INBOX", 3u, 0u))
        val model = model(threeSpaces(base), this).also { it.start() }
        val state = model.state.value
        // Never on the Space shown, nor without unread mail.
        assertNull(state.spaceDot("work"))
        assertNull(state.spaceDot("side"))
        assertEquals(SpaceDot(3, muted = false), state.spaceDot("personal"))
        model.muteSpace("personal", true)
        assertEquals(SpaceDot(3, muted = true), model.state.value.spaceDot("personal"))
    }

    // Notifications

    @Test fun aMutedSpacesAccountIsSilentAndALocalMuteStillWorks() = runTest {
        val notify = NotifyEngine(FakeEngine(listOf(gmail, imap)))
        val engine = SpacesEngine(notify, SpacesEngine.three(work = listOf("g1"), personal = listOf("i1")))
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, this, notifier)
        model.start()
        model.loadNotificationSettings()
        model.muteSpace("personal", true)
        assertFalse(model.state.value.notifiesNewMail("i1"))
        assertTrue(model.state.value.notifiesNewMail("g1"))

        notify.changes["g1"] = NotifyEngine.news(listOf("a"))
        notify.changes["i1"] = NotifyEngine.news(listOf("b"))
        model.checkForNewMail(canAsk = true)
        assertEquals(listOf("acct:g1:a"), notifier.shown.map { it.id })

        // The phone's own switch still silences an account in a Space that isn't muted.
        model.setNotifies(false, "g1")
        notify.changes["g1"] = NotifyEngine.news(listOf("c"))
        model.checkForNewMail(canAsk = true)
        assertEquals(listOf("acct:g1:a"), notifier.shown.map { it.id })
    }

    @Test fun aNotificationForAnotherSpacesAccountShowsItsSpaceFirst() = runTest {
        val notify = NotifyEngine(FakeEngine(listOf(gmail, imap)))
        notify.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(FakeEngine.row("a"))
        val engine = SpacesEngine(notify, SpacesEngine.three(work = listOf("g1"), personal = listOf("i1")))
        val model = notifyingModel(engine, this, FakeNotifier().apply { status = NotificationPermission.Allowed })
        model.start()
        assertEquals("work", model.state.value.activeSpace)
        model.answerNotification("acct:i1:a", NotificationResponder.OPEN)
        assertEquals("personal", model.state.value.activeSpace)
        // On the notified account: its Space has one, so its Inbox.
        assertEquals("i1", model.state.value.accountId)
        assertFalse(model.state.value.showsEveryAccount)
        assertEquals(ThreadKey("i1", "a"), model.state.value.notifications.notifiedThread)
    }

    @Test fun aNotificationOpensItsSpaceOnItsAccountInAllInboxes() = runTest {
        val notify = NotifyEngine(FakeEngine(listOf(gmail, gmail2, imap)))
        notify.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(FakeEngine.row("a"))
        val engine = SpacesEngine(notify, SpacesEngine.three(work = listOf("g1"), personal = listOf("g2", "i1")))
        val model = notifyingModel(engine, this, FakeNotifier().apply { status = NotificationPermission.Allowed })
        model.start()
        // Personal was left on g2's Inbox.
        model.switchSpace("personal")
        model.setShowsEveryAccount(false)
        model.selectAccount("g2")
        model.switchSpace("work")
        model.answerNotification("acct:i1:a", NotificationResponder.OPEN)
        val state = model.state.value
        assertEquals("personal", state.activeSpace)
        assertEquals("i1", state.accountId)
        assertTrue(state.showsEveryAccount)
    }

    // Backups

    @Test fun aBackupWithSpacesReplacesThemAndLands() = runTest {
        val engine = SpacesEngine(FakeEngine(listOf(gmail, gmail2, imap)))
        engine.imported = SpacesEngine.three(work = listOf("g1"), personal = listOf("g2", "i1")).also { it.switch("personal") }
        val model = model(engine, this).also { it.start() }
        val review = engine.reviewSettingsBackup(ByteArray(0))
        assertEquals(3u, review.spaces)
        model.importSettingsBackup(PendingBackupImport("Nimbra Settings.json", ByteArray(0), review))
        val state = model.state.value
        assertEquals("personal", state.activeSpace)
        assertEquals(listOf("g2", "i1"), model.ids())
        assertTrue(state.accountId in listOf("g2", "i1"))
    }

    // The sample

    @Test fun theSampleSpacesAreWorkPersonalAndSideProject() {
        val keeper = SampleSpaces.sample("Work", "Personal", "Side project", SampleData.work.id, SampleData.personal.id, SampleData.press.id)
        val engine = SampleEngine(accounts = SampleData.spaced, spaceKeeper = keeper)
        assertEquals(listOf("Work", "Personal", "Side project"), engine.spaces().map { it.name })
        assertEquals(listOf("briefcase", "house", "rocket"), engine.spaces().map { it.icon })
        assertEquals(engine.spaces()[0].id, engine.activeSpace())
        assertEquals(listOf(SampleData.work.id), engine.spaceAccounts())
        // Every Space has an account: Side project the press one.
        val bySpace = engine.accounts().groupBy({ it.space }, { it.id })
        assertEquals(listOf(SampleData.press.id), bySpace[engine.spaces()[2].id])
        // Without the flag, no Spaces.
        assertTrue(SampleEngine().spaces().isEmpty())
    }

    // The name

    @Test fun aNameIsCutAsTheEngineKeepsItNeverHalfAnEmoji() {
        val letters = "a".repeat(39)
        // A family emoji is five code points: it doesn't fit after 39 letters, and is never split.
        assertEquals("a family emoji after 39 letters", letters, spaceNameCut(letters + "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", 40))
        assertEquals("b".repeat(40), spaceNameCut("b".repeat(45), 40))
        assertEquals("WorkStuff", spaceNameCut("Work\nStuff", 40))
        // The sample engine counts as core does: code points.
        val keeper = SampleSpaces()
        keeper.add("Personal", "\uD83D\uDE00".repeat(45), null, null, emptySet(), emptyList())
        assertEquals(40, keeper.spaces()[1].name.codePointCount(0, keeper.spaces()[1].name.length))
    }

    // The chip

    @Test fun aGlyphReadsOnItsWashInLightAndDark() {
        val light = Color.White
        val dark = Color(red = 0x17, green = 0x17, blue = 0x1F)
        for (hex in FakeFunctions().colorPalette().map { it.hex }) {
            val color = com.riangle.nimbra.design.engineColor(hex)!!
            for ((base, isDark) in listOf(light to false, dark to true)) {
                val ink = spaceInk(color, base, isDark)
                val wash = Color(
                    red = base.red + (color.red - base.red) * 0.16f,
                    green = base.green + (color.green - base.green) * 0.16f,
                    blue = base.blue + (color.blue - base.blue) * 0.16f,
                )
                assertTrue("$hex on ${if (isDark) "dark" else "light"}", contrast(ink, wash) >= 2.99f)
            }
        }
    }
}
