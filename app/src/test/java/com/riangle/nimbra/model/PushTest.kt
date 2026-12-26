package com.riangle.nimbra.model

import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.NotificationStore
import com.riangle.nimbra.background.PushConfig
import com.riangle.nimbra.background.PushPayload
import com.riangle.nimbra.background.PushStore
import com.riangle.nimbra.background.PushUpkeep
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.PushProvider
import com.riangle.nimbra.core.PushRegistration
import com.riangle.nimbra.core.PushServer
import com.riangle.nimbra.core.PushTarget
import com.riangle.nimbra.core.SecretException
import com.riangle.nimbra.core.SecretStore
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Push through FCM (iOS: PushTests): the relay's data, what is kept, and keeping accounts in line. */
@OptIn(ExperimentalCoroutinesApi::class)
class PushTest {
    private val now = 1_800_000_000_000
    private val microsoft = Account(id = "m1", email = "ana@outlook.com", kind = AccountKind.MICROSOFT, isDefault = false, aliases = emptyList())

    // The relay's data

    @Test fun aPushIsReadFromItsDataOnly() {
        assertEquals(PushPayload(PushPayload.Kind.GraphMessage, "h1"), PushPayload.of(mapOf("v" to "1", "p" to "m", "a" to "h1", "m" to "AAMk=")))
        assertEquals(PushPayload(PushPayload.Kind.GmailChange, "h1"), PushPayload.of(mapOf("v" to "1", "p" to "g", "a" to "h1", "h" to "42")))
        assertEquals(PushPayload(PushPayload.Kind.FolderChange, "h1"), PushPayload.of(mapOf("v" to "1", "p" to "f", "a" to "h1")))
        val renew = PushPayload.of(mapOf("v" to "1", "p" to "r", "a" to "h1"))!!
        assertFalse(renew.checks)
        assertTrue(PushPayload.of(mapOf("v" to "1", "p" to "g", "a" to "h1"))!!.checks)
    }

    @Test fun anythingElseIsNotAPush() {
        assertNull(PushPayload.of(emptyMap()))
        assertNull(PushPayload.of(mapOf("v" to "2", "p" to "g", "a" to "h1")))
        assertNull(PushPayload.of(mapOf("v" to "1", "p" to "x", "a" to "h1")))
        assertNull(PushPayload.of(mapOf("v" to "1", "p" to "g")))
        // A hint never carries an address, nor a space.
        assertNull(PushPayload.of(mapOf("v" to "1", "p" to "g", "a" to "ana@gmail.com")))
        assertNull(PushPayload.of(mapOf("v" to "1", "p" to "g", "a" to "a b")))
    }

    // What is kept

