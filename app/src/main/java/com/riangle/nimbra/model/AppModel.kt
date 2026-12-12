package com.riangle.nimbra.model

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.SnoozedThread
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

/**
 * One mailbox of one account, or with an empty account ([every]), every account's of it
 * merged. No account has an empty id, so the key never names one.
 */
data class ListingKey(val accountId: String, val mailbox: Mailbox) {
    /** A list of every account's mailbox (All inboxes, or Starred, Sent… of every account). */
    val isEveryAccount: Boolean get() = accountId.isEmpty()

    companion object {
        /** Every account's [mailbox] merged, newest first (All inboxes is the inbox's). */
        fun every(mailbox: Mailbox) = ListingKey("", mailbox)

        /** All inboxes: every account's inbox merged, newest first. */
        val allInboxes = every(Mailbox.Inbox)
    }
}

/** A mailbox's threads as far as they are listed. */
data class Listing(
    val threads: List<ThreadRow> = emptyList(),
    /** Where the next page starts; null at the end. */
    val nextPage: String? = null,
    /** Brought up to date from the server since the app opened. */
    val isFresh: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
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
    /** The accounts on this device, in the engine's order. */
    val accounts: List<Account> = emptyList(),
    /** The account the Inbox shows. */
    val accountId: String? = null,
    /** The split inbox's category shown; null for the whole Inbox. */
    val split: SplitCategory? = null,
    val listings: Map<ListingKey, Listing> = emptyMap(),
    /** Each account's mailboxes in order, as the engine lists them. */
    val mailboxes: Map<String, List<MailboxEntry>> = emptyMap(),
    /** Unread threads per account, by label id ("INBOX", "CATEGORY_PERSONAL"). */
    val unread: Map<String, Map<String, Int>> = emptyMap(),
    /** Total threads per account, by label id ("DRAFT" for Drafts' count). */
    val totals: Map<String, Map<String, Int>> = emptyMap(),
    /** Snoozed threads and reminders by account, as the engine keeps them. */
    val snoozes: Map<String, List<SnoozedThread>> = emptyMap(),
    /** Mailboxes shows every account's mailboxes: All inboxes is the one selected there. */
    val showsEveryAccount: Boolean = false,
    /**
     * The Inbox tab lists every account's inbox (the phone's, set by its layout, as the
     * iPhone's is); otherwise the account picked.
     */
    val inboxMergesAccounts: Boolean = false,
    /** The Inbox lists every thread, or only the unread ones (02 · Inbox · Unread). */
    val inboxFilter: InboxFilter = InboxFilter.All,
    /** The app's appearance: the system's, or always light or dark. */
    val appearance: Appearance = Appearance.System,
    val threads: Map<ThreadKey, MailThread> = emptyMap(),
    val isOffline: Boolean = false,
    /** Accounts whose sign-in is gone. */
    val signedOut: Set<String> = emptySet(),
    val isSigningIn: Boolean = false,
    val notice: Notice? = null,
) {
    val account: Account? get() = accounts.firstOrNull { it.id == accountId }

    /** The account with [id]: a merged row's own, for instance. */
    fun account(id: String): Account? = accounts.firstOrNull { it.id == id }

    /**
     * Whether the account has the split inbox (Gmail's categories), as the engine lists its
     * mailboxes. Accounts with their own servers have one inbox.
     */
    fun hasSplitInbox(accountId: String?): Boolean =
        accountId != null && mailboxes[accountId]?.any { it.section == MailboxSection.SPLIT } == true

    /** The Inbox tab lists every account's inbox merged, with more than one account. */
    val isInboxMerged: Boolean get() = inboxMergesAccounts && accounts.size > 1

    /**
     * Whether the Inbox tab has the split inbox's chips: the account's, or merged, any
     * account's (a category then lists every Gmail account's).
     */
    val inboxHasSplit: Boolean
        get() = if (isInboxMerged) accounts.any { hasSplitInbox(it.id) } else hasSplitInbox(accountId)

    /** The mailbox the Inbox tab lists: the category picked, or the whole inbox. */
    val inboxMailbox: Mailbox get() = if (inboxHasSplit) com.riangle.nimbra.model.inboxMailbox(split) else Mailbox.Inbox

    /** The Inbox tab's listing: every account's (merged), else the account's. */
    val inboxKey: ListingKey?
        get() = if (isInboxMerged) ListingKey.every(inboxMailbox) else accountId?.let { ListingKey(it, inboxMailbox) }

    val inboxListing: Listing? get() = inboxKey?.let { listings[it] }

    /**
     * Unread threads in a split inbox category of the account shown, or (null) in its whole
     * inbox. Merged, every account's together.
     */
    fun unreadCount(category: SplitCategory?): Int {
        val label = category?.labelId ?: "INBOX"
        if (isInboxMerged) return accounts.sumOf { unread[it.id]?.get(label) ?: 0 }
        return accountId?.let { unread[it]?.get(label) } ?: 0
    }

    /** Unread threads in an account's inbox. */
    fun inboxUnread(accountId: String): Int = unread[accountId]?.get("INBOX") ?: 0

    /** The row of a thread in whatever listing has it. */
    fun row(key: ThreadKey): ThreadRow? =
        listings.entries.firstNotNullOfOrNull { (listing, value) ->
            value.threads.firstOrNull { it.id == key.threadId && (it.accountId ?: listing.accountId) == key.accountId }
        }
}

/** The app's appearance (Settings › Appearance, and 06 · Mailboxes' sun button). */
enum class Appearance { System, Light, Dark }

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
    /**
     * How many of each account's threads an every-account listing holds (All inboxes,
     * Starred, Sent…), growing a page at a time. Read and written on the main thread.
     */
    internal val everyPerAccount = mutableMapOf<Mailbox, UInt>()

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
