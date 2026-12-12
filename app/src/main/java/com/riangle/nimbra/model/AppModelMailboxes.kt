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

// Listings, the split inbox and counts (iOS: AppModel+Mailboxes.swift).

/** The Inbox: what the device keeps at once, then brought up to date. */
fun AppModel.showInbox() {
    val key = _state.value.inboxKey ?: return
    work.launch {
        engine(key.accountId) { it.cachedThreads(key.accountId, key.mailbox) }?.let { rows ->
            _state.update { state ->
                val listing = state.listings[key] ?: Listing()
                state.copy(listings = state.listings + (key to listing.copy(threads = rows)))
            }
        }
        loadCounts(key.accountId)
        refresh(key)
    }
}

fun AppModel.selectSplit(category: SplitCategory?) {
    _state.update { it.copy(split = category) }
    showInbox()
}

/** Pull to refresh, or the app back in front. */
fun AppModel.refreshInbox() {
    val key = _state.value.inboxKey ?: return
    work.launch { refresh(key) }
}

internal suspend fun AppModel.refresh(key: ListingKey) {
    val page = engine(key.accountId) { it.refreshMailbox(key.accountId, key.mailbox) } ?: return
    reached(key.accountId)
    _state.update { state ->
        state.copy(listings = state.listings + (key to Listing(page.threads, page.nextPage, isFresh = true)))
    }
    loadCounts(key.accountId)
}

/** The next page of the Inbox, as the list reaches its end. */
fun AppModel.loadMoreInbox() {
    val key = _state.value.inboxKey ?: return
    val next = _state.value.listings[key]?.nextPage ?: return
    work.launch {
        val page = engine(key.accountId) { it.loadMore(key.accountId, key.mailbox, next) } ?: return@launch
        _state.update { state ->
            val listing = state.listings[key] ?: Listing()
            if (listing.nextPage != next) return@update state
            val seen = listing.threads.map { it.id }.toSet()
            val more = listing.copy(threads = listing.threads + page.threads.filter { it.id !in seen }, nextPage = page.nextPage)
            state.copy(listings = state.listings + (key to more))
        }
    }
}

internal suspend fun AppModel.loadCounts(accountId: String) {
    val counts = engine(accountId) { it.cachedCounts(accountId) } ?: return
    _state.update { state ->
        state.copy(unread = state.unread + (accountId to counts.associate { it.labelId to it.unread.toInt() }))
    }
}
