package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.FolderRole
import com.riangle.nimbra.core.KeyImportProblem
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.ProtonPlace
import com.riangle.nimbra.core.RoleFolder
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SharedPlace
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An account's own settings: off and on, Always Bcc, the folders for its jobs, shared mailboxes, its Space's badge. */
class AccountSettingsTest {
    private val microsoft = Account(id = "m1", email = "ana@outlook.com", kind = AccountKind.MICROSOFT, isDefault = false, aliases = emptyList())

    private suspend fun TestScope.started(vararg accounts: Account, setUp: FakeEngine.() -> Unit = {}): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(accounts.toList()).apply(setUp)
        val model = FakeEngine.model(NotifyEngine(engine), this)
        model.start()
        return model to engine
    }

    // Off and on

    @Test fun anAccountTurnedOffIsOnlyInSettings() = runTest {
        val (model, engine) = started(gmail, gmail2, imap) {
            cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("a"))
            allInboxRows = listOf(row("a", "g1"), row("b", "g2"))
        }
        model.upkeep.store.setCursor("c9", "g1")
        assertTrue(model.turnOffAccountNow("g1"))
        val state = model.state.value
        assertEquals(listOf("g2", "i1"), state.accounts.map { it.id })
        assertEquals(listOf("g1", "g2", "i1"), state.allAccounts.map { it.id })
        assertEquals("g2", state.accountId)
        assertTrue(state.account("g1")!!.off)
        assertTrue(state.listings.keys.none { it.accountId == "g1" })
        assertTrue(state.listings.values.none { listing -> listing.threads.any { it.accountId == "g1" } })
        assertEquals(Toast.What.AccountTurnedOff("ana@gmail.com"), state.toast?.what)
        // Turned on again, it starts afresh rather than bringing up what came meanwhile.
        assertNull(model.upkeep.store.cursor("g1"))

        engine.calls.clear()
        model.checkForNewMail(canAsk = false)
        model.showInbox()
        assertTrue(engine.calls.none { "g1" in it.split(' ') })
    }

    /** A model with a message being written from g1, not saved yet. */
    private suspend fun TestScope.writing(): Triple<AppModel, ComposeEngine, Composer> {
        val engine = ComposeEngine(FakeEngine(listOf(gmail, imap))) { 0L }
        val model = FakeEngine.model(engine, this)
        model.start()
        model.startCompose()
        val composer = model.state.value.composer!!
        assertEquals("g1", composer.from)
        composer.text = "Hello"
        composer.written = "<div>Hello</div>"
        composer.changed()
        engine.base.calls.clear()
        return Triple(model, engine, composer)
    }

    private fun ComposeEngine.savesAndSwitches() = base.calls.filter { it.startsWith("saveDraft") || it.startsWith("turnOff") }

    @Test fun whatIsBeingWrittenIsSavedBeforeItsAccountGoesOff() = runTest {
        val (model, engine, composer) = writing()
        assertTrue(model.turnOffAccountNow("g1"))
        assertEquals(listOf("saveDraft g1 new", "turnOff g1"), engine.savesAndSwitches())
        assertEquals("Hello", engine.savedDrafts.single().body)
        assertFalse(composer.isDirty)
        assertNull(model.state.value.composer)
        assertTrue(model.state.value.switchingAccounts.isEmpty())
    }

    @Test fun whatIsTypedDuringTheSaveIsSavedToo() = runTest {
        val (model, engine, composer) = writing()
        engine.whileSaving = {
            composer.text = "Hello there"
            composer.changed()
        }
        assertTrue(model.turnOffAccountNow("g1"))
        assertEquals(listOf("saveDraft g1 new", "saveDraft g1 d1", "turnOff g1"), engine.savesAndSwitches())
        assertEquals("Hello there", engine.savedDrafts.last().body)
    }

    @Test fun aSaveAlreadyOutAndItsNextOneFinishFirst() = runTest {
        for (closes in listOf(false, true)) {
            val (model, engine, composer) = writing()
            // A save is out, and what was typed since waits for it.
            composer.isSaving = true
            composer.resave = true
            var waits = 0
            model.composeSleep = {
                assertTrue(engine.savesAndSwitches().none { call -> call.startsWith("turnOff") })
                if (++waits == 3) composer.isSaving = false
                kotlinx.coroutines.delay(it)
            }
            if (closes) {
                model.close(composer)
                assertNull(model.state.value.composer)
                // The save that was out comes back and saves again, as saveDraft does.
                model.composeSleep = {
                    assertTrue(engine.savesAndSwitches().none { call -> call.startsWith("turnOff") })
                    if (++waits == 2) {
                        composer.isSaving = false
                        model.saveDraft(composer)
                    }
                    kotlinx.coroutines.delay(it)
                }
            }
            assertTrue(model.turnOffAccountNow("g1"))
            assertEquals(listOf("saveDraft g1 new", "turnOff g1"), engine.savesAndSwitches())
            assertFalse(composer.isDirty)
        }
    }

    @Test fun aDraftThatCannotBeSavedKeepsTheAccountOn() = runTest {
        for ((error, alert) in listOf(
            NimbraException.Offline() to MailError.Offline,
            NimbraException.Failed("No.") to MailError.Worded(R.string.error_failed),
        )) {
            val (model, engine, composer) = writing()
            engine.fail("saveDraft", error)
            assertFalse(model.turnOffAccountNow("g1"))
            assertEquals(listOf("saveDraft g1 new"), engine.savesAndSwitches())
            assertEquals(composer, model.state.value.composer)
            assertTrue(composer.isDirty)
            assertFalse(model.state.value.account("g1")!!.off)
            assertEquals(alert, model.state.value.alert)
            assertTrue(model.state.value.switchingAccounts.isEmpty())
        }
    }

    @Test fun aClosedMessageThatCannotBeSavedComesBackOnceSettingsCloses() = runTest {
        val (model, engine, composer) = writing()
        model.openSettings()
        // Closed with a save out; it and the next one fail while the account waits for them.
        composer.isSaving = true
        model.close(composer)
        model.composeSleep = {
            if (composer.isSaving) {
                composer.isSaving = false
                engine.fail("saveDraft", NimbraException.Failed("No."))
                model.saveDraft(composer)
            }
            kotlinx.coroutines.delay(it)
        }
        assertFalse(model.turnOffAccountNow("g1"))
        assertFalse(model.state.value.account("g1")!!.off)
        assertEquals(MailError.Worded(R.string.error_failed), model.state.value.alert)
        assertNull(model.state.value.composer)
        // Turned off once more: tried again, and still not saved.
        engine.fail("saveDraft", NimbraException.Failed("No."))
        assertFalse(model.turnOffAccountNow("g1"))
        assertEquals(listOf(composer), model.unsavedComposers)
        assertTrue(engine.savesAndSwitches().none { it.startsWith("turnOff") })
        // Nothing comes over Settings while it is open.
        model.settingsClosed()
        assertNull(model.state.value.composer)
        model.closeSettings()
        model.settingsClosed()
        assertEquals(composer, model.state.value.composer)
        assertTrue(composer.isDirty)
        assertTrue(model.unsavedComposers.isEmpty())
        // Saved this time: it goes.
        assertTrue(model.turnOffAccountNow("g1"))
        assertEquals("Hello", engine.savedDrafts.single().body)
    }

    @Test fun aComposerThatIsSendingKeepsTheAccountOn() = runTest {
        val (model, engine, composer) = writing()
        composer.isSending = true
        assertFalse(model.turnOffAccountNow("g1"))
        assertTrue(engine.savesAndSwitches().isEmpty())
        assertEquals(composer, model.state.value.composer)
        assertFalse(model.state.value.account("g1")!!.off)
        assertEquals(Words.Resource(R.string.account_still_sending), model.state.value.alert?.words)
    }

    @Test fun aSecondTapWhileItIsTurningOffDoesNothing() = runTest {
        val (model, engine, composer) = writing()
        composer.isSaving = true
        var second: Boolean? = null
        model.composeSleep = {
            assertEquals(setOf("g1"), model.state.value.switchingAccounts)
            second = model.turnOffAccountNow("g1")
            composer.isSaving = false
        }
        assertTrue(model.turnOffAccountNow("g1"))
        assertEquals(false, second)
        assertEquals(1, engine.base.calls.count { it == "turnOff g1" })
    }

    @Test fun anAccountOffAtTheStartIsNeverAskedFor() = runTest {
        val (model, engine) = started(gmail.copy(off = true), imap)
        assertEquals("i1", model.state.value.accountId)
        assertEquals(Phase.SignedIn, model.state.value.phase)
        assertTrue(engine.calls.none { "g1" in it.split(' ') })
    }

    @Test fun turnedOnItIsListedInItsPlaceAgain() = runTest {
        val (model, _) = started(gmail.copy(off = true), imap)
        model.turnOnAccountNow("g1")
        assertEquals(listOf("g1", "i1"), model.state.value.accounts.map { it.id })
        assertFalse(model.state.value.account("g1")!!.off)
    }

    @Test fun theOnlyAccountOnStaysOn() = runTest {
        val (model, _) = started(gmail, imap.copy(off = true))
        assertFalse(model.state.value.canTurnOff("g1"))
        assertFalse(model.turnOffAccountNow("g1"))
        assertEquals(listOf("g1"), model.state.value.accounts.map { it.id })
        assertEquals(Words.Resource(R.string.account_last_on), model.state.value.alert?.words)
    }

    @Test fun anAccountStillSendingStaysOn() = runTest {
        val (model, engine) = started(gmail, imap)
        engine.fail("turnOff", NimbraException.Invalid("A message is still being sent."))
        assertFalse(model.turnOffAccountNow("g1"))
        assertEquals(listOf("g1", "i1"), model.state.value.accounts.map { it.id })
        assertEquals(Words.Resource(R.string.account_still_sending), model.state.value.alert?.words)
    }

    @Test fun turningOffTheOnlyAccountOfASpaceShowsAnotherSpace() = runTest {
        val spaces = SpacesEngine(NotifyEngine(FakeEngine(listOf(gmail, imap))), SpacesEngine.three(listOf("g1"), listOf("i1")))
        val model = notifyingModel(spaces, this)
        model.start()
        assertEquals("work", model.state.value.shownSpace?.id)
        assertTrue(model.turnOffAccountNow("g1"))
        assertEquals("personal", model.state.value.shownSpace?.id)
        assertEquals("i1", model.state.value.accountId)
        // It is still the Space's in Settings.
        assertEquals(listOf("g1"), model.state.value.accountsIn("work").map { it.id })
    }

    @Test fun aSpaceIsKeptOffTheBadge() = runTest {
        val spaces = SpacesEngine(NotifyEngine(FakeEngine(listOf(gmail, imap))), SpacesEngine.three(listOf("g1"), listOf("i1")))
        val model = notifyingModel(spaces, this)
        model.start()
        model.hideSpaceFromBadge("personal", true)
        assertTrue(model.state.value.spaces.first { it.id == "personal" }.hiddenFromBadge)
        assertTrue(spaces.spaces().first { it.id == "personal" }.hiddenFromBadge)
        model.hideSpaceFromBadge("personal", false)
        assertFalse(model.state.value.spaces.first { it.id == "personal" }.hiddenFromBadge)
    }

    // Always Bcc

    @Test fun alwaysBccSkipsWhoIsAlreadyInTheMessage() {
        val composer = Composer(Composer.Kind.New, "g1", FakeFunctions())
        composer.to = listOf("Boss@example.com")
        composer.typingCc = "Log <log@example.com>"
        composer.applyAlwaysBcc(listOf("boss@example.com", "log@example.com", "crm@example.com", "CRM@example.com"))
        assertEquals(listOf("crm@example.com"), composer.bcc)
        assertTrue(composer.showsCcBcc)
    }

    @Test fun anotherAccountsAlwaysBccTakesTheFirstOnesPlace() {
        val composer = Composer(Composer.Kind.New, "g1", FakeFunctions())
        composer.bcc = listOf("mine@example.com")
        composer.applyAlwaysBcc(listOf("crm@example.com", "log@example.com"))
        // Taken out by hand: it does not come back.
        composer.bcc = composer.bcc - "log@example.com"
        composer.applyAlwaysBcc(listOf("archive@example.org"))
        assertEquals(listOf("mine@example.com", "archive@example.org"), composer.bcc)
        composer.applyAlwaysBcc(emptyList())
        assertEquals(listOf("mine@example.com"), composer.bcc)
    }

    @Test fun aMessageWithOnlyAlwaysBccHasNothingWritten() {
        val composer = Composer(Composer.Kind.New, "g1", FakeFunctions())
        composer.applyAlwaysBcc(listOf("crm@example.com"))
        assertFalse(composer.hasContent)
        composer.bcc = composer.bcc + "ben@example.com"
        assertTrue(composer.hasContent)
    }

    @Test fun aNewMessageStartsWithItAndFromSwapsIt() = runTest {
        val (model, _) = started(gmail.copy(alwaysBcc = listOf("crm@example.com")), imap.copy(alwaysBcc = listOf("log@example.org")))
        model.startCompose()
        val composer = model.state.value.composer!!
        assertEquals(listOf("crm@example.com"), composer.bcc)
        model.setFrom("i1", null, composer)
        assertEquals(listOf("log@example.org"), composer.bcc)
    }

    @Test fun alwaysBccIsKeptOnlyWhenEveryAddressIsOne() = runTest {
        val (model, engine) = started(gmail)
        val refused = AddressAdding.Refused(Words.Resource(R.string.not_an_email_address))
        assertEquals(refused, model.addAlwaysBcc("crm@example.com, nope", "g1"))
        assertEquals(AddressAdding.Failed, model.addAlwaysBcc(" , ", "g1"))
        assertTrue(engine.calls.none { it.startsWith("alwaysBcc") })
        assertEquals(AddressAdding.Added, model.addAlwaysBcc(" crm@example.com; log@example.com ,", "g1"))
        assertEquals(AddressAdding.Added, model.addAlwaysBcc("boss@example.com", "g1"))
        assertEquals(listOf("crm@example.com", "log@example.com", "boss@example.com"), model.state.value.account("g1")!!.alwaysBcc)
        for (address in listOf("CRM@example.com", "log@example.com", "boss@example.com")) model.removeAlwaysBcc(address, "g1")
        assertEquals(emptyList<String>(), model.state.value.account("g1")!!.alwaysBcc)
    }

    // Mailbox behaviors

    private fun role(role: FolderRole, chosen: String? = null, doing: String? = null) = RoleFolder(role, chosen, doing, doing?.let { "Name of $it" })

    @Test fun theFoldersOfferedLeaveOutTheServersOwnAndThoseTaken() {
        val labels = listOf(
            Label("trash", "Trash"), Label("old", "Old"), Label("bills", "Bills"), Label("picked", "Picked"),
            Label("fixed", "Fixed", fixed = true), Label("tag", "Tag", tag = true), Label("pl", "Proton label", proton = ProtonPlace.LABELS),
            Label("s", "Shared", shared = SharedPlace("g", "Support", null)),
        )
        val choices = roleChoices(
            listOf(role(FolderRole.ARCHIVE, "picked", "picked"), role(FolderRole.TRASH, null, "trash"), role(FolderRole.SENT)),
            labels, isGmail = false,
        )
        assertEquals(listOf("bills", "old", "picked"), choices[0].options.map { it.id })
        assertFalse(choices[0].isMissing)
        assertNull(choices[0].serverName)
        assertEquals("Name of trash", choices[1].serverName)
        assertEquals(listOf("bills", "old"), choices[1].options.map { it.id })
    }

    @Test fun aFolderGoneFromTheServerIsMissing() {
        val labels = listOf(Label("a", "A"))
        assertTrue(roleChoices(listOf(role(FolderRole.TRASH, "gone", "trash")), labels, isGmail = false).single().isMissing)
        // Not known while the server has said no folder at all.
        assertFalse(roleChoices(listOf(role(FolderRole.TRASH, "gone")), labels, isGmail = false).single().isMissing)
        assertTrue(roleChoices(listOf(role(FolderRole.ARCHIVE, "gone")), labels, isGmail = true).single().isMissing)
        assertFalse(roleChoices(listOf(role(FolderRole.ARCHIVE, "a")), labels, isGmail = true).single().isMissing)
    }

    @Test fun anotherTrashDropsTheListsOfTheOldOne() = runTest {
        val (model, engine) = started(imap) { cached[ListingKey("i1", Mailbox.Trash)] = listOf(row("t")) }
        model.show(ListingKey("i1", Mailbox.Trash))
        assertNotNull(model.state.value.listings[ListingKey("i1", Mailbox.Trash)])
        assertTrue(model.setRoleFolder(FolderRole.TRASH, "L1", "i1"))
        assertTrue("setRole i1 TRASH L1" in engine.calls)
        assertNull(model.state.value.listings[ListingKey("i1", Mailbox.Trash)])
        engine.fail("setRole", NimbraException.Failed("No such folder."))
        assertFalse(model.setRoleFolder(FolderRole.TRASH, null, "i1"))
        assertNotNull(model.state.value.alert)
    }

    // Shared mailboxes

    private val support = listOf(
        Label("own", "Travel"),
        Label("s-inbox", "Inbox", shared = SharedPlace("sup", "Support", SharedRole.INBOX)),
        Label("s-trash", "Deleted Items", shared = SharedPlace("sup", "Support", SharedRole.TRASH)),
        Label("s-drafts", "Drafts", shared = SharedPlace("sup", "Support", SharedRole.DRAFTS)),
        Label("s-inv", "Invoices", shared = SharedPlace("sup", "Support", null)),
        Label("s-inv-old", "Invoices/Old", shared = SharedPlace("sup", "Support", null)),
        Label("b-inbox", "Inbox", shared = SharedPlace("bil", "billing", SharedRole.INBOX)),
    )

    @Test fun sharedFoldersAreListedUnderTheirMailboxOnly() = runTest {
        val (model, _) = started(microsoft) {
            labelLists["m1"] = support
            counts["m1"] = listOf(LabelCount("s-drafts", 1u, 4u), LabelCount("s-inv", 2u, 9u))
        }
        model.refreshLabels("m1")
        model.refreshCounts("m1")
        val state = model.state.value
        val shared = state.sharedMailboxes("m1")
        assertEquals(listOf("billing", "Support"), shared.map { it.name })
        assertEquals(listOf("s-inbox", "s-drafts", "s-trash"), shared[1].roles.map { it.id })
        assertEquals(listOf("Invoices", "Old"), shared[1].folders.map { it.own })
        assertTrue(state.labels("m1").none { it.id.startsWith("s-") })
        assertEquals(4, state.count(shared[1].roles[1], "m1"))
        assertEquals(2, state.count(Mailbox.Label("s-inv"), "m1"))
    }

    @Test fun doneInASharedInboxTakesItOutOfThatInbox() = runTest {
        val inbox = ListingKey("m1", Mailbox.Label("s-inbox"))
        val folder = ListingKey("m1", Mailbox.Label("s-inv"))
        val (model, _) = started(microsoft) {
            labelLists["m1"] = support
            cached[inbox] = listOf(row("a", labels = listOf("s-inbox", "s-inv")))
            cached[folder] = listOf(row("a", labels = listOf("s-inbox", "s-inv")))
        }
        model.refreshLabels("m1")
        model.show(inbox)
        model.show(folder)
        val key = ThreadKey("m1", "a")
        val state = model.state.value
        assertEquals(Mailbox.Inbox, state.actsAs(inbox))
        assertEquals(Mailbox.Label("s-inv"), state.actsAs(folder))
        assertEquals("sup", state.sharedGroup(key))
        assertFalse(state.canSnooze(key))
        assertEquals(listOf("s-trash", "s-drafts", "s-inv", "s-inv-old"), state.labelsFor(key).map { it.id })
        assertEquals(Mailbox.Inbox, state.source(key))

        model.markDoneFromThread(key)
        assertTrue(model.state.value.listings[inbox]!!.threads.isEmpty())
    }

    @Test fun aSharedTrashIsNoBin() = runTest {
        val trash = ListingKey("m1", Mailbox.Label("s-trash"))
        val (model, _) = started(microsoft) {
            labelLists["m1"] = support
            cached[trash] = listOf(row("a", labels = listOf("s-trash")))
        }
        model.refreshLabels("m1")
        model.show(trash)
        val key = ThreadKey("m1", "a")
        assertEquals(Mailbox.Trash, model.state.value.outsideInbox(key))
        assertNull(model.state.value.bin(key))
        assertFalse(model.state.value.canReportSpam(key))
    }

    @Test fun aSharedMailboxIsCheckedBeforeMicrosoftIsAsked() = runTest {
        val (model, engine) = started(microsoft.copy(sharedMailboxes = listOf("support@example.com")), imap)
        suspend fun refusal(typed: String, account: String = "m1") = (model.addSharedMailbox(typed, account) as? AddressAdding.Refused)?.why
        assertEquals(Words.Resource(R.string.not_an_email_address), refusal("support"))
        assertEquals(Words.Resource(R.string.shared_mailbox_own_address), refusal("Ana@Outlook.com"))
        assertEquals(Words.Resource(R.string.shared_mailbox_already_there), refusal("SUPPORT@example.com"))
        assertEquals(Words.Resource(R.string.shared_mailbox_not_microsoft), refusal("x@example.com", "i1"))
        assertTrue(engine.calls.none { it.startsWith("addShared") })

        engine.fail("addShared", NimbraException.Failed("AUTHENTICATE failed"))
        assertEquals(Words.Resource(R.string.shared_mailbox_unavailable, listOf("sales@example.com")), refusal("sales@example.com"))
        assertNull(model.state.value.alert)
        assertEquals(AddressAdding.Added, model.addSharedMailbox(" sales@example.com ", "m1"))
        assertEquals(listOf("support@example.com", "sales@example.com"), model.state.value.account("m1")!!.sharedMailboxes)
        model.removeSharedMailbox("support@example.com", "m1")
        assertEquals(listOf("sales@example.com"), model.state.value.account("m1")!!.sharedMailboxes)
    }

    @Test fun elevenSharedMailboxesAreTooMany() {
        val full = microsoft.copy(sharedMailboxes = List(MOST_SHARED_MAILBOXES) { "box$it@example.com" })
        val state = AppState(allAccounts = listOf(full))
        assertEquals(Words.Resource(R.string.shared_mailbox_too_many, listOf("10")), state.sharedMailboxRefusal("one@example.com", "m1") { true })
    }

    // Inbox categories

    @Test fun updatesCountsForumsAndSocialToo() = runTest {
        val (model, _) = started(gmail)
        model.setCategoryStyle("g1", CategoryStyle.CATEGORIES)
        assertEquals(InboxSplit.gmail, model.state.value.splits("g1"))
        val asked = model.countedLabels("g1")
        assertTrue(asked.containsAll(listOf("CATEGORY_PERSONAL", "CATEGORY_UPDATES", "CATEGORY_FORUMS", "CATEGORY_SOCIAL", "CATEGORY_PROMOTIONS")))
        val counts = listOf("CATEGORY_UPDATES" to 3u, "CATEGORY_FORUMS" to 4u, "CATEGORY_SOCIAL" to 5u, "CATEGORY_PROMOTIONS" to 7u, "CATEGORY_PERSONAL" to 1u)
        model._state.update { state -> state.withCounts("g1", counts.map { (id, unread) -> LabelCount(id, unread, unread) }) }
        val state = model.state.value
        assertEquals(12, state.unreadCount(InboxSplit.UPDATES))
        assertEquals(7, state.unreadCount(InboxSplit.PROMOTIONS))
        assertEquals(1, state.unreadCount(InboxSplit.PRIMARY))
        // Its row in Mailboxes and the sidebar says the same.
        assertEquals(12, state.count(Mailbox.Split(SplitCategory.UPDATES), "g1"))
    }

    @Test fun aPlaceKeptInSocialOpensWithoutIt() {
        // The inbox's and a Space's place: the whole inbox. A route: Updates, where the mail is.
        assertNull(InboxSplit.saved("CATEGORY_SOCIAL"))
        assertEquals(InboxSplit.UPDATES, InboxSplit.saved("CATEGORY_UPDATES"))
        assertEquals(Mailbox.Split(SplitCategory.UPDATES), mailboxOf("split:social"))
    }

    // Encryption

    @Test fun anEncryptedDraftStaysEncrypted() {
        fun draft(protection: MessageProtection?) =
            DraftMessage("d1", "t1", "ben@example.com", "", "", "Hi", "x", null, "<div>x</div>", emptyList(), null, null, protection)
        val asked = MessageProtection(sign = true, encrypt = true, scheme = SecurityScheme.OPEN_PGP)
        assertEquals(asked, Composer.draft(draft(asked), "g1", FakeFunctions()).outgoing.protection)
        assertNull(Composer.draft(draft(null), "g1", FakeFunctions()).outgoing.protection)
    }

    @Test fun whyAMessageCannotBeEncryptedNamesWhoItIsAbout() {
        val missing = MailError.from(NimbraException.Protection(ProtectionProblem.MissingKeys(SecurityScheme.OPEN_PGP, listOf("ana@example.com"))))
        assertEquals(Words.Counted(R.plurals.openpgp_missing_keys, listOf("ana@example.com")), missing.words)
        val other = MailError.from(NimbraException.Protection(ProtectionProblem.NotForAddress(SecurityScheme.SMIME, "ben@example.com")))
        assertEquals(Words.Resource(R.string.protection_not_for_address, listOf("ben@example.com")), other.words)
        val key = MailError.from(NimbraException.KeyImport(KeyImportProblem.WRONG_PASSPHRASE))
        assertEquals(Words.Resource(R.string.key_wrong_passphrase), key.words)
    }
}
