package com.riangle.nimbra.model

import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.PushConfig
import com.riangle.nimbra.background.PushStore
import com.riangle.nimbra.background.PushUpkeep
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.PushRegistration
import com.riangle.nimbra.core.PushServer
import com.riangle.nimbra.core.PushTarget
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.MailEngine

// Push: new mail the moment it arrives, through Nimbra's push server and FCM (iOS:
// AppModel+Push.swift; nimbra-core's docs/push.md). A thin layer over the engine's push calls:
//
// - The device is registered with its FCM token when the token changed or a day has passed.
// - Each Gmail and Microsoft account whose new mail notifies is pushed (`enablePush`), renewed
//   before it ends or when the server asks (`renewPush`), and stopped (`disablePush`) when it is
//   muted, turned off or in a muted Space, when notifications go off, and before it is removed. Accounts with their own
//   servers stay on the background check, and so does one signed in before Nimbra asked for
//   push (`NeedsConsent`) until it is signed in again.
// - Every push is a data message: the app checks for new mail and notifies itself, as its
//   background refresh does, so nothing shows twice (Android has no notification extension,
//   so iOS's `PushOwnership` is not needed).
//
// The push server takes 30 registrations a day from a phone, accounts included: each one is
// counted (`spendRegistration`), and one refused waits an hour before it is asked for again.
//
// It runs when Nimbra comes to the front, after a background refresh, when the notification
// switches change, after a sign-in, before an account is removed, and when FCM gives a token.
// Without push in the build (`upkeep.push` null) every call here does nothing.

/**
 * Registers the device when due, then pushes each account that should be, renews those about
 * to end (and [renewing]), enables [reenabling] again over what is kept (a new sign-in), and
 * stops the others. A device whose key the server refused gets a new id and secret, and every
 * account is enabled again for it. One sync at a time in the process. Network, only for what
 * is due.
 */
internal suspend fun AppModel.syncPush(renewing: Set<String> = emptySet(), reenabling: Set<String> = emptySet()) {
    val push = upkeep.push ?: return
    if (!openEngine()) return
    val host = host ?: return
    if (!push.syncing.tryLock()) return
    try {
        var server = push.store.server() ?: return
        if (_state.value.allAccounts.isEmpty()) reloadAccounts()
        loadNotificationSettings()
        // Read now: a sync must never stop every account's push on a permission not read yet.
        val permission = upkeep.notifier.permission()
        val preferences = engine(null) { it.preferences() } ?: return
        val on = preferences.notifications && permission == NotificationPermission.Allowed
        var again = reenabling
        for (round in 0..1) {
            val ready = on && registerDevice(push, server, host)
            val rejected = pushEach(push, on, ready, server, renewing, again, host)
            if (!rejected || round == 1) break
            push.store.resetDevice()
            server = push.store.server() ?: break
            again = _state.value.allAccounts.map { it.id }.toSet()
        }
    } finally {
        push.syncing.unlock()
    }
}

/** Microsoft asked for an account's push to be renewed (a renew push, by the account's hint). */
suspend fun AppModel.renewPushFor(hint: String) {
    val push = upkeep.push ?: return
    if (!openEngine()) return
    if (_state.value.allAccounts.isEmpty()) reloadAccounts()
    val account = push.store.account(hint, _state.value.allAccounts.map { it.id }) ?: return
    syncPush(renewing = setOf(account))
    flush()
}

/** Stops the account's push before it is removed: that needs the account's sign-in. Removal goes on whatever the server says. */
internal suspend fun AppModel.stopPushBeforeRemoving(id: String) {
    val push = upkeep.push ?: return
    val host = host ?: return
    val registration = push.store.account(id)?.registration ?: return
    val server = push.store.server() ?: return
    stopPush(push, id, server, registration, host)
}

/** The account was removed: nothing of its push stays. */
internal fun AppModel.forgetPush(id: String) {
    upkeep.push?.store?.forget(id)
    upkeep.push?.consentNeeded?.remove(id)
}

/** One pass over the accounts. Whether the server refused the device's key. */
private suspend fun AppModel.pushEach(
    push: PushUpkeep,
    on: Boolean,
    deviceReady: Boolean,
    server: PushServer,
    renewing: Set<String>,
    reenabling: Set<String>,
    host: EngineHost,
): Boolean {
    val now = upkeep.now()
    // Those turned off too: what they still have is stopped.
    for (account in _state.value.allAccounts) {
        val kept = push.store.account(account.id)
        val registration = kept?.registration
        if (!on || !canPush(push, account) || !notifiesNow(account.id)) {
            if (registration != null) stopPush(push, account.id, server, registration, host)
            continue
        }
        if (!deviceReady) continue
        // Refused a moment ago: not at every sync, unless the server or a new sign-in asks.
        if (kept?.isWaiting(now) == true && account.id !in reenabling && account.id !in renewing) continue
        val step = when {
            account.id in reenabling -> Step.Enable(registration)
            registration != null -> {
                if (!registration.isDue(now) && account.id !in renewing) continue
                Step.Renew(registration)
            }
            account.id in push.consentNeeded -> continue
            else -> Step.Enable(null)
        }
        if (pushAccount(push, account.id, step, server, host) == Outcome.DeviceRejected) return true
    }
    return false
}

