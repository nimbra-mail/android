package com.riangle.nimbra.model

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.InboxCategories
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.ThemeColors
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/** Where the app is: opening the engine, connecting a first account, or reading mail. */
enum class Phase { Starting, Welcome, SignedIn }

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
    /**
     * What the device kept is the mailbox as it was last listed, so an empty one is known to
     * be empty (an inbox the device has listed before), before it is brought up to date.
     */
    val isKept: Boolean = false,
    /**
     * Its messages, one a row, could not be fetched and none is listed: they are not kept on
     * the phone (AppModelMessages), so the list says so rather than wait.
     */
    val isUnavailable: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
) {
    /**
     * Listed: up to date, or as kept from the last listing. Until then an empty list is still
     * coming (loading rows), after it is empty (Inbox zero).
     */
    val isListed: Boolean get() = isFresh || isKept
}

/** A thread of an account. */
data class ThreadKey(val accountId: String, val threadId: String)

/** The app's state, as the iOS app's `AppModel` keeps it. */
data class AppState(
    val phase: Phase = Phase.Starting,
    /**
     * Every account on this device, those turned off too, in the engine's order: what Settings
     * lists. Everything that shows, checks, sends or counts mail reads [accounts].
     */
    val allAccounts: List<Account> = emptyList(),
    /** The account the Inbox shows: always one of [spaceAccounts], null in an empty Space. */
    val accountId: String? = null,
    /** The Spaces, in the switcher's order; one alone holds every account (AppModelSpaces). */
    val spaces: List<Space> = emptyList(),
    /** The id of the Space shown; empty without Spaces. */
    val activeSpace: String = "",
    /** The ids of the accounts listed in the Space shown, in order, as the engine says (`spaceAccounts`). */
    val spaceAccountIds: List<String> = emptyList(),
    /** The account new mail is from in the Space shown (`spaceDefaultAccount`). */
    val spaceDefaultAccount: String? = null,
    /** How many times a Space was landed in (`landInSpace`): the tablet's list follows each. */
    val spaceLandings: Int = 0,
    /** The split inbox's category shown; null for the whole Inbox. */
    val split: InboxSplit? = null,
    /** How each account's inbox is divided and which of it notifies, once asked (AppModelCategories). */
    val categories: Map<String, InboxCategories> = emptyMap(),
    val listings: Map<ListingKey, Listing> = emptyMap(),
    /** Each account's mailboxes in order, as the engine lists them. */
    val mailboxes: Map<String, List<MailboxEntry>> = emptyMap(),
    /** The folders of the shared mailboxes each account opens, once listed by its server (SharedMailboxes). */
    val sharedFolders: Map<String, List<SharedFolder>> = emptyMap(),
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
    /** Threads open in 03 · Thread: their row and, once read, their messages (iOS: `opened`). */
    val opened: Map<ThreadKey, OpenedThread> = emptyMap(),
    /** Opened threads whose messages could not be loaded: the thread says so, with Try again. */
    val unreadable: Set<ThreadKey> = emptySet(),
    /**
     * Why each unreadable thread could not be read, in the engine's words, when it was not
     * the connection (iOS: `unreadableReasons`).
     */
    val unreadableReasons: Map<ThreadKey, Words> = emptyMap(),
    /** The engine's preferences as last read; null until they are. */
    val preferences: Preferences? = null,
    /** The preferences reading follows (the original view, images, when a thread is read). */
    val readingOptions: ReadingOptions = ReadingOptions(),
    /** Messages shown in the other view than Preferences say, by message id. */
    val otherView: Set<String> = emptySet(),
    /** Messages whose remote images were allowed for the session ("Load images"). */
    val imagesAllowed: Set<String> = emptySet(),
    /**
     * Conversations whose images the reader shows otherwise than Preferences say (Show images,
     * or Hide images), this session (`readerImagesShown`).
     */
    val readerImagesFlipped: Set<ThreadKey> = emptySet(),
    /** The toast over the tab bar or the thread's action bar (Undo). */
    val toast: Toast? = null,
    /** Threads picked in a list to act on together, while selecting (AppModelSelection). */
    val selection: ThreadSelection? = null,
    /** The last engine call could not reach a server. Cleared by the next that does. */
    val isOffline: Boolean = false,
    /** Whether the device has a network, as Android says (`followNetwork`); true until it says otherwise. */
    val hasNetwork: Boolean = true,
    /**
     * Still offline after the quick retries (`stayCurrent`), although the device has a
     * network: the servers really cannot be reached.
     */
    val isOfflineConfirmed: Boolean = false,
    /**
     * The mailbox listed last (the inbox, or a list in Mailboxes): where an opened thread's
     * neighbours are ([neighbours]).
     */
    val lastShown: ListingKey? = null,
    /** Accounts whose sign-in is gone. */
    val signedOut: Set<String> = emptySet(),
    /** A sign-in is under way (the provider's page, then the engine finishing it). */
    val isSigningIn: Boolean = false,
    /** The alert, while it is up (what the person did that failed). Dismissing it clears it. */
    val alert: MailError? = null,
    /** The add-account sheet, while it is up, and where it starts. */
    val addingAccount: AddAccountStart? = null,
    /** Search's results and People for what is typed (iOS: `searchResults`, `people`). */
    val search: SearchState = SearchState(),
    /** What Search shows before anything is typed (AppModelSearchHub); read through [shownHub]. */
    val searchHub: SearchHub = SearchHub(),
    /** The last searches, newest first; shown through [shownRecentSearches]. */
    val recentSearches: List<RecentSearch> = emptyList(),
    /** Each account's blocked addresses, as last read (12 · Blocked senders). */
    val blockedSenders: Map<String, List<String>> = emptyMap(),
    /**
     * The mail that waits for an answer in Gatekeeper, newest first, each row with its account
     * ([waiting]; AppModelGatekeeper).
     */
    val waitingMail: List<ThreadRow> = emptyList(),
    /** Whether each account's Gatekeeper is on, once Settings asked. */
    val gatekeeperOn: Map<String, Boolean> = emptyMap(),
    /** Messages saved to start others from (AppModelTemplates). */
    val templates: TemplatesState = TemplatesState(),
    /** Each account's mail filters, in order, as last read (AppModelFilters). */
    val filters: Map<String, List<MailFilter>> = emptyMap(),
    /** The filter being made or changed, while its page is up. */
    val filterForm: FilterForm? = null,
    /** Whether Nimbra may notify, 16 · Ask, and the thread a tapped notification opens. */
    val notifications: NotificationsState = NotificationsState(),
    /** The message being written, while 04 · Compose is up (iOS: `composer`). */
    val composer: Composer? = null,
    /** Accounts being turned off or on right now: a second tap does nothing. */
    val switchingAccounts: Set<String> = emptySet(),
    /** Messages sent from the composer and on their way (held for Undo, then handed over). */
    val outbox: List<OutboxItem> = emptyList(),
    /** Messages waiting for the connection, by account. */
    val waitingMessages: Map<String, Int> = emptyMap(),
    /** Changes waiting for the connection, by account. */
    val queuedChanges: Map<String, Int> = emptyMap(),
    /** Each account's Send later messages, soonest first. */
    val scheduledSends: Map<String, List<ScheduledSend>> = emptyMap(),
    /** What Scheduled's rows show of each message's draft, once read (AppModelScheduled). */
    val scheduledDrafts: Map<ScheduledKey, ScheduledDraft> = emptyMap(),
    /** The scheduled messages being sent right now: nothing else can be done with them. */
    val sendingScheduled: Set<ScheduledKey> = emptySet(),
    /** Send later that was due and cannot be protected as it asks, to say once each (AppModelHeldSends). */
    val heldSends: List<HeldSend> = emptyList(),
    /** The colors picked in Settings › Appearance › Colors, on the side [appearance] picks. */
    val themeColors: ThemeColors = ThemeColors.Nimbra,
    /** What a swipe on a thread's row does (Settings › Swipe Actions), kept on this phone. */
    val swipes: Swipes = Swipes.standard,
    /** Settings › Appearance › Inbox type: Starred first puts the starred threads above the rest. */
    val inboxType: InboxType = InboxType.Standard,
    /** Settings › Appearance › Inbox Zero: the sun and the moon, or Classic's headline. */
    val zeroLook: ZeroLook = ZeroLook.SunAndMoon,
    /** Settings › Appearance › Account colors: rows of a list of several accounts wear their account's colour. */
    val accountColors: Boolean = false,
    /** 08 · Settings is up (the account menu or Mailboxes opened it), and where it opened. */
    val showsSettings: Boolean = false,
    val settingsOpening: SettingsOpening = SettingsOpening.Home,
    /** Settings' own: the sources of senders' pictures, usage counts, Clear under way. */
    val settings: SettingsState = SettingsState(),
    /** The accounts' pictures, chosen or the provider's. */
    val accountPictures: AccountPictures = AccountPictures(),
    /** The phone's contacts as Settings shows them (Privacy & Security). */
    val contacts: ContactsState = ContactsState(),
    /** Each account's signatures as Settings last read them (iOS: `signatures`); none until read. */
    val signatures: Map<String, List<com.riangle.nimbra.core.SignatureInfo>> = emptyMap(),
    /** What each account signs and encrypts with, once its Security was opened; no secret in it. */
    val accountKeys: Map<String, AccountKeys> = emptyMap(),
    /** Accounts whose keys the phone would not hand over, and why. */
    val keysRefused: Map<String, Words> = emptyMap(),
    /** Other people's OpenPGP keys (Settings › Keys); null until read. */
    val keyBook: List<KnownOpenPgpKey>? = null,
    /**
     * Accounts whose inbox is coming down for the first time: nothing kept on the device, and
     * never listed here (AppModelFirstSync). The card over the tab bar says so ([firstSync]).
     */
    val firstSyncing: Set<String> = emptySet(),
    /** Group mail by sender (AppModelSenderGroups): the engine's grouping, once it is open. */
    val grouper: SenderGrouper? = null,
    /** The group on screen. */
    val openGroup: SenderGroupRef? = null,
    /** The rows the open group last listed: one left stays among them, for the screen and selecting. */
    val openGroupRows: List<ThreadRow> = emptyList(),
    /** What open groups found beyond their lists, and those whose sender has nothing older. */
    val groupSearches: Map<SenderGroupRef, SenderGroupSearch> = emptyMap(),
    val wholeGroups: Set<SenderGroupRef> = emptySet(),
    /** What a group's menu asks, and the Delete forever that waits for Google's full access. */
    val groupAsk: GroupAsk? = null,
    val groupNeedsAccess: GroupAsk? = null,
    /** The group whose Move to sheet is up. */
    val groupMove: GroupMove? = null,
) {
    /**
     * The accounts that are on, in order. One turned off (Settings, its page) is nowhere but in
     * Settings: the engine refuses to list, check or send for it.
     */
    val accounts: List<Account> = if (allAccounts.none { it.off }) allAccounts else allAccounts.filterNot { it.off }

    val account: Account? get() = accounts.firstOrNull { it.id == accountId }

    /**
     * Offline as the Inbox shows it: the device has no network, or the retries kept failing. A
     * call that fails while Android is still handing the app its network (at launch, back in
     * front) is not shown.
     */
    val showsOffline: Boolean get() = isOffline && (!hasNetwork || isOfflineConfirmed)

    /** The account with [id], on or off: a merged row's own, for instance. */
    fun account(id: String): Account? = allAccounts.firstOrNull { it.id == id }

    /**
     * The accounts listed in the Space shown, in the accounts' order: Mailboxes' accounts, All
     * inboxes, the From menu. Every account without Spaces.
     */
    val spaceAccounts: List<Account>
        get() = if (spaces.isEmpty()) accounts else accounts.filter { it.id in spaceAccountIds }

    /**
     * Whether the account has the split inbox (Gmail's categories), as the engine lists its
     * mailboxes. Accounts with their own servers have one inbox.
     */
    fun hasSplitInbox(accountId: String?): Boolean =
        accountId != null && mailboxes[accountId]?.any { it.section == MailboxSection.SPLIT } == true

    /** The Inbox tab lists every account's inbox merged, with more than one account in the Space shown. */
    val isInboxMerged: Boolean get() = inboxMergesAccounts && spaceAccounts.size > 1

    /**
     * Whether the Inbox tab has the split inbox's chips: the account's, or merged, any
     * account's (a category then lists every Gmail account's).
     */
    val inboxHasSplit: Boolean
        get() = if (isInboxMerged) spaceAccounts.any { hasSplitInbox(it.id) } else hasSplitInbox(accountId)

    /** The mailbox the Inbox tab lists: the category picked, or the whole inbox. */
    val inboxMailbox: Mailbox get() = inboxMailbox(shownSplit)

    /** The Inbox tab's listing: every account's (merged), else the account's. */
    val inboxKey: ListingKey?
        get() = if (isInboxMerged) ListingKey.every(inboxMailbox) else accountId?.let { ListingKey(it, inboxMailbox) }

    val inboxListing: Listing? get() = inboxKey?.let { listings[it] }

    /**
     * Unread threads in a split inbox category of the account shown, or (null) in its whole
     * inbox. Merged, every account's together.
     */
    fun unreadCount(category: InboxSplit?): Int {
        val labels = category?.labelIds ?: listOf("INBOX")
        val shown = (if (isInboxMerged) spaceAccounts.map { it.id } else listOfNotNull(accountId))
            // An account with no categories is in none, whatever was counted before.
            .filter { category == null || hasSplitInbox(it) }
        return shown.sumOf { id -> labels.sumOf { unread[id]?.get(it) ?: 0 } }
    }

    /** Unread threads in an account's inbox. */
    fun inboxUnread(accountId: String): Int = unread[accountId]?.get("INBOX") ?: 0

    /** A thread wherever it is shown: opened, else listed or found (iOS: `thread(_:)`). */
    fun thread(key: ThreadKey): ThreadRow? = opened[key]?.row ?: row(key)

    /** The row of a thread in whatever listing has it, else among Search's results or what waits in Gatekeeper. */
    fun row(key: ThreadKey): ThreadRow? =
        listings.entries.firstNotNullOfOrNull { (listing, value) ->
            value.threads.firstOrNull { it.id == key.threadId && (it.accountId ?: listing.accountId) == key.accountId }
        } ?: groupSearches.values.firstNotNullOfOrNull { search ->
            search.found.firstOrNull { it.id == key.threadId && it.accountId == key.accountId }
        } ?: search.results.firstOrNull { it.id == key.threadId && it.accountId == key.accountId } ?: waitingRow(key)
}

