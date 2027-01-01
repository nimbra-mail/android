package com.riangle.nimbra.app.duo

import com.riangle.nimbra.model.showedRequestedList
import com.riangle.nimbra.model.showsMailboxList
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.app.AppTab
import com.riangle.nimbra.app.FirstSyncHost
import com.riangle.nimbra.app.ToastHost
import com.riangle.nimbra.app.WindowShape
import com.riangle.nimbra.app.keyboard.LocalMailKeys
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.LocalRowsAreNarrow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.TabBar
import com.riangle.nimbra.design.TabBarItem
import com.riangle.nimbra.design.TabBarMeasures
import com.riangle.nimbra.features.gatekeeper.GatekeeperScreen
import com.riangle.nimbra.features.inbox.InboxScreen
import com.riangle.nimbra.features.inbox.LocalListInset
import com.riangle.nimbra.features.inbox.LocalThreadSelection
import com.riangle.nimbra.features.inbox.ThreadSelection
import com.riangle.nimbra.features.inbox.ThreadSwipes
import com.riangle.nimbra.features.inbox.threadSwipes
import com.riangle.nimbra.features.inboxzero.InboxZeroLayout
import com.riangle.nimbra.features.inboxzero.InboxZeroView
import com.riangle.nimbra.features.labels.LabelEditing
import com.riangle.nimbra.features.mailboxes.EmptyBinDialogs
import com.riangle.nimbra.features.mailboxes.MailboxListScreen
import com.riangle.nimbra.features.mailboxes.MailboxesActions
import com.riangle.nimbra.features.mailboxes.MailboxesScreen
import com.riangle.nimbra.features.scheduled.ScheduledScreen
import com.riangle.nimbra.features.search.SearchScreen
import com.riangle.nimbra.features.selection.SelectionActionBar
import com.riangle.nimbra.features.selection.SelectionActionBarHeight
import com.riangle.nimbra.features.spaces.SpaceSwitcherHost
import com.riangle.nimbra.features.templates.TemplatesScreen
import com.riangle.nimbra.features.thread.LocalThreadLayout
import com.riangle.nimbra.features.thread.ThreadLayout
import com.riangle.nimbra.features.thread.ThreadScreen
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.addAccount
import com.riangle.nimbra.model.answerSender
import com.riangle.nimbra.model.cancelToast
import com.riangle.nimbra.model.closeSenderGroup
import com.riangle.nimbra.model.endRelatedSearch
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.listShown
import com.riangle.nimbra.model.loadMoreInbox
import com.riangle.nimbra.model.loadMoreMailbox
import com.riangle.nimbra.model.markAllRead
import com.riangle.nimbra.model.moveListedAccount
import com.riangle.nimbra.model.notifiedThreadShown
import com.riangle.nimbra.model.openDraft
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.refreshCountingNew
import com.riangle.nimbra.model.refreshInboxCountingNew
import com.riangle.nimbra.model.refreshMailboxesShown
import com.riangle.nimbra.model.selectAccount
import com.riangle.nimbra.model.selectSplit
import com.riangle.nimbra.model.setAccountSpace
import com.riangle.nimbra.model.setAppearance
import com.riangle.nimbra.model.setInboxFilter
import com.riangle.nimbra.model.setInboxMergesAccounts
import com.riangle.nimbra.model.setShowsEveryAccount
import com.riangle.nimbra.model.showEveryAccountsMailboxes
import com.riangle.nimbra.model.showInboxOf
import com.riangle.nimbra.model.showListing
import com.riangle.nimbra.model.showMailboxes
import com.riangle.nimbra.model.shownSpace
import com.riangle.nimbra.model.startCompose
import com.riangle.nimbra.model.switchSpaceBy
import com.riangle.nimbra.model.undoToast
import com.riangle.nimbra.model.waiting

