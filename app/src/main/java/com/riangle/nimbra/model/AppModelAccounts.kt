package com.riangle.nimbra.model

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Accounts and signing in (iOS: AppModel+Accounts.swift).

/**
 * The accounts as the engine has them, in its order, with each one's mailboxes and counts
 * as kept. The account shown stays, else the default one is shown.
 */
internal suspend fun AppModel.reloadAccounts() {
    val accounts = engine(null) { it.accounts() } ?: return
    val ids = accounts.map { it.id }.toSet()
    _state.update { state ->
        val shown = state.accountId?.takeIf { it in ids }
            ?: accounts.firstOrNull { it.isDefault }?.id
            ?: accounts.firstOrNull()?.id
        state.copy(
            accounts = accounts,
            accountId = shown,
            split = if (shown == state.accountId) state.split else null,
            listings = state.listings.filterKeys { it.isEveryAccount || it.accountId in ids },
            signedOut = state.signedOut intersect ids,
        )
    }
    for (account in accounts) {
        loadMailboxes(account.id)
        loadCachedCounts(account.id)
    }
}

/** Shows another account's inbox (its whole Inbox): from the device at once, then up to date. */
fun AppModel.selectAccount(accountId: String) {
    val state = _state.value
    if (accountId == state.accountId || state.accounts.none { it.id == accountId }) return
    _state.update { it.copy(accountId = accountId, split = null) }
    showInbox()
}

/**
 * The Inbox lists every account's inbox ([merges]), or the account shown. The phone's
 * layout merges it, as the iPhone's does; the account menu picks one.
 */
fun AppModel.setInboxMergesAccounts(merges: Boolean) {
    val before = _state.value.inboxMergesAccounts
    _state.update { it.copy(inboxMergesAccounts = merges) }
    if (merges != before && _state.value.phase == Phase.SignedIn) showInbox()
}

/** "Use another address": IMAP setup comes next on Android. */
fun AppModel.useOtherAddress() = _state.update { it.copy(notice = Notice.OtherAddressComing) }

/**
 * Signs in with Google or Microsoft on the provider's own page: asks the engine for the
 * page, and hands it to the screen to open. [finishSignIn] takes the page's answer.
 */
fun AppModel.signIn(provider: OAuthProvider) {
    val host = host ?: return
    val redirect = host.oauth.redirect(provider)
    if (redirect == null) {
        _state.update { it.copy(notice = Notice.NotConfigured(provider)) }
        return
    }
    work.launch {
        _state.update { it.copy(isSigningIn = true) }
        pending?.let { old -> engine(null) { it.cancelSignIn(old.requestId) } }
        pending = null
        val request = engine(null, report = true) { engine ->
            when (provider) {
                OAuthProvider.Google -> engine.beginGoogleSignIn(redirect.uri, null, false)
                OAuthProvider.Microsoft -> engine.beginMicrosoftSignIn(redirect.uri, null, null)
            }
        }
        _state.update { it.copy(isSigningIn = false) }
        if (request != null) {
            pending = AppModel.PendingSignIn(provider, request.id, redirect.scheme)
            _pages.send(request.url)
        }
    }
}

/**
 * The provider's page came back to the app ([callback], the redirect with its answer).
 * Taken only while a sign-in started here waits for that scheme, and only once.
 */
fun AppModel.finishSignIn(callback: String) {
    val waiting = pending ?: return
    if (!callback.startsWith(waiting.scheme + ":")) return
    pending = null
    work.launch {
        _state.update { it.copy(isSigningIn = true) }
        val added = engine(null, report = true) { engine ->
            when (waiting.provider) {
                OAuthProvider.Google -> engine.finishGoogleSignIn(waiting.requestId, callback)
                OAuthProvider.Microsoft -> engine.finishMicrosoftSignIn(waiting.requestId, callback)
            }
        }
        _state.update { it.copy(isSigningIn = false) }
        if (added != null) {
            reloadAccounts()
            _state.update { it.copy(phase = Phase.SignedIn, accountId = added.id, split = null) }
            showInbox()
        }
    }
}

/**
 * The account menu's pick: every account's inbox (null, All inboxes) or one account's.
 */
fun AppModel.showInboxOf(accountId: String?) {
    val state = _state.value
    if (accountId != null && state.accounts.none { it.id == accountId }) return
    _state.update {
        if (accountId == null) {
            it.copy(inboxMergesAccounts = true)
        } else {
            it.copy(inboxMergesAccounts = false, accountId = accountId, split = if (accountId == it.accountId) it.split else null)
        }
    }
    showInbox()
}