/** The app's appearance (Settings › Appearance, and 06 · Mailboxes' sun button): the phone's, or always light or dark. Kept on this phone. */
enum class Appearance { System, Light, Dark }

/**
 * The app's model: state the screens read, and what they call. Engine calls go through
 * [EngineHost] on its own threads; the state changes on the main thread.
 *
 * Errors: [engine] returns null on failure and hands the error to [handle]: offline sets
 * `isOffline` (never an alert), a gone sign-in adds the account to `signedOut`, and
 * `report = true` (what the person did) shows an alert.
 */
class AppModel(
    internal val open: suspend () -> EngineHost,
    private val scope: CoroutineScope? = null,
    /** Where downloaded attachments are written for opening and sharing; none in the tests that do not open them. */
    internal val files: AttachmentFiles? = null,
    /** Notifications, the background refresh and the clock (AppModelNotifications.kt, AppModelBackground.kt). */
    internal val upkeep: Upkeep = Upkeep(),
    /** What Settings keeps on the phone, its contacts and its image decoders. */
    internal val device: Device = Device(),
    /** Where closed messages that could not be saved are kept; null keeps none (the demo, most tests). */
    internal val heldDraftStore: HeldDraftStore? = null,
    /** Where the recent searches and the mail read last are kept; null keeps them for the run only (the demo, most tests). */
    internal val searchLists: SearchLists? = null,
) : ViewModel() {
    internal val _state = MutableStateFlow(
        AppState(
            appearance = device.settings.appearance,
            themeColors = device.settings.themeColors,
            swipes = device.settings.swipes,
            inboxType = device.settings.inboxType,
            zeroLook = device.settings.zeroLook,
            accountColors = device.settings.accountColors,
            settings = SettingsState(usageCounts = device.settings.usageCounts),
        ),
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    // Settings (AppModelSettings, AppModelAvatars, AppModelAccountPictures, AppModelSystemContacts)

    /** Senders' pictures for the avatars on screen. */
    val pictures = SenderPictures({ work }, device.images::avatar)
    /** The colours picked behind people's initials. */
    val avatarColors = AvatarColors { work }
    /** The phone's contacts, handed to the engine once Settings turns them on. */
    internal val systemContacts = SystemContacts(device.contacts, device.settings, { work }, { upkeep.sleep(it) })
    /** The accounts whose provider was asked for their photo this run. */
    internal val photosAsked = mutableSetOf<String>()
    /** Add account from Settings: the add-account sheet opens once Settings has closed. */
    internal var addsAccountAfterSettings = false
    /** The sources' last write, and how many changes were made, so the engine ends with the last one. */
    internal var avatarSourcesWrite: Job? = null
    internal var avatarSourcesEdits = 0

    init {
        _state.update { it.copy(contacts = systemContacts.state.value) }
        systemContacts.published = { contacts -> _state.update { it.copy(contacts = contacts) } }
        followSystemContacts()
    }

    /** Sign-in pages to open (in a Custom Tab), one at a time. */
    internal val _pages = Channel<String>(Channel.BUFFERED)
    val pages = _pages.receiveAsFlow()

    // Reading (AppModelReading, AppModelActions, AppModelToast); read and written on the main thread.

    /** Threads marked unread from the open thread: they stay unread while open. */
    internal val keptUnread = mutableSetOf<ThreadKey>()
    /** The undo each toast offers, by its id (`show`). */
    internal val toastUndos = mutableMapOf<Long, suspend () -> Unit>()
    /** Remote images fetched this session, by address (a session's worth). */
    internal val remoteImages = LinkedHashMap<String, ByteArray>()
    /** Reading ahead an opened thread's neighbours (`prepareNeighbours`). */
    internal var preparing: Job? = null
    /** Looking for the email a Nimbra link names (`openMessageLink`). */
    internal var openingLink: Job? = null
    /** Reading ahead the inbox's newest threads (`readInboxAhead`). */
    internal var readingAhead: Job? = null
    /** How long the marking-read wait sleeps; a test's own. */
    internal var readingSleep: suspend (Long) -> Unit = { delay(it) }
    /** How long a toast's own wait sleeps; a test's own. */
    internal var toastSleep: suspend (Long) -> Unit = { delay(it) }
    // Many conversations at once (AppModelBulkActions); read and written on the main thread.

    /** Actions on many conversations, one after another: the last one started. */
    internal var bulkTail: Job? = null
    /** Those running or waiting their turn, by id, and those asked to stop. */
    internal val bulkRuns = mutableMapOf<Long, Deferred<BulkResult>>()
    internal val bulkStops = mutableSetOf<Long>()
    /** Those whose Undo was tapped while they ran: undone as soon as they stop. */
    internal val bulkUndoAsked = mutableSetOf<Long>()
    /** Threads sent to the server in one call, at most (the engine's advice: a few hundred). */
    internal var bulkBatchSize = 100

    /** Whether TalkBack (or another screen reader) is on: toasts with Undo stay longer. */
    var screenReaderOn: () -> Boolean = { false }

    // Writing and sending (AppModelCompose, AppModelSending); read and written on the main thread.

    /** Each composer's draft save, waiting for typing to pause. */
    internal val draftSaves = mutableMapOf<Long, Job>()
    /** Composers that closed and are still saving what was written ([close]). */
    internal val closingComposers = mutableSetOf<Composer>()
    /**
     * Closed composers whose save failed and that are to come back, one at a time: once nothing
     * else is written, or once Settings closes ([settingsClosed]).
     */
    internal val unsavedComposers = mutableListOf<Composer>()
    /** Scheduled messages whose drafts are being read for their rows ([readScheduled]). */
    internal val readingScheduled = mutableSetOf<ScheduledKey>()
    /** Closed composers kept until they can be saved (AppModelHeldDrafts); on disk too. */
    internal val heldDrafts = mutableListOf<Composer>()
    /** What earlier runs kept of them was read. */
    internal var areHeldDraftsRestored = false
    /**
     * Drafts saved here, by the Drafts threads they were listed under: Gmail moves a draft that
     * is not a reply to a new thread at every save, so its rows open it by its draft id.
     */
    internal val savedDrafts = mutableMapOf<ThreadKey, String>()
    /** Accounts whose unsent mail from an earlier run was picked up (`pickUpUnsent`). */
    internal val pickedUp = mutableSetOf<String>()
    /** When each IMAP account last filed the copies in Sent it kept (`fileKeptCopies`), ms since 1970. */
    internal val copiesTried = mutableMapOf<String, Long>()
    /** The accounts filing them right now. */
    internal val filingCopies = mutableSetOf<String>()
    /** Accounts whose contacts were learnt this run (`learnContacts`), or that stopped. */
    internal val contactsLearnt = mutableSetOf<String>()
    /** Nimbra left the front (`enteredBackground`): toasts wait for it to come back. */
    internal var inBackground = false
    /** The toast shown while Nimbra was away, for when it is back. */
    internal var heldToast: Toast? = null
    /** How the composer's waits sleep (a draft save, the undo time); a test's own. */
    internal var composeSleep: suspend (Long) -> Unit = { delay(it) }
    /** The time now, in ms since 1970; a test's own. */
    internal var now: () -> Long = { System.currentTimeMillis() }

    // Gatekeeper (AppModelGatekeeper); read and written on the main thread.

    /** The answers and Undos on their way, by sender: what the lists show meanwhile. */
    internal val pendingAnswers = mutableMapOf<WaitingSender, PendingAnswer>()
    /** The last answer or Undo about each sender: the next one waits for it. */
    internal val answerTurns = mutableMapOf<WaitingSender, Job>()
    /** Each account's last switch in Settings: the next one waits for it. */
    internal val gatekeeperSwitches = mutableMapOf<String, Job>()
    /** Bumped as an answer, an Undo or a switch starts and ends: who waits, read before, is read again. */
    internal var gatekeeperGeneration = 0

    /** How many times the templates were read or changed: an earlier read keeps nothing it brings. Main thread. */
    internal var templateReads = 0

    // Search (AppModelSearch, AppModelSearchHub, AppModelRecentSearches); read and written on the main thread.

    /** Bumped with each search: one started before no longer says whether it is under way. */
    internal var searchRun = 0
    /** Where Search was in a search that is not kept, while its screen is away. In memory only. */
    internal var hiddenSearch: String? = null
    /** Bumped as the mail kept here goes: what was read for the hub before keeps nothing it brings. */
    internal var hubEpoch = 0
    /** What the hub is asking the servers, waited for before mail is erased. */
    internal val hubCalls = mutableSetOf<Job>()
    /** The accounts whose Sent and Done were brought up to date for the hub this run. */
    internal val sentAsked = mutableSetOf<String>()
    /** The rows of read mail no list has, as the server gave them. */
    internal val readRows = mutableMapOf<ThreadKey, ThreadRow>()
    /** The mail read last; null until read from the disk. Only while [searchTurn] is held. */
    internal var readMail: List<ReadMail>? = null
    /** Reads and changes of the two kept lists, one at a time, in the order asked. */
    internal val searchTurn = Mutex()

    // Mail filters (AppModelFilters); read and written on the main thread.

    /** Reads and changes of the filters, one at a time: a list read is never older than a change. */
    internal val filterTurn = Mutex()
    /** The wait before the form's search is counted, then the count. */
    internal var filterCounting: Job? = null
    /** How long that wait sleeps; a test's own. */
    internal var filterSleep: suspend (Long) -> Unit = { delay(it) }
    /** The accounts whose mail that came while the app was closed was filtered this run. */
    internal val filtersSwept = mutableSetOf<String>()

    internal var host: EngineHost? = null
    /** The sign-in waiting for its page to come back. */
    internal var pending: PendingSignIn? = null
    /**
     * How many of each account's threads an every-account listing holds (All inboxes,
     * Starred, Sent…), growing a page at a time. Read and written on the main thread.
     */
    internal val everyPerAccount = mutableMapOf<Mailbox, UInt>()
    /**
     * Threads that left a listing here and are kept out of what it brings back, until the
     * server's listing agrees (AppModelLeft). Read and written on the main thread.
     */
    internal val left = mutableListOf<LeftListing>()

    // Paperclips on Gmail rows (AppModelAttachmentFlags); read and written on the main thread.

    /** What came back for each row asked about at its date; null while asked, or when unknown. */
    internal val filesAsked = mutableMapOf<FilesAsked, Boolean?>()
    /** The listing each account's asking wants next. */
    internal val filesWanted = mutableMapOf<String, ListingKey>()
    /** Each account's asking under way. */
    internal val filesAsking = mutableMapOf<String, Job>()
    /** The launch put the last place back (AppModelPlace): from then on, changes are kept. */
    internal var isPlaceRestored = false
    /**
     * Bumped each time the Space shown or its accounts change (`reloadAccounts`): an
     * every-account load started before keeps nothing it brings, so one Space's All inboxes
     * never shows in another. Read and written on the main thread.
     */
    internal var spaceGeneration = 0
    /**
     * Bumped when lists go from conversations to one row per message or back (`rowsChanged`):
     * a load started before keeps nothing it brings. Read and written on the main thread.
     */
    internal var rowsGeneration = 0
    /** The searches for a sender's older mail started so far (AppModelSenderGroups). Main thread. */
    internal var groupTokens = 0L
    /** How long the pause after a rate limit sleeps; a test's own. */
    internal var groupSleep: suspend (Long) -> Unit = { delay(it) }
    /** Where each account's next page starts in an every-account list of messages (AppModelMessages). Main thread. */
    internal val everyMessagesNext = mutableMapOf<Mailbox, Map<String, String>>()

    /**
     * A sign-in whose page is out: the provider, the engine's request, the scheme its answer
     * comes back to, and the account it signs in again (null for a new one). [opened] once
     * the page is in front, so the app coming back without an answer means it was closed.
     */
    internal data class PendingSignIn(
        val provider: OAuthProvider,
        val requestId: String,
        val scheme: String,
        val accountId: String?,
        val opened: Boolean = false,
    )

    internal val work: CoroutineScope get() = scope ?: viewModelScope

    fun start() {
        if (host != null) return
        work.launch {
            val opened = try {
                open()
            } catch (error: Throwable) {
                // Nothing can be read without it: Welcome, with what went wrong.
                _state.update { it.copy(phase = Phase.Welcome, alert = MailError.from(error)) }
                return@launch
            }
            host = opened
            _state.update { it.copy(grouper = SenderGrouper(opened.engine::senderGroups)) }
            pictures.attach(opened)
            avatarColors.attach(opened)
            systemContacts.attach(opened)
            // The inbox opens where it was left (AppModelPlace).
            val place = restoreAccount()
            reloadAccounts()
            restoreHeldDrafts()
            restoreSplit(place)
            // How the lists read (conversations, or one row per message) before the first is listed.
            loadPreferences()
            loadTemplates()
            val signedIn = _state.value.allAccounts.isNotEmpty()
            _state.update { it.copy(phase = if (signedIn) Phase.SignedIn else Phase.Welcome) }
            // Gmail's Send mail as addresses and JMAP identities, for From, while the inbox comes up.
            work.launch { refreshListedAliases() }
            if (signedIn) showInbox()
        }
    }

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

    /** Takes a failure in: the connection, a sign-in that is gone, or an alert. */
    internal fun handle(error: MailError, accountId: String?, report: Boolean) {
        _state.update { state ->
            if (error == MailError.Offline) {
                // Offline is shown as a state, never as an alert.
                return@update state.copy(isOffline = true)
            }
            val named = when (error) {
                is MailError.SignedOut -> error.accountId
                is MailError.NeedsAppPassword -> error.accountId
                else -> null
            }
            val signedOut = if (error is MailError.SignedOut || error is MailError.NeedsAppPassword) {
                // The engine names the account; null is an address being added, not one listed.
                val gone = named?.takeIf { id -> state.allAccounts.any { it.id == id } } ?: accountId
                if (gone != null) state.signedOut + gone else state.signedOut
            } else {
                state.signedOut
            }
            state.copy(signedOut = signedOut, alert = if (report) error else state.alert)
        }
    }

    /** A call got through to the server: the account is online and signed in. */
    internal fun reached(accountId: String) =
        _state.update { it.copy(isOffline = false, isOfflineConfirmed = false, signedOut = it.signedOut - accountId) }
}