    @Test fun theDeviceIsMadeOnceAndAgainAfterAReset() {
        val store = PushStore(null) { MemorySecrets() }
        val server = store.server()!!
        assertEquals(PushConfig.SERVER_URL, server.url)
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(server.deviceId))
        assertTrue(Regex("^[A-Za-z0-9_-]{43}$").matches(server.deviceSecret))
        assertEquals(server, store.server())
        store.device = PushStore.DeviceRecord("t", now)
        store.resetDevice()
        assertNull(store.device)
        assertNotEquals(server.deviceId, store.server()!!.deviceId)
    }

    @Test fun theDeviceIsRegisteredAgainWhenItsTokenChangesOrADayPasses() {
        val record = PushStore.DeviceRecord("t1", now)
        assertTrue(record.isCurrent("t1", now + 3_600_000))
        assertFalse(record.isCurrent("t2", now))
        assertFalse(record.isCurrent("t1", now + PushConfig.DEVICE_INTERVAL_MS))
        // A clock set back does not keep it forever.
        assertFalse(record.isCurrent("t1", now - 1))
    }

    @Test fun anAccountsHintIsRandomKeptAndNeverAnAddress() {
        val store = PushStore(null) { MemorySecrets() }
        val hint = store.hint("g1")
        assertEquals(hint, store.hint("g1"))
        assertNotEquals(hint, store.hint("g2"))
        assertFalse('@' in hint)
        assertEquals("g1", store.account(hint, listOf("g2", "g1")))
        store.forget("g1")
        assertNull(store.account("g1"))
    }

    @Test fun aRegistrationIsKeptAsTheEngineGaveItAndRenewedInItsLastThreeDays() {
        val graph = PushRegistration(PushProvider.GRAPH, now + 7 * DAY, null, "sub", true, "every")
        val kept = PushStore.Registration.of(graph)
        assertEquals(graph, kept.engine)
        assertFalse(kept.isDue(now))
        assertTrue(kept.isDue(now + 5 * DAY))
    }

    // Keeping accounts in line

    @Test fun signedInWithNotificationsOnGmailAndMicrosoftArePushedAndImapIsNot() = runTest {
        val (model, engine, push) = pushing(this, listOf(FakeEngine.gmail, microsoft, FakeEngine.imap))
        model.syncPush()
        assertEquals(listOf("register token-1"), engine.pushCalls.filter { it.startsWith("register") })
        assertEquals(listOf("enable g1", "enable m1"), engine.pushCalls.filter { it.startsWith("enable") })
        assertTrue(push.store.account("g1")?.registration != null)
        assertNull(push.store.account("i1"))
        // Once is enough: nothing is due on the next sync.
        engine.pushCalls.clear()
        model.syncPush()
        assertEquals(emptyList<String>(), engine.pushCalls)
    }

    @Test fun gmailWithoutNimbrasTopicStaysOnTheBackgroundCheck() = runTest {
        val (model, engine) = pushing(this, listOf(FakeEngine.gmail, microsoft), gmailTopic = null)
        model.syncPush()
        assertEquals(listOf("enable m1"), engine.pushCalls.filter { it.startsWith("enable") })
    }

    @Test fun aPushAboutToEndIsRenewed() = runTest {
        val clock = longArrayOf(now)
        val (model, engine) = pushing(this, listOf(microsoft), now = { clock[0] })
        model.syncPush()
        clock[0] += 5 * DAY
        engine.pushCalls.clear()
        model.syncPush()
        // A day later the device is registered again too.
        assertEquals(listOf("register token-1", "renew m1"), engine.pushCalls)
    }

    @Test fun anAccountSwitchedOffOrNotificationsNotAllowedStopsItsPush() = runTest {
        val (model, engine, push, notifier) = pushing(this, listOf(FakeEngine.gmail, microsoft))
        model.syncPush()
        engine.pushCalls.clear()
        model.setNotifies(false, "m1")
        model.syncPush()
        assertEquals(listOf("disable m1"), engine.pushCalls)
        assertNull(push.store.account("m1")?.registration)
        notifier.status = NotificationPermission.Denied
        engine.pushCalls.clear()
        model.syncPush()
        assertEquals(listOf("disable g1"), engine.pushCalls)
    }

    @Test fun anAccountTurnedOffStopsItsPushAndGetsItBackOnceOn() = runTest {
        val (model, engine) = pushing(this, listOf(FakeEngine.gmail, microsoft))
        model.start()
        model.syncPush()
        engine.pushCalls.clear()
        assertTrue(model.turnOffAccountNow("m1"))
        assertEquals(listOf("disable m1"), engine.pushCalls)
        engine.pushCalls.clear()
        model.syncPush()
        assertEquals(emptyList<String>(), engine.pushCalls)
        model.turnOnAccountNow("m1")
        assertEquals(listOf("enable m1"), engine.pushCalls)
    }

    @Test fun aRefusedAccountIsNotAskedAgainForAnHour() = runTest {
        val clock = longArrayOf(now)
        val (model, engine) = pushing(this, listOf(microsoft), now = { clock[0] })
        engine.refuses += "m1"
        model.syncPush()
        model.syncPush()
        assertEquals(listOf("enable m1"), engine.pushCalls.filter { it.startsWith("enable") })
        clock[0] += PushConfig.RETRY_MS
        engine.refuses.clear()
        model.syncPush()
        assertEquals(2, engine.pushCalls.count { it.startsWith("enable") })
    }

    @Test fun aDaysRegistrationsStayUnderTheServersLimit() {
        val store = PushStore(null) { MemorySecrets() }
        repeat(PushConfig.DAILY_REGISTRATIONS - 1) { assertTrue(store.spendRegistration(now + it)) }
        assertTrue(store.spendRegistration(now + 1_000))
        assertFalse(store.spendRegistration(now + 1_500))
        // One that never reached the server is given back.
        store.refundRegistration(now + 1_000)
        assertTrue(store.spendRegistration(now + 2_000))
        assertFalse(store.spendRegistration(now + 3_000))
        assertTrue(store.spendRegistration(now + DAY + 60_000))
    }

    @Test fun aSignInFromBeforePushIsSetAsideUntilSignedInAgain() = runTest {
        val (model, engine, push) = pushing(this, listOf(microsoft))
        engine.needsConsent += "m1"
        model.syncPush()
        assertTrue("m1" in push.consentNeeded)
        engine.pushCalls.clear()
        model.syncPush()
        assertEquals(emptyList<String>(), engine.pushCalls.filter { it.startsWith("enable") })
        // Signed in again: enabled anew.
        engine.needsConsent.clear()
        model.syncPush(reenabling = setOf("m1"))
        assertEquals(listOf("enable m1"), engine.pushCalls.filter { it.startsWith("enable") })
        assertFalse("m1" in push.consentNeeded)
    }

    @Test fun aRefusedDeviceKeyGetsANewDeviceAndEveryAccountAgain() = runTest {
        val (model, engine, push) = pushing(this, listOf(microsoft))
        val first = push.store.server()!!.deviceId
        engine.rejectDevice = first
        model.syncPush()
        val second = push.store.server()!!.deviceId
        assertNotEquals(first, second)
        assertEquals(listOf("register token-1", "enable m1", "register token-1", "enable m1"), engine.pushCalls)
        assertTrue(push.store.account("m1")?.registration != null)
    }

    @Test fun aRenewPushRenewsTheAccountItsHintNames() = runTest {
        val (model, engine, push) = pushing(this, listOf(FakeEngine.gmail, microsoft))
        model.syncPush()
        engine.pushCalls.clear()
        model.renewPushFor(push.store.hint("m1"))
        assertEquals(listOf("renew m1"), engine.pushCalls)
        engine.pushCalls.clear()
        model.renewPushFor("unknown-hint")
        assertEquals(emptyList<String>(), engine.pushCalls)
    }

    @Test fun removingAnAccountStopsItsPushFirstAndForgetsIt() = runTest {
        val (model, engine, push) = pushing(this, listOf(FakeEngine.gmail, microsoft))
        model.syncPush()
        engine.pushCalls.clear()
        model.removeAccountNow("m1")
        assertEquals("disable m1", engine.pushCalls.first())
        assertNull(push.store.account("m1"))
    }

    @Test fun withoutPushInTheBuildNothingIsAsked() = runTest {
        val engine = PushEngine(NotifyEngine(FakeEngine(listOf(FakeEngine.gmail, microsoft))))
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, this, notifier)
        model.syncPush()
        assertEquals(emptyList<String>(), engine.pushCalls)
    }

    // Fixtures

    private data class Pushing(val model: AppModel, val engine: PushEngine, val push: PushUpkeep, val notifier: FakeNotifier)

    private fun pushing(
        scope: TestScope,
        accounts: List<Account>,
        gmailTopic: String? = "projects/nimbra-test/topics/gmail-push",
        now: () -> Long = { this.now },
    ): Pushing {
        val engine = PushEngine(NotifyEngine(FakeEngine(accounts)))
        val push = PushUpkeep(
            store = PushStore(null) { MemorySecrets() },
            tokens = { "token-1" },
            registrar = { _, server, token -> engine.register(server, token) },
            gmailTopic = gmailTopic,
        )
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, sleep = {}) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            upkeep = Upkeep(notifier, NotificationStore(), FakeScheduler(), now = now, sleep = {}, push = push),
        )
        return Pushing(model, engine, push, notifier)
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}

