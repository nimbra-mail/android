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

/** Where the app is: opening the engine, connecting a first account, or reading mail. */
enum class Phase { Starting, Welcome, SignedIn, Failed }

/** One mailbox of one account. */
data class ListingKey(val accountId: String, val mailbox: Mailbox)

/** A mailbox's threads as far as they are listed. */
data class Listing(
    val threads: List<ThreadRow> = emptyList(),
    /** Where the next page starts; null at the end. */
    val nextPage: String? = null,
    /** Brought up to date from the server since the app opened. */
    val isFresh: Boolean = false,
)

/** A thread of an account. */
data class ThreadKey(val accountId: String, val threadId: String)

/** Something to tell the person, worded by the screen (strings are resources). */
sealed interface Notice {
    data class NotConfigured(val provider: OAuthProvider) : Notice
    data class Failed(val error: MailError) : Notice
    data object OtherAddressComing : Notice
}

/** The app's state, as the iOS app's `AppModel` keeps it. */
data class AppState(
    val phase: Phase = Phase.Starting,
    val accounts: List<Account> = emptyList(),
    /** The account the Inbox shows. */
    val accountId: String? = null,
    /** The split inbox's category shown; null for the whole Inbox. */
    val split: SplitCategory? = null,
    val listings: Map<ListingKey, Listing> = emptyMap(),
    /** Unread threads per account, by label id ("INBOX", "CATEGORY_PERSONAL"). */
    val unread: Map<String, Map<String, Int>> = emptyMap(),
    val threads: Map<ThreadKey, MailThread> = emptyMap(),
    val isOffline: Boolean = false,
    /** Accounts whose sign-in is gone. */
    val signedOut: Set<String> = emptySet(),
    val isSigningIn: Boolean = false,
    val notice: Notice? = null,
) {
    val account: Account? get() = accounts.firstOrNull { it.id == accountId }

    /** A Gmail account has Primary, Updates, Promotions and Social as chips. */
    val inboxHasSplit: Boolean get() = account?.kind == AccountKind.GMAIL

    val inboxKey: ListingKey? get() = accountId?.let { ListingKey(it, inboxMailbox(split)) }

    val inboxListing: Listing? get() = inboxKey?.let { listings[it] }

    fun unreadCount(category: SplitCategory?): Int =
        accountId?.let { unread[it]?.get(category?.labelId ?: "INBOX") } ?: 0

    fun row(key: ThreadKey): ThreadRow? =
        listings.entries.firstNotNullOfOrNull { (listing, value) ->
            if (listing.accountId == key.accountId) value.threads.firstOrNull { it.id == key.threadId } else null
        }
}

/**
 * The app's model: state the screens read, and what they call. Engine calls go through
 * [EngineHost] on its own threads; the state changes on the main thread.
 *
 * Errors: [engine] returns null on failure and hands the error to [handle]: offline sets
 * `isOffline` (never a notice), a gone sign-in adds the account to `signedOut`, and
 * `report = true` (what the person did) shows a notice.
 */
class AppModel(
    private val open: suspend () -> EngineHost,
    private val scope: CoroutineScope? = null,
) : ViewModel() {
    internal val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    /** Sign-in pages to open (in a Custom Tab), one at a time. */
    internal val _pages = Channel<String>(Channel.BUFFERED)
    val pages = _pages.receiveAsFlow()

    internal var host: EngineHost? = null
    /** The sign-in waiting for its page to come back. */
    internal var pending: PendingSignIn? = null

    internal data class PendingSignIn(val provider: OAuthProvider, val requestId: String, val scheme: String)

    internal val work: CoroutineScope get() = scope ?: viewModelScope

    fun start() {
        if (host != null) return
        work.launch {
            host = try {
                open()
            } catch (error: Throwable) {
                _state.update { it.copy(phase = Phase.Failed, notice = Notice.Failed(MailError.from(error))) }
                return@launch
            }
            reloadAccounts()
            if (_state.value.accounts.isEmpty()) {
                _state.update { it.copy(phase = Phase.Welcome) }
            } else {
                _state.update { it.copy(phase = Phase.SignedIn) }
                showInbox()
            }
        }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    // Errors

    /** Runs engine calls for [accountId]; null when they failed (see the class). */
    internal suspend fun <T> engine(accountId: String?, report: Boolean = false, work: (MailEngine) -> T): T? {
        val host = host ?: return null
        return try {
            host.call(work)
        } catch (error: MailError) {
            handle(error, accountId, report)
            null
        }
    }

    private fun handle(error: MailError, accountId: String?, report: Boolean) {
        _state.update { state ->
            when (error) {
                MailError.Offline -> state.copy(isOffline = true)
                is MailError.SignedOut -> {
                    val gone = error.accountId ?: accountId
                    state.copy(
                        signedOut = if (gone != null) state.signedOut + gone else state.signedOut,
                        notice = if (report) Notice.Failed(error) else state.notice,
                    )
                }
                else -> if (report) state.copy(notice = Notice.Failed(error)) else state
            }
        }
    }

    /** A call got through to the server: the account is online and signed in. */
    internal fun reached(accountId: String) =
        _state.update { it.copy(isOffline = false, signedOut = it.signedOut - accountId) }
}
