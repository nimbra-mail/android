package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.PhoneSetupException
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import java.io.ByteArrayInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Set up from my computer: the code, the settings it brings, and the accounts to sign in to after (iOS: PhoneSetupTests). */
class PhoneSetupTest {
    private val code = "nimbra-setup:1:key:9:192.0.2.1"
    private val sent = "settings".toByteArray()

    private class Phone(val engine: LookEngine, val functions: FakeFunctions, val model: AppModel) {
        val state get() = model.state.value
    }

    /** A phone with [accounts], and a computer that sends settings adding [added]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun phone(scope: TestScope, vararg accounts: Account, added: List<String> = listOf("ana@example.com", "ben@example.com")): Phone {
        val engine = LookEngine.of(*accounts)
        engine.backupReview = BackupReview(accounts.map { it.email }, added, emptyList())
        val functions = FakeFunctions().also { it.phoneSetupAnswer = { sent } }
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = functions) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            device = Device(name = "Ana’s phone"),
        ).also { it.start() }
        return Phone(engine, functions, model)
    }

    @Test fun otherCodesAreIgnored() = runTest {
        val phone = phone(this)
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup("https://example.com")
        assertEquals(PhoneSetupStep.Scan, phone.state.phoneSetup)
        assertTrue(phone.functions.phoneSetups.isEmpty())
    }

    @Test fun aCodeIsOnlyTakenWhileTheCameraLooksForOne() = runTest {
        val phone = phone(this)
        phone.model.scannedPhoneSetup(code)
        assertNull(phone.state.phoneSetup)
        assertTrue(phone.functions.phoneSetups.isEmpty())
    }

    @Test fun aPhoneWithNoAccountImportsAtOnceAndListsTheAccountsSignedOut() = runTest {
        val phone = phone(this)
        assertEquals(Phase.Welcome, phone.state.phase)
        phone.functions.phoneSetupAnswer = {
            // On its way: the screen says so, and another code in sight starts nothing.
            assertEquals(PhoneSetupStep.Connecting, phone.state.phoneSetup)
            phone.model.scannedPhoneSetup(code)
            sent
        }
        // As the engine answers for an account with no sign-in.
        listOf("refreshMailbox", "refreshAliases").forEach { phone.engine.base.failing[it] = NimbraException.SignedOut(null) }
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)

        assertEquals(1, phone.functions.phoneSetups.size)
        assertEquals(code to "Ana’s phone", phone.functions.phoneSetups.single().asked)
        assertArrayEquals(sent, phone.engine.backupRead)
        val ids = listOf("added-ana@example.com", "added-ben@example.com")
        assertNull(phone.state.phoneSetup)
        assertEquals(Reconnecting(ids), phone.state.reconnecting)
        assertEquals(ids, phone.state.reconnectingAccounts.map { it.id })
        assertTrue(phone.state.signedOut.containsAll(ids))
        assertEquals(Phase.SignedIn, phone.state.phase)

        phone.model.finishReconnecting()
        assertNull(phone.state.reconnecting)
        // Left for later: still there, signed out.
        assertEquals(ids, phone.state.accounts.map { it.id })
        assertTrue(phone.state.signedOut.containsAll(ids))
    }

    @Test fun signingInToAnAccountTicksItAndLeavesTheOthers() = runTest {
        val phone = phone(this)
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        // The engine's own answer to a refresh: the other one has no sign-in.
        phone.engine.base.accountList = phone.engine.base.accountList.map { it.copy(kind = AccountKind.IMAP) }
        assertNull(phone.model.updateImapPassword("added-ana@example.com", "secret"))
        assertFalse("added-ana@example.com" in phone.state.signedOut)
        assertEquals(2, phone.state.reconnectingAccounts.size)
    }

    @Test fun settingsWithNoAccountLeadBackToWelcome() = runTest {
        val phone = phone(this, added = emptyList())
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        assertEquals(Reconnecting(emptyList()), phone.state.reconnecting)
        phone.model.finishReconnecting()
        assertEquals(Phase.Welcome, phone.state.phase)
    }

    @Test fun aPhoneWithAccountsAsksFirst() = runTest {
        val phone = phone(this, gmail)
        phone.model.openSettings()
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        val review = phone.state.phoneSetup as PhoneSetupStep.Review
        assertNull(review.pending.name)
        assertFalse("importSettingsBackup" in phone.engine.base.calls)
        assertTrue(phone.state.showsSettings)

        phone.model.importPhoneSetup(review.pending)
        assertTrue("importSettingsBackup" in phone.engine.base.calls)
        // Only the accounts it added are to sign in to, over the app rather than its Settings.
        assertEquals(listOf("added-ana@example.com", "added-ben@example.com"), phone.state.reconnecting?.accountIds)
        assertFalse(phone.state.showsSettings)
    }

    @Test fun withNothingToSignInToSettingsSaysHowItWent() = runTest {
        val phone = phone(this, gmail, added = emptyList())
        phone.model.openSettings()
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        phone.model.importPhoneSetup((phone.state.phoneSetup as PhoneSetupStep.Review).pending)
        assertNull(phone.state.reconnecting)
        assertTrue(phone.state.showsSettings)
        val done = phone.state.settings.broughtIn!!
        assertEquals(listOf(Words.Resource(R.string.setup_imported)), importedSentence(null, done) { it.joinToString() })
        phone.model.saidBroughtIn()
        assertNull(phone.state.settings.broughtIn)
    }

    @Test fun decliningTheReviewChangesNothing() = runTest {
        val phone = phone(this, gmail)
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        phone.model.closePhoneSetup()
        assertNull(phone.state.phoneSetup)
        assertFalse("importSettingsBackup" in phone.engine.base.calls)
    }

    @Test fun eachFailureHasItsWordsAndScansAgain() = runTest {
        val phone = phone(this)
        val problems = listOf(
            PhoneSetupException.NotFound() to PhoneSetupProblem.NotFound,
            PhoneSetupException.Interrupted() to PhoneSetupProblem.Interrupted,
            PhoneSetupException.Newer() to PhoneSetupProblem.Newer,
            PhoneSetupException.NotACode() to PhoneSetupProblem.Interrupted,
        )
        phone.model.openPhoneSetup()
        for ((error, problem) in problems) {
            phone.functions.phoneSetupAnswer = { throw error }
            phone.model.scannedPhoneSetup(code)
            assertEquals(PhoneSetupStep.Failed(problem), phone.state.phoneSetup)
            // A code still in sight does nothing until Scan again.
            phone.model.scannedPhoneSetup(code)
            assertEquals(PhoneSetupStep.Failed(problem), phone.state.phoneSetup)
            phone.model.scanPhoneSetupAgain()
            assertEquals(PhoneSetupStep.Scan, phone.state.phoneSetup)
        }
        assertNull(phone.state.alert)
    }

    @Test fun leavingStopsTheFetchAndDropsWhatItBrings() = runTest {
        val phone = phone(this)
        phone.functions.phoneSetupAnswer = {
            phone.model.closePhoneSetup()
            assertTrue(it.isCancelled)
            sent
        }
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        assertNull(phone.state.phoneSetup)
        assertNull(phone.state.reconnecting)
        assertTrue(phone.state.allAccounts.isEmpty())
        assertFalse("reviewSettingsBackup" in phone.engine.base.calls)
    }

    @Test fun settingsTheEngineRefusesSayWhyAndChangeNothing() = runTest {
        val phone = phone(this)
        phone.engine.backupReview = null
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        assertEquals(PhoneSetupStep.Failed(PhoneSetupProblem.Interrupted), phone.state.phoneSetup)
        assertEquals(MailError.Invalid("This file is not a Nimbra settings backup."), phone.state.alert)
    }

    @Test fun aFailedImportClosesWithTheReason() = runTest {
        val phone = phone(this)
        phone.engine.fail("importSettingsBackup", NimbraException.Failed("The disk is full."))
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        assertNull(phone.state.phoneSetup)
        assertNull(phone.state.reconnecting)
        assertEquals(MailError.Failed("The disk is full."), phone.state.alert)
    }

    @Test fun aFileIsReviewedFirstEvenWithNoAccount() = runTest {
        val phone = phone(this)
        phone.functions.phoneSetupAnswer = { throw PhoneSetupException.NotFound() }
        phone.model.openPhoneSetup()
        phone.model.scannedPhoneSetup(code)
        phone.model.setUpFromFile("Nimbra Settings.json") { ByteArrayInputStream(sent) }
        val review = phone.state.phoneSetup as PhoneSetupStep.Review
        assertEquals("Nimbra Settings.json", review.pending.name)
        phone.model.importPhoneSetup(review.pending)
        assertEquals(2, phone.state.reconnectingAccounts.size)
    }
}
