package com.riangle.nimbra.model

import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.AccountArrangement.Change
import com.riangle.nimbra.model.AccountArrangement.Row
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings › Accounts and Spaces: what dragging a row changes, and that the engine keeps it (iOS: AccountArrangementTests, SettingsHomeTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountArrangementTest {
    /** home: a, b · work: c, d · side: none. */
    private val three = AccountArrangement.of(
        spaces = listOf("home", "work", "side"),
        accounts = listOf("a" to "home", "c" to "work", "b" to "home", "d" to "work"),
    )

    private fun space(id: String) = Row.OfSpace(id)
    private fun account(id: String) = Row.OfAccount(id)

    @Test fun accountsAreUnderTheirSpaceInOrder() {
        assertEquals(
            listOf(space("home"), account("a"), account("b"), space("work"), account("c"), account("d"), space("side"), Row.Empty("side")),
            three.rows,
        )
    }

    @Test fun anAccountMovesInItsOwnSpace() {
        assertEquals(Change.MoveAccount("a", "home", null), three.change(1, 2))
        assertEquals(Change.MoveAccount("b", "home", "a"), three.change(2, 1))
    }

    @Test fun anAccountMovesToAnotherSpace() {
        assertEquals(Change.MoveAccount("a", "work", "d"), three.change(1, 4))
        // Under a Space's name or its "No accounts" row, it is the only one there.
        assertEquals(Change.MoveAccount("a", "side", null), three.change(1, 6))
        assertEquals(Change.MoveAccount("a", "side", null), three.change(1, 7))
        // Above the first Space: first in it.
        assertEquals(Change.MoveAccount("c", "home", "a"), three.change(4, 0))
    }

    @Test fun aSpaceTakesItsAccountsAlong() {
        val change = three.change(3, 0)
        assertEquals(Change.MoveSpace("work", 0), change)
        assertEquals(listOf(space("work"), account("c"), account("d"), space("home")), three.applying(change!!).rows.take(4))
        assertEquals(Change.MoveSpace("home", 2), three.change(0, 7))
    }

    @Test fun aDragThatEndsWhereItStartedChangesNothing() {
        assertNull(three.change(1, 1))
        // A Space dropped among its own accounts, and the first account over its Space's name.
        assertNull(three.change(0, 1))
        assertNull(three.change(1, 0))
    }

    @Test fun theRowsShownMeanwhileAreTheOnesKept() {
        assertEquals(
            listOf(space("home"), account("b"), space("work"), account("c"), account("d"), space("side"), account("a")),
            three.applying(three.change(1, 7)!!).rows,
        )
        val alone = AccountArrangement.of(listOf("home", "work"), listOf("a" to "home"))
        assertEquals(
            listOf(space("home"), Row.Empty("home"), space("work"), account("a")),
            alone.applying(Change.MoveAccount("a", "work", null)).rows,
        )
    }

    @Test fun withoutSpacesOnlyTheOrderChanges() {
        val flat = AccountArrangement.of(emptyList(), listOf("a" to "", "b" to "", "c" to ""))
        val change = flat.change(0, 1)
        assertEquals(Change.MoveAccount("a", null, "c"), change)
        assertEquals(listOf(account("b"), account("a"), account("c")), flat.applying(change!!).rows)
        assertEquals(Change.MoveAccount("a", null, null), flat.change(0, 2))
    }

    // Kept by the engine

    /** g1 and i1 in Personal, g2 in Work (shown). */
    private fun spaced(scope: TestScope, base: FakeEngine = FakeEngine(listOf(gmail, imap, gmail2))): AppModel {
        val engine = SpacesEngine(base, SpacesEngine.three(work = listOf("g2"), personal = listOf("g1", "i1")))
        return AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            device = Device(settings = DeviceSettings()),
        ).also { it.start() }
    }

    private fun AppModel.order() = state.value.allAccounts.map { it.id }

    @Test fun anOrderInsideASpaceIsKept() = runTest {
        val base = FakeEngine(listOf(gmail, imap, gmail2))
        val app = spaced(this, base)
        app.arrange(Change.MoveAccount("i1", "personal", "g1"))
        assertEquals(listOf("i1", "g1", "g2"), app.order())
        assertEquals(listOf("i1", "g1", "g2"), base.accounts().map { it.id })
        // It stayed in its Space: nothing to say.
        assertNull(app.state.value.toast)
    }

    @Test fun movingToAnotherSpaceIsSaidAndUndone() = runTest {
        val app = spaced(this)
        app.arrange(Change.MoveAccount("g1", "work", null))
        assertEquals("work", app.state.value.account("g1")?.space)
        assertEquals(listOf("i1", "g2", "g1"), app.order())
        assertEquals(Toast.What.MovedToSpace("Work"), app.state.value.toast?.what)

        app.undoToast()
        assertEquals("personal", app.state.value.account("g1")?.space)
        assertEquals(listOf("g1", "i1", "g2"), app.order())
    }

    @Test fun aSpacesPlaceIsKept() = runTest {
        val app = spaced(this)
        app.arrange(Change.MoveSpace("personal", 0))
        assertEquals(listOf("personal", "work", "side"), app.state.value.spaces.map { it.id })
    }

    @Test fun aRefusedMoveIsPutBack() = runTest {
        val base = FakeEngine(listOf(gmail, imap, gmail2))
        val app = spaced(this, base)
        base.fail("moveAccount", NimbraException.Invalid("No."))
        app.placeAccount("g1", "work")
        assertEquals("personal", app.state.value.account("g1")?.space)
        assertEquals(listOf("g1", "i1", "g2"), app.order())
        assertNull(app.state.value.toast)
        assertNotNull(app.state.value.alert)
    }

    // Settings' first page

    @Test fun aSignedOutAccountAsksToBeSignedInToAgain() {
        val state = AppState(allAccounts = listOf(gmail, imap), signedOut = setOf("i1"))
        assertEquals(listOf("i1"), state.allAccounts.filter(state::needsSignIn).map { it.id })
        assertTrue(state.copy(signedOut = emptySet()).run { allAccounts.none(::needsSignIn) })
        // Turned off, it does not ask.
        assertFalse(state.needsSignIn(imap.copy(off = true)))
    }

    @Test fun blockedSendersAreCountedOverEveryAccount() = runTest {
        val state = spaced(this).state.value
        // One of an account removed since is not counted.
        val blocked = mapOf("g1" to listOf("ana@example.com"), "i1" to listOf("deals@example.com", "spam@example.com"), "gone" to listOf("old@example.com"))
        assertEquals(3, state.copy(blockedSenders = blocked).blockedCount)
        assertEquals(0, state.copy(blockedSenders = emptyMap()).blockedCount)
    }
}