/** Gmail needs Nimbra's topic in this build; accounts with their own servers have no push (IMAP, JMAP). */
private fun canPush(push: PushUpkeep, account: Account): Boolean = when (account.kind) {
    AccountKind.GMAIL -> push.gmailTopic != null
    AccountKind.MICROSOFT -> true
    else -> false
}

/** Registers the device when its token changed or a day passed. Whether it is registered. */
private suspend fun AppModel.registerDevice(push: PushUpkeep, server: PushServer, host: EngineHost, force: Boolean = false): Boolean {
    val token = push.store.token ?: push.tokens.token()?.also { push.store.token = it } ?: return false
    val now = upkeep.now()
    if (!force && push.store.device?.isCurrent(token, now) == true) return true
    val failure = push.store.deviceFailure
    if (failure != null && failure.token == token && now >= failure.at && now - failure.at < PushConfig.RETRY_MS) return false
    if (!push.store.spendRegistration(now)) return false
    try {
        host.call { push.registrar.register(it, server, token) }
    } catch (error: MailError) {
        if (error == MailError.Offline) push.store.refundRegistration(now) else push.store.deviceFailure = PushStore.DeviceRecord(token, now)
        return false
    }
    push.store.deviceFailure = null
    push.store.device = PushStore.DeviceRecord(token, now)
    return true
}

private sealed interface Step {
    /** `enablePush`, ending what was kept first. */
    data class Enable(val replacing: PushStore.Registration?) : Step
    data class Renew(val kept: PushStore.Registration) : Step
}

private enum class Outcome { Done, Failed, DeviceRejected }

/**
 * Enables or renews an account's push and keeps what the engine answers. An account signed in
 * before Nimbra asked for push is set aside until it is signed in again; a device the server
 * forgot is registered again once.
 */
private suspend fun AppModel.pushAccount(push: PushUpkeep, id: String, step: Step, server: PushServer, host: EngineHost): Outcome {
    val target = PushTarget(server, push.gmailTopic.orEmpty(), push.store.hint(id))
    val work: (MailEngine) -> PushRegistration = when (step) {
        is Step.Enable -> { engine -> engine.enablePush(id, target, step.replacing?.engine) }
        is Step.Renew -> { engine -> engine.renewPush(id, target, step.kept.engine) }
    }
    val now = upkeep.now()
    var answer: PushRegistration? = null
    for (attempt in 0..1) {
        // None left today: the background check goes on until there is.
        if (!push.store.spendRegistration(now)) return Outcome.Failed
        try {
            answer = host.call(work)
            break
        } catch (error: MailError) {
            when {
                error == MailError.UnknownDevice && attempt == 0 ->
                    if (!registerDevice(push, server, host, force = true)) return Outcome.Failed
                error == MailError.Offline -> {
                    push.store.refundRegistration(now)
                    return Outcome.Failed
                }
                error == MailError.DeviceRejected -> return Outcome.DeviceRejected
                error is MailError.NeedsConsent -> {
                    push.consentNeeded.add(id)
                    return Outcome.Failed
                }
                // Unsupported, a failed proof, the server refusing: the background check goes on;
                // tried again in an hour at the soonest.
                else -> {
                    push.store.setAccount((push.store.account(id) ?: PushStore.AccountPush(target.hint)).copy(failedAt = now), id)
                    return Outcome.Failed
                }
            }
        }
    }
    val registration = answer ?: return Outcome.Failed
    push.consentNeeded.remove(id)
    val kept = push.store.account(id) ?: PushStore.AccountPush(target.hint)
    push.store.setAccount(kept.copy(registration = PushStore.Registration.of(registration), failedAt = null), id)
    return Outcome.Done
}

/** Stops an account's push. Kept when the server could not be told, to try again. */
private suspend fun AppModel.stopPush(push: PushUpkeep, id: String, server: PushServer, registration: PushStore.Registration, host: EngineHost) {
    val kept = registration.engine
    try {
        host.call { it.disablePush(id, server, kept) }
    } catch (error: MailError) {
        if (error == MailError.Offline) return
        // Refused for good (the account's sign-in is gone): nothing more to stop here; the
        // provider's side ends by itself within a week.
    }
    val account = push.store.account(id) ?: return
    push.store.setAccount(account.copy(registration = null), id)
}