/** The engine's push calls, as the push server and the providers would answer them. */
private class PushEngine(val base: NotifyEngine) : MailEngine by base {
    val pushCalls = mutableListOf<String>()
    /** Accounts whose sign-in is from before push. */
    val needsConsent = mutableSetOf<String>()
    /** Accounts the push server refuses. */
    val refuses = mutableSetOf<String>()
    /** A device id whose key the server refuses. */
    var rejectDevice: String? = null

    @Suppress("UNUSED_PARAMETER")
    fun register(server: PushServer, token: String) {
        pushCalls += "register $token"
    }

    private fun answer(accountId: String, target: PushTarget): PushRegistration {
        if (accountId in needsConsent) throw NimbraException.NeedsConsent(accountId)
        if (accountId in refuses) throw NimbraException.Failed("refused")
        if (target.server.deviceId == rejectDevice) throw NimbraException.DeviceRejected()
        val graph = base.accounts().first { it.id == accountId }.kind == AccountKind.MICROSOFT
        return PushRegistration(
            provider = if (graph) PushProvider.GRAPH else PushProvider.GMAIL,
            expiresAtMs = 1_800_000_000_000 + 7 * 86_400_000L,
            cursor = if (graph) null else "100",
            subscriptionId = if (graph) "sub-$accountId" else null,
            allFolders = false,
            foldersSubscriptionId = null,
        )
    }

    override fun enablePush(accountId: String, target: PushTarget, existing: PushRegistration?): PushRegistration {
        pushCalls += "enable $accountId"
        return answer(accountId, target)
    }

    override fun renewPush(accountId: String, target: PushTarget, registration: PushRegistration): PushRegistration {
        pushCalls += "renew $accountId"
        return answer(accountId, target)
    }

    override fun disablePush(accountId: String, server: PushServer, registration: PushRegistration) {
        pushCalls += "disable $accountId"
    }
}

/** Secrets in memory, never the Keystore. */
internal class MemorySecrets : SecretStore {
    private val items = mutableMapOf<String, ByteArray>()
    override fun get(service: String, account: String) = items["$service/$account"] ?: throw SecretException.NotFound()
    override fun set(service: String, account: String, secret: ByteArray) {
        items["$service/$account"] = secret
    }
    override fun delete(service: String, account: String) {
        items.remove("$service/$account") ?: throw SecretException.NotFound()
    }
}