/**
 * A foldable's open screen, and any window from 600 to 900 dp wide (iOS: DuoSplitView, the
 * iPhone Duo's Open landscape and Open portrait): the list and the thread side by side.
 *
 * - Landscape (the book posture, the hinge upright): the list fills the half left of the
 *   hinge, with the tab bar and Compose under it; the thread fills the right half.
 * - Portrait (tabletop, the hinge across): the list is 300 dp wide beside the thread, the tab
 *   bar under the list and the thread's actions under the thread, level with it.
 *
 * The Sidebar button over the thread hides the list (and the tab bar with it) for the thread
 * alone, its text in a 560 dp column centred on the screen. On Mailboxes, the thread's side
 * lists the account's inbox, or the mailbox chosen, whose threads open over it.
 */
@Composable
fun DuoSplitView(model: AppModel, state: AppState, window: WindowShape) {
    val colors = NimbraTheme.colors
    val posture = window.posture ?: DuoPosture.Portrait
    val listWidth = posture.listWidth(window.width, window.hinge).dp
    val threadStart = if (posture == DuoPosture.Landscape) posture.threadStart(window.width, window.hinge).dp else listWidth + 1.dp
    var tab by rememberSaveable { mutableStateOf(AppTab.Inbox) }
    // The thread open beside the list.
    var selection by remember { mutableStateOf<ThreadKey?>(null) }
    // The list is on screen; the Sidebar button hides it.
    var showsList by rememberSaveable { mutableStateOf(true) }
    // On Mailboxes, the mailbox listed beside them (the account's Inbox until one is chosen;
    // All inboxes when it was picked last run), and a thread opened over it.
    var mailbox by remember { mutableStateOf<ListingKey?>(if (state.showsEveryAccount) ListingKey.allInboxes else null) }
    // Scheduled listed there instead.
    var scheduled by remember { mutableStateOf<ListChoice.Scheduled?>(null) }
    // The templates listed there instead.
    var templates by rememberSaveable { mutableStateOf(false) }
    var pushed by remember { mutableStateOf<ThreadKey?>(null) }
    // Gatekeeper's list in the Inbox's place, of an account or of every one.
    var gatekeeper by remember { mutableStateOf<ListChoice.Gatekeeper?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchThread by remember { mutableStateOf<ThreadKey?>(null) }
    val swipes = threadSwipes(model, state)
    val keys = LocalMailKeys.current

    // The Inbox is every account's, as on the phone; its menu picks one.
    LaunchedEffect(Unit) { model.setInboxMergesAccounts(true) }
    // A Space opened: nothing of the last one's stays beside the list.
    LaunchedEffect(state.spaceLandings) {
        if (state.spaceLandings == 0) return@LaunchedEffect
        mailbox = if (state.showsEveryAccount) ListingKey.allInboxes else null
        scheduled = null
        templates = false
        selection = null
        pushed = null
        gatekeeper = null
    }
    LaunchedEffect(mailbox) { model.showsMailboxList(mailbox) }
    // Show all under the Starred section: that mailbox beside Mailboxes.
    LaunchedEffect(state.requestedList) {
        val key = state.requestedList ?: return@LaunchedEffect
        tab = AppTab.Mailboxes
        mailbox = key
        scheduled = null
        templates = false
        pushed = null
        selection = null
        model.showedRequestedList()
    }
    // A tapped notification's thread opens beside the Inbox.
    LaunchedEffect(state.notifications.notifiedThread) {
        val notified = state.notifications.notifiedThread ?: return@LaunchedEffect
        tab = AppTab.Inbox
        gatekeeper = null
        state.openGroup?.let { model.closeSenderGroup(it.key) }
        selection = notified
        model.notifiedThreadShown()
    }
    SideEffect {
        keys?.search = { searching = true }
        keys?.isSearching = searching
    }
    DisposableEffect(keys) { onDispose { keys?.search = null } }
    // Find related: Search opens with its search, over the thread it came from.
    LaunchedEffect(state.search.request) {
        if (state.search.request == null) return@LaunchedEffect
        searchThread = null
        searching = true
    }
    // Search closed: a Find related search's account gives way to the one shown.
    LaunchedEffect(searching) { if (!searching) model.endRelatedSearch() }
    BackHandler(searching) { if (searchThread != null) searchThread = null else searching = false }
    BackHandler(!searching && pushed != null) { pushed = null }
    BackHandler(!searching && pushed == null && mailbox != null && tab == AppTab.Mailboxes) { mailbox = null }
    BackHandler(!searching && scheduled != null && tab == AppTab.Mailboxes) { scheduled = null }
    BackHandler(!searching && templates && tab == AppTab.Mailboxes) { templates = false }
    BackHandler(!searching && gatekeeper != null && tab == AppTab.Inbox) { gatekeeper = null }
    BackHandler(!searching && !showsList) { showsList = true }
    val openGatekeeper: (String?) -> Unit = {
        tab = AppTab.Inbox
        gatekeeper = ListChoice.Gatekeeper(it)
        selection = null
        showsList = true
    }
    // The answer about the sender of a mail opened from there.
    val answer: ((Boolean) -> Unit)? = gatekeeper?.let { shown ->
        { accept ->
            selection?.let { model.answerSender(it, accept) }
            selection = null
            showsList = true
            if (model.state.value.waiting(shown.accountId).isEmpty()) gatekeeper = null
        }
    }

    // 07 · Inbox zero: the Inbox is empty, and listed; one sky behind both sides.
    val isInboxZero = tab == AppTab.Inbox && gatekeeper == null && state.inboxListing?.threads.isNullOrEmpty() && state.inboxListing?.isListed == true
    val sidebarButton = @Composable {
        GlassIconButton(NimbraIcon.Sidebar, stringResource(if (showsList) R.string.hide_list else R.string.show_list), { showsList = !showsList })
    }
    val bottomInset = TabBarMeasures.height + TabBarMeasures.bottomGap + 16.dp

    Box(Modifier.fillMaxSize().background(colors.bgList)) {
        if (isInboxZero) {
            InboxZeroView(state.zeroLook, layout = if (posture == DuoPosture.Landscape) InboxZeroLayout.DuoLandscape(listWidth.value) else InboxZeroLayout.DuoPortrait)
        }
        if (!showsList) {
            // The thread alone: its text in a 560 dp column centred on the screen.
            CompositionLocalProvider(LocalThreadLayout provides ThreadLayout(maxWidth = ReadingWidth + 40.dp)) {
                Detail(model, state, tab, selection, mailbox, scheduled, templates, pushed, swipes, sidebarButton, isInboxZero,
                    onSelect = { selection = it }, onPush = { pushed = it }, onMailbox = { mailbox = it }, onScheduledClosed = { scheduled = null }, onTemplatesClosed = { templates = false }, onGatekeeper = openGatekeeper, onAnswer = answer)
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(listWidth).fillMaxHeight()) {
                    ListSide(model, state, tab, selection, swipes, bottomInset, isInboxZero, isNarrow = posture == DuoPosture.Portrait,
                        onSelect = { selection = it },
                        onMailbox = { key ->
                            mailbox = key
                            scheduled = null
                            templates = false
                            pushed = null
                        },
                        onScheduled = {
                            scheduled = ListChoice.Scheduled(it)
                            templates = false
                            pushed = null
                        },
                        onTemplates = {
                            templates = true
                            scheduled = null
                            pushed = null
                        },
                        onSearch = { searching = true },
                        gatekeeper = gatekeeper,
                        onGatekeeper = openGatekeeper,
                        onGatekeeperClosed = { gatekeeper = null },
                    )
                    Toasts(model, state, Modifier.align(Alignment.BottomCenter), above = TabBarMeasures.height + TabBarMeasures.bottomGap + 12.dp)
                    // Selecting in the Inbox: the selection's actions take the tab bar's place.
                    val selectingInbox = tab == AppTab.Inbox && state.isSelecting(state.inboxKey)
                    SlidingBar(!selectingInbox, Modifier.align(Alignment.BottomCenter)) {
                        TabBar(
                            items = AppTab.entries.map { TabBarItem(it.icon, stringResource(it.title)) },
                            selected = tab.ordinal,
                            onSelect = { tab = AppTab.entries[it] },
                            composeLabel = stringResource(R.string.compose),
                            onCompose = { model.startCompose() },
                            modifier = Modifier.navigationBarsPadding().padding(bottom = TabBarMeasures.bottomGap),
                        )
                    }
                    SlidingBar(selectingInbox, Modifier.align(Alignment.BottomCenter)) {
                        SelectionActionBar(
                            state = state,
                            selecting = swipes.selecting,
                            isCompact = posture == DuoPosture.Portrait,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(start = 8.dp, end = 8.dp, bottom = TabBarMeasures.bottomGap + (TabBarMeasures.height - SelectionActionBarHeight) / 2),
                        )
                    }
                }
                // The line between the list and the thread (Figma: Divider, border/subtle),
                // as wide as the hinge; none across Inbox zero's sky.
                Box(Modifier.width(threadStart - listWidth).fillMaxHeight().background(if (isInboxZero) Color.Transparent else colors.borderSubtle))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Detail(model, state, tab, selection, mailbox, scheduled, templates, pushed, swipes, sidebarButton, isInboxZero,
                        onSelect = { selection = it }, onPush = { pushed = it }, onMailbox = { mailbox = it }, onScheduledClosed = { scheduled = null }, onTemplatesClosed = { templates = false }, onGatekeeper = openGatekeeper, onAnswer = answer)
                    // Selecting in the list on this side (Mailboxes): its actions over the list's foot.
                    val detailList = if (tab == AppTab.Mailboxes && pushed == null && scheduled == null && !templates) mailbox ?: state.inboxKey else null
                    SlidingBar(state.isSelecting(detailList), Modifier.align(Alignment.BottomCenter)) {
                        SelectionActionBar(state, swipes.selecting, Modifier.navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
                    }
                }
            }
        }

        // Search over the whole screen, a found thread over it.
        AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(colors.bgList)) {
                SearchScreen(model, state, everyAccount = if (tab == AppTab.Inbox) state.isInboxMerged else state.showsEveryAccount, onOpen = { searchThread = it }, onBack = { searching = false })
                searchThread?.let { found -> ThreadScreen(model, state, found) { searchThread = null } }
            }
        }
    }
}

