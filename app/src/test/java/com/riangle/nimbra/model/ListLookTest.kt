package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The list's look (Settings › Appearance), as on the Mac: each row of a list of several
 * accounts names its account, in its colour (iOS: ListLookTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ListLookTest {
    private fun model(accounts: List<Account>, scope: TestScope, settings: DeviceSettings = DeviceSettings()) = AppModel(
        open = { EngineHost(FakeEngine(accounts), OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        device = Device(settings = settings),
    ).also { it.start() }

    @Test fun aMixedListNamesItsAccountsByDefault() {
        assertTrue(DeviceSettings().accountNames)
        assertTrue(AppState().accountNames)
    }

    @Test fun theSwitchIsKeptOnThisPhone() = runTest {
        val settings = DeviceSettings()
        model(listOf(gmail, imap), this, settings).setAccountNames(false)
        assertFalse(model(listOf(gmail, imap), this, settings).state.value.accountNames)
    }

    @Test fun anAccountsChosenColourMarksItsRows() = runTest {
        val model = model(listOf(gmail, imap.copy(color = "#16a766")), this)
        assertEquals("#16a766", model.accountStripe("i1"))
    }

    @Test fun theFirstAccountsWithoutAColourTakeOnesEasyToTellApart() = runTest {
        val ids = (1..5).map { "a$it" }
        val accounts = ids.map { Account(id = it, email = "$it@example.org", kind = AccountKind.IMAP, isDefault = it == "a1", aliases = emptyList()) }
        val model = model(accounts, this)
        // Blue, orange, green, purple, teal: never red first.
        assertEquals(listOf("#4a86e8", "#ffad47", "#16a766", "#a479e2", "#2da2bb"), ids.map { model.accountStripe(it) })
    }

    @Test fun twoAccountsOfOneNameShowTheirAddresses() = runTest {
        val twin = gmail.copy(id = "g2", email = "second@${gmail.domain}")
        val state = model(listOf(gmail, twin, imap), this).state.value
        assertEquals(listOf(gmail.email, twin.email, imap.displayName), listOf(gmail, twin, imap).map { state.distinctName(it) })
    }

    // Against the tests' copy of the engine's palette: no engine library is loaded here.
    @Test fun theAutomaticColoursAreTheEnginesPaletteEachOnce() {
        assertEquals(FakeFunctions().colorPalette().map { it.hex }.sorted(), AUTOMATIC_ACCOUNT_COLORS.sorted())
        assertEquals(AUTOMATIC_ACCOUNT_COLORS.size, AUTOMATIC_ACCOUNT_COLORS.toSet().size)
    }

    @Test fun oneAccountHasNoRowsToTellApart() = runTest {
        assertNull(model(listOf(gmail), this).accountStripe("g1"))
        assertEquals(emptyMap<String, String>(), accountStripes(listOf(gmail)))
    }

    @Test fun anAccountNoLongerThereHasNoColour() = runTest {
        assertNull(model(listOf(gmail, imap), this).accountStripe("gone"))
    }

    // The rule itself, as the Mac's `stripe_hex` tests have it.

    private val palette = listOf("#aa0000", "#00bb00", "#0000cc")

    @Test fun aColourAnotherAccountChoseIsSkipped() {
        val chosen = listOf("#00BB00", null)
        assertEquals("#00BB00", accountStripe(chosen, 0, palette))
        assertEquals("#aa0000", accountStripe(chosen, 1, palette))
    }

    @Test fun accountsWithoutAColourTakeTheFreeOnesInTurn() {
        val chosen = listOf(null, "#aa0000", null, null)
        assertEquals("#00bb00", accountStripe(chosen, 0, palette))
        assertEquals("#0000cc", accountStripe(chosen, 2, palette))
        assertEquals("#00bb00", accountStripe(chosen, 3, palette))
    }

    @Test fun aColourThatIsNotHexCountsAsNone() {
        val chosen = listOf("red", null)
        assertEquals("#aa0000", accountStripe(chosen, 0, palette))
        assertEquals("#00bb00", accountStripe(chosen, 1, palette))
    }

    @Test fun withEveryColourChosenThePaletteGoesRoundAgain() {
        val chosen = listOf("#aa0000", "#00bb00", "#0000cc", null)
        assertEquals("#aa0000", accountStripe(chosen, 3, palette))
    }

    @Test fun noPaletteOrNoSuchPlaceGivesNone() {
        assertNull(accountStripe(listOf(null), 0, emptyList()))
        assertNull(accountStripe(listOf(null), 1, palette))
    }
}