/** The list's side of a tab: the Inbox, its rows picking the thread beside it, or Mailboxes. */
@Composable
private fun ListSide(
    model: AppModel,
    state: AppState,
    tab: AppTab,
    selection: ThreadKey?,
    swipes: ThreadSwipes,
    bottomInset: Dp,
    isInboxZero: Boolean,
    isNarrow: Boolean,
    onSelect: (ThreadKey) -> Unit,
    onMailbox: (ListingKey) -> Unit,
    onScheduled: (accountId: String?) -> Unit,
    onTemplates: () -> Unit,
    onSearch: () -> Unit,
    gatekeeper: ListChoice.Gatekeeper?,
    onGatekeeper: (accountId: String?) -> Unit,
    onGatekeeperClosed: () -> Unit,
) {
    if (tab == AppTab.Inbox && gatekeeper != null) {
        GatekeeperScreen(model, state, gatekeeper.accountId, bottomInset, onOpen = onSelect, onBack = onGatekeeperClosed, selection = selection)
        return
    }
    when (tab) {
        // Narrower than a phone (portrait's 300 dp): the title leads the bar, and rows leave their pill out.
        AppTab.Inbox -> CompositionLocalProvider(
            LocalThreadSelection provides ThreadSelection(selection),
            LocalListInset provides 8.dp,
            LocalRowsAreNarrow provides isNarrow,
        ) {
            InboxScreen(
                state = state,
                bottomInset = bottomInset,
                reselections = 0,
                onShowInbox = { model.showInboxOf(it) },
                onSearch = onSearch,
                onFilter = { model.setInboxFilter(it) },
                onSplit = { model.selectSplit(it) },
                onRefresh = { model.refreshInboxCountingNew() },
                onLoadMore = { model.loadMoreInbox() },
                onOpen = { row -> onSelect(ThreadKey(row.accountOf(state.inboxKey?.accountId), row.id)) },
                onMarkAllRead = { model.markAllRead(ListChoice.Inbox) },
                onAddAccount = { model.addAccount(AddAccountStart.Providers) },
                onSettings = { model.openSettings() },
                swipes = swipes,
                // Only the title over the sky once the whole Inbox is empty (07 · Inbox zero · Open).
                showsInboxZero = false,
                showsChips = !isInboxZero,
                titleLeads = isNarrow,
                onGatekeeper = onGatekeeper,
            )
        }
        // A mailbox opens beside them, not over them.
        AppTab.Mailboxes -> MailboxesScreen(
            state = state,
            bottomInset = bottomInset,
            reselections = 0,
            actions = MailboxesActions(
                showMailboxes = { every ->
                    if (every) model.showEveryAccountsMailboxes() else state.accountId?.let { model.showMailboxes(it) }
                },
                refresh = { every -> model.refreshMailboxesShown(every) },
                selectEveryAccount = { model.setShowsEveryAccount(true) },
                selectAccount = { id ->
                    model.setShowsEveryAccount(false)
                    model.selectAccount(id)
                },
                open = onMailbox,
                openScheduled = onScheduled,
                openTemplates = onTemplates,
                moveAccount = { from, to -> model.moveListedAccount(from, to) },
                setAppearance = { model.setAppearance(it) },
                addAccount = { model.addAccount(AddAccountStart.Providers) },
                settings = { model.openSettings() },
                editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                spaceSwitcher = { modifier -> SpaceSwitcherHost(model, state, modifier) },
                switchSpaceBy = { model.switchSpaceBy(it) },
                moveHere = { id -> state.shownSpace?.let { model.setAccountSpace(id, it.id) } },
            ),
        )
    }
}

/**
 * The thread's side: the thread open in the Inbox (or nothing yet), or on Mailboxes the
 * mailbox chosen (else the account's inbox), whose threads open over it.
 */
@Composable
private fun Detail(
    model: AppModel,
    state: AppState,
    tab: AppTab,
    selection: ThreadKey?,
    mailbox: ListingKey?,
    scheduled: ListChoice.Scheduled?,
    templates: Boolean,
    pushed: ThreadKey?,
    swipes: ThreadSwipes,
    sidebarButton: @Composable () -> Unit,
    isInboxZero: Boolean,
    onSelect: (ThreadKey?) -> Unit,
    onPush: (ThreadKey?) -> Unit,
    onMailbox: (ListingKey?) -> Unit,
    onScheduledClosed: () -> Unit,
    onTemplatesClosed: () -> Unit,
    onGatekeeper: (accountId: String?) -> Unit,
    onAnswer: ((accept: Boolean) -> Unit)?,
) {
    val colors = NimbraTheme.colors
    // The list in front: an opened thread's neighbours are read ahead from it first.
    val shown = if (tab == AppTab.Mailboxes) mailbox ?: state.inboxKey else state.inboxKey
    LaunchedEffect(shown) { model.listShown(shown) }
    when {
        tab == AppTab.Mailboxes && pushed != null -> key(pushed) {
            ThreadScreen(model, state, pushed) { onPush(null) }
        }
        tab == AppTab.Mailboxes && templates -> TemplatesScreen(model, state, bottomInset = 24.dp, onBack = onTemplatesClosed)
        tab == AppTab.Mailboxes && scheduled != null -> key(scheduled) {
            ScheduledScreen(model, state, scheduled.accountId, bottomInset = 24.dp, onSearch = null, onBack = onScheduledClosed)
        }
        tab == AppTab.Mailboxes && mailbox != null -> key(mailbox) {
            MailboxListScreen(
                state = state,
                key = mailbox,
                bottomInset = 24.dp,
                onShow = { model.showListing(mailbox) },
                onRefresh = { model.refreshCountingNew(mailbox) },
                onLoadMore = { model.loadMoreMailbox(mailbox) },
                onOpen = { row ->
                    val thread = ThreadKey(row.accountOf(mailbox.accountId), row.id)
                    if (mailbox.mailbox == Mailbox.Drafts) model.openDraft(thread) else onPush(thread)
                },
                onSearch = {},
                onBack = { onMailbox(null) },
                onMarkAllRead = { model.markAllRead(ListChoice.Listing(mailbox)) },
                editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                emptyBin = { emptying, done -> EmptyBinDialogs(model, state, emptying, done) },
                swipes = swipes,
                onGatekeeper = onGatekeeper,
            )
        }
        // 06 · Mailboxes · Open: the account's inbox beside them, its threads opening over it.
        tab == AppTab.Mailboxes -> InboxScreen(
            state = state,
            bottomInset = 24.dp,
            reselections = 0,
            onShowInbox = { model.showInboxOf(it) },
            onSearch = {},
            onFilter = { model.setInboxFilter(it) },
            onSplit = { model.selectSplit(it) },
            onRefresh = { model.refreshInboxCountingNew() },
            onLoadMore = { model.loadMoreInbox() },
            onOpen = { row -> onPush(ThreadKey(row.accountOf(state.inboxKey?.accountId), row.id)) },
            onMarkAllRead = { model.markAllRead(ListChoice.Inbox) },
            swipes = swipes,
            onGatekeeper = onGatekeeper,
        )
        selection != null -> key(selection) {
            ThreadScreen(
                model = model,
                state = state,
                key = selection,
                leading = sidebarButton,
                // Done, trashed or snoozed: the thread has left the inbox, and its side empties.
                onGone = { onSelect(null) },
                onAnswer = onAnswer,
                onBack = { onSelect(null) },
            )
        }
        // Nothing open: the list's background, or Inbox zero's sky behind it.
        else -> Box(Modifier.fillMaxSize().then(if (isInboxZero) Modifier else Modifier.background(colors.bgList)))
    }
}

/** Notices (sending, undo, the first sync's card) [above] the foot of the list's side, over the tab bar. */
@Composable
private fun Toasts(model: AppModel, state: AppState, modifier: Modifier, above: Dp) {
    // The first sync's card in the toast's place.
    FirstSyncHost(state, modifier.navigationBarsPadding().padding(bottom = above))
    AnimatedContent(
        targetState = state.toast,
        modifier = modifier.navigationBarsPadding().padding(bottom = above),
        transitionSpec = { (slideInVertically { it } + fadeIn(tween(250))) togetherWith (slideOutVertically { it } + fadeOut(tween(200))) },
        contentKey = { it?.id },
        label = "toast",
    ) { toast ->
        if (toast != null) ToastHost(toast = toast, onUndo = { model.undoToast() }, onCancel = { model.cancelToast() })
    }
}

/** A bar at a side's foot that slides up into view and back down out of it (the tab bar, the selection's actions). */
@Composable
private fun SlidingBar(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically { it * 2 } + fadeIn(),
        exit = slideOutVertically { it * 2 } + fadeOut(),
    ) { content() }
}

/** The thread alone's text width (Figma: 03 · Thread · Open, Content 560). */
private val ReadingWidth = 560.dp

/** The account a listed row is in: its own in a merged list, else the listing's. */
private fun ThreadRow.accountOf(listing: String?): String = accountId ?: listing.orEmpty()
