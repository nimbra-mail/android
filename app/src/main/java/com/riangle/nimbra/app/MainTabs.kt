package com.riangle.nimbra.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.riangle.nimbra.app.keyboard.LocalMailKeys
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.TabBarItem
import com.riangle.nimbra.design.TabBarMeasures
import com.riangle.nimbra.features.gatekeeper.GatekeeperScreen
import com.riangle.nimbra.features.inbox.InboxScreen
import com.riangle.nimbra.features.inbox.PhoneLeading
import com.riangle.nimbra.features.inbox.threadSwipes
import com.riangle.nimbra.features.labels.LabelEditing
import com.riangle.nimbra.features.mailboxes.EmptyBinDialogs
import com.riangle.nimbra.features.mailboxes.FolderSheet
import com.riangle.nimbra.features.mailboxes.MailboxListScreen
import com.riangle.nimbra.features.mailboxes.folderIcon
import com.riangle.nimbra.features.mailboxes.folderName
import com.riangle.nimbra.features.scheduled.ScheduledScreen
import com.riangle.nimbra.features.search.SearchScreen
import com.riangle.nimbra.features.selection.SelectionActionBar
import com.riangle.nimbra.features.selection.SelectionActionBarHeight
import com.riangle.nimbra.features.spaces.EmptySpaceView
import com.riangle.nimbra.features.spaces.SpacesBar
import com.riangle.nimbra.features.spaces.foldsSpaces
import com.riangle.nimbra.features.spaces.rememberSpacesBarState
import com.riangle.nimbra.features.templates.TemplatesScreen
import com.riangle.nimbra.features.thread.ThreadScreen
import com.riangle.nimbra.model.closeSenderGroup
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.addAccount
import com.riangle.nimbra.model.answerSender
import com.riangle.nimbra.model.cancelToast
import com.riangle.nimbra.model.endRelatedSearch
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.loadMoreInbox
import com.riangle.nimbra.model.loadMoreMailbox
import com.riangle.nimbra.model.mailboxOf
import com.riangle.nimbra.model.followed
import com.riangle.nimbra.model.isGone
import com.riangle.nimbra.model.markAllRead
import com.riangle.nimbra.model.notifiedThreadShown
import com.riangle.nimbra.model.openDraft
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.refreshCountingNew
import com.riangle.nimbra.model.refreshInboxCountingNew
import com.riangle.nimbra.model.routeId
import com.riangle.nimbra.model.selectSplit
import com.riangle.nimbra.model.setAccountSpace
import com.riangle.nimbra.model.setInboxFilter
import com.riangle.nimbra.model.setInboxFollowsMailboxes
import com.riangle.nimbra.model.showEveryAccountsMailboxes
import com.riangle.nimbra.model.showListing
import com.riangle.nimbra.model.showMailboxes
import com.riangle.nimbra.model.startCompose
import com.riangle.nimbra.model.undoToast
import com.riangle.nimbra.model.waiting
import kotlinx.serialization.Serializable

// The folder open is over the inbox, the first page, and what it opens over it.
@Serializable private data object InboxRoute
@Serializable private data class MailboxRoute(val accountId: String, val mailbox: String)
/** Scheduled, of an account or (null) of every one of the Space. */
@Serializable private data class ScheduledRoute(val accountId: String?)
@Serializable private data object TemplatesRoute
@Serializable private data class ThreadRoute(val accountId: String, val threadId: String)
@Serializable private data object SearchRoute
/** Gatekeeper's list, of an account or (null) of every one of the Space, and a mail opened from it. */
@Serializable private data class GatekeeperRoute(val accountId: String?)
@Serializable private data class GatekeeperThreadRoute(val accountId: String, val threadId: String, val listed: String?)

/**
 * The phone's pages (iOS: MainTabView): the inbox, or the folder picked from the bar's button
 * ([FolderSheet]), one at a time. Back from a folder is the inbox, and from the inbox leaves
 * the app. Another account or Space keeps the folder open, as it has it. The bar ([SpacesBar])
 * slides away under a thread or Search and back as they close.
 */
@Composable
fun MainTabs(model: AppModel, state: AppState) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    // The folder open, or the one under the thread, Search or Gatekeeper shown.
    val folder = remember(entry) { nav.folder() }
    var reselections by rememberSaveable { mutableIntStateOf(0) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var labelEdit by remember { mutableStateOf<LabelEdit?>(null) }
    // Selecting in the list shown: the selection's actions take the bar's place.
    val shownList = when {
        destination?.hasRoute(InboxRoute::class) == true -> state.inboxKey
        destination?.hasRoute(MailboxRoute::class) == true -> (folder as? ListChoice.Listing)?.key
        else -> null
    }
    val selecting = state.isSelecting(shownList)
    val showsBar = (destination == null || !destination.coversBar()) && !selecting
    val bottomInset = TabBarMeasures.height + TabBarMeasures.bottomGap + 16.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // The Spaces, beside the folder's button; folded whenever the bar goes.
    val spacesBar = rememberSpacesBarState()
    LaunchedEffect(showsBar) { if (!showsBar) spacesBar.fold() }

    // The bar's round button chooses the account of every folder, every one's to begin with.
    LaunchedEffect(Unit) { model.setInboxFollowsMailboxes(true) }
    val swipes = threadSwipes(model, state)
    // The keyboard's Search (Ctrl+F).
    val keys = LocalMailKeys.current
    SideEffect {
        keys?.search = { nav.navigate(SearchRoute) { launchSingleTop = true } }
        keys?.isSearching = destination?.isSearch() == true
    }
    DisposableEffect(keys) { onDispose { keys?.search = null } }
    // Find related: Search with its search, back on its list of results when a thread was
    // opened from it, else over the thread it came from.
    LaunchedEffect(state.search.request) {
        if (state.search.request == null) return@LaunchedEffect
        if (!nav.popBackStack(SearchRoute, inclusive = false)) nav.navigate(SearchRoute)
    }
    // Back on a list, Search is closed: a Find related search's account gives way to the one shown.
    LaunchedEffect(destination) {
        if (destination != null && !destination.isSearch() && !destination.isThread()) model.endRelatedSearch()
    }
    // Another account or Space shown: the same folder, as it has it, or the inbox. Before the
    // accounts are read there is none to tell; one shown while the pages were away counts.
    // Before the notified thread below, whose Space is shown first.
    var ownerSeen by rememberSaveable { mutableStateOf("") }
    var ownerChanges by rememberSaveable { mutableIntStateOf(0) }
    val owner = "${state.activeSpace}/${if (state.showsEveryAccount) "" else state.accountId}"
    LaunchedEffect(owner, state.allAccounts.isEmpty()) {
        if (state.allAccounts.isEmpty() || owner == ownerSeen) return@LaunchedEffect
        val isAnother = ownerSeen.isNotEmpty()
        ownerSeen = owner
        if (!isAnother) return@LaunchedEffect
        // Who waits for the account before is not this one's.
        nav.popBackStack<GatekeeperRoute>(inclusive = true)
        ownerChanges++
        val now = model.state.value.followed(folder)
        if (now != folder) nav.show(now)
    }
    // The label shown was deleted, here or on another device.
    LaunchedEffect(state.isGone(folder)) { if (state.isGone(folder)) nav.show(ListChoice.Inbox) }
    // A tapped notification's thread opens over the inbox, as a tap on its row does.
    LaunchedEffect(state.notifications.notifiedThread) {
        val notified = state.notifications.notifiedThread ?: return@LaunchedEffect
        nav.show(ListChoice.Inbox)
        // Back from it goes to the inbox, not to a group left open.
        model.state.value.openGroup?.let { model.closeSenderGroup(it.key) }
        nav.navigate(ThreadRoute(notified.accountId, notified.threadId))
        model.notifiedThreadShown()
    }
    val openFolder: (ListChoice) -> Unit = { list ->
        // The inbox picked while it shows goes back to its top: out of an open group too.
        model.state.value.openGroup?.let { model.closeSenderGroup(it.key) }
        if (list == ListChoice.Inbox && destination?.hasRoute(InboxRoute::class) == true) reselections++ else nav.show(list)
    }
    val addAccount = { model.addAccount(AddAccountStart.Providers) }
    val leading: @Composable () -> Unit = { PhoneLeading(state, addAccount) { model.openSettings() } }
    val folderTitle = folderName(state, folder)

    Box(Modifier.fillMaxSize()) {
        NavHost(
            nav,
            startDestination = InboxRoute,
            // The title says whose mail it is; TalkBack hears the folder as it opens.
            modifier = Modifier.foldsSpaces(spacesBar).semantics { if (showsBar) paneTitle = folderTitle },
        ) {
            composable<InboxRoute> {
                InboxScreen(
                    state = state,
                    bottomInset = bottomInset,
                    reselections = reselections,
                    onShowInbox = {},
                    onSearch = null,
                    onFilter = { model.setInboxFilter(it) },
                    onSplit = { model.selectSplit(it) },
                    onRefresh = { model.refreshInboxCountingNew() },
                    onLoadMore = { model.loadMoreInbox() },
                    onOpen = { row -> nav.navigate(ThreadRoute(row.accountOf(state.inboxKey), row.id)) },
                    onMarkAllRead = { model.markAllRead(ListChoice.Inbox) },
                    onAddAccount = addAccount,
                    onSettings = { model.openSettings() },
                    // At its top once another account or Space is shown, also when it was changed in a folder.
                    list = key(ownerChanges) { rememberLazyListState() },
                    swipes = swipes,
                    onGatekeeper = { nav.navigate(GatekeeperRoute(it)) },
                    emptySpace = { space ->
                        EmptySpaceView(state, space, addAccount, onMoveHere = { model.setAccountSpace(it, space.id) }, Modifier.padding(horizontal = 16.dp))
                    },
                )
            }
            composable<MailboxRoute> { back ->
                val route = back.toRoute<MailboxRoute>()
                val mailbox = mailboxOf(route.mailbox) ?: return@composable
                val key = ListingKey(route.accountId, mailbox)
                MailboxListScreen(
                    state = state,
                    key = key,
                    bottomInset = bottomInset,
                    onShow = { model.showListing(key) },
                    onRefresh = { model.refreshCountingNew(key) },
                    onLoadMore = { model.loadMoreMailbox(key) },
                    onOpen = { row ->
                        // A draft opens in the composer (Compose's `openDraft`).
                        if (key.mailbox == Mailbox.Drafts) {
                            model.openDraft(ThreadKey(row.accountOf(key), row.id))
                        } else {
                            nav.navigate(ThreadRoute(row.accountOf(key), row.id))
                        }
                    },
                    onSearch = { nav.navigate(SearchRoute) },
                    onBack = { nav.popBackStack(InboxRoute, inclusive = false) },
                    phoneLeading = leading,
                    onMarkAllRead = { model.markAllRead(ListChoice.Listing(key)) },
                    editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                    emptyBin = { emptying, done -> EmptyBinDialogs(model, state, emptying, done) },
                    swipes = swipes,
                )
            }
            composable<ScheduledRoute> { back ->
                ScheduledScreen(
                    model = model,
                    state = state,
                    accountId = back.toRoute<ScheduledRoute>().accountId,
                    bottomInset = bottomInset,
                    onSearch = null,
                    onBack = { nav.popBackStack(InboxRoute, inclusive = false) },
                    phoneLeading = leading,
                )
            }
            composable<TemplatesRoute> {
                TemplatesScreen(model, state, bottomInset, onBack = { nav.popBackStack(InboxRoute, inclusive = false) }, phoneLeading = leading)
            }
            composable<GatekeeperRoute> { back ->
                val listed = back.toRoute<GatekeeperRoute>().accountId
                GatekeeperScreen(
                    model, state, listed, bottomInset,
                    onOpen = { nav.navigate(GatekeeperThreadRoute(it.accountId, it.threadId, listed)) },
                    onBack = { nav.popBackStack<GatekeeperRoute>(inclusive = true) },
                )
            }
            composable<GatekeeperThreadRoute> { back ->
                val route = back.toRoute<GatekeeperThreadRoute>()
                ThreadScreen(
                    model, state, ThreadKey(route.accountId, route.threadId),
                    // Answered: back to the others, or to the inbox after the last.
                    onAnswer = { accept ->
                        model.answerSender(ThreadKey(route.accountId, route.threadId), accept)
                        if (model.state.value.waiting(route.listed).isEmpty()) nav.popBackStack<GatekeeperRoute>(inclusive = true)
                        else nav.popBackStack<GatekeeperRoute>(inclusive = false)
                    },
                ) { nav.popBackStack(route, inclusive = true) }
            }
            composable<ThreadRoute> { back ->
                val route = back.toRoute<ThreadRoute>()
                ThreadScreen(model, state, ThreadKey(route.accountId, route.threadId)) { nav.popBackStack() }
            }
            composable<SearchRoute> {
                SearchScreen(model, state, everyAccount = state.isInboxMerged, onOpen = { nav.navigate(ThreadRoute(it.accountId, it.threadId)) }, onBack = { nav.popBackStack() })
            }
        }

        AnimatedVisibility(
            visible = showsBar,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 1f, stiffness = 400f)) { it * 2 } + fadeIn(tween(250)),
            exit = slideOutVertically(tween(350)) { it * 2 } + fadeOut(tween(250)),
        ) {
            SpacesBar(
                model = model,
                state = state,
                bar = spacesBar,
                folder = TabBarItem(folderIcon(folder), folderTitle),
                onFolder = { choosing = true },
                onSearch = { nav.navigate(SearchRoute) { launchSingleTop = true } },
                onCompose = { model.startCompose() },
                modifier = Modifier.navigationBarsPadding().padding(bottom = TabBarMeasures.bottomGap),
            )
        }

        AnimatedVisibility(
            visible = selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 1f, stiffness = 400f)) { it * 2 } + fadeIn(tween(250)),
            exit = slideOutVertically(tween(350)) { it * 2 } + fadeOut(tween(250)),
        ) {
            SelectionActionBar(
                state = state,
                selecting = swipes.selecting,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = TabBarMeasures.bottomGap + (TabBarMeasures.height - SelectionActionBarHeight) / 2),
            )
        }

        // The toast (Undo) over the bar, or over a thread's or a selection's action bar where
        // it took the bar's place; over the screen's foot where there is neither (Search).
        val overBar = showsBar || selecting || destination?.isThread() == true
        val noticeBottom = if (overBar) TabBarMeasures.bottomGap + TabBarMeasures.height + 12.dp else ToastGap
        // The first sync's card where the toast floats, giving it the place while it shows.
        FirstSyncHost(state, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = noticeBottom))
        AnimatedContent(
            targetState = state.toast,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = noticeBottom),
            transitionSpec = {
                (slideInVertically { it } + fadeIn(tween(250))) togetherWith (slideOutVertically { it } + fadeOut(tween(200)))
            },
            contentKey = { it?.id },
            label = "toast",
        ) { toast ->
            if (toast != null) ToastHost(toast = toast, onUndo = { model.undoToast() }, onCancel = { model.cancelToast() })
        }
    }
    if (choosing) {
        FolderSheet(
            state = state,
            current = folder,
            onShow = { every -> if (every) model.showEveryAccountsMailboxes() else state.accountId?.let { model.showMailboxes(it) } },
            onOpen = openFolder,
            onEditLabel = { labelEdit = it },
            onDismiss = { choosing = false },
        )
    }
    LabelEditing(model, state, labelEdit) { labelEdit = null }
}

/** The toast's gap above the bar (or the screen's foot), as iOS floats it. */
private val ToastGap = 21.dp

/** A folder in place of the one open: over the inbox, which is the first page. */
private fun NavHostController.show(list: ListChoice) {
    val route: Any = when (list) {
        ListChoice.Inbox, is ListChoice.Gatekeeper -> {
            popBackStack(InboxRoute, inclusive = false)
            return
        }
        is ListChoice.Listing -> MailboxRoute(list.key.accountId, list.key.mailbox.routeId)
        is ListChoice.Scheduled -> ScheduledRoute(list.accountId)
        ListChoice.Templates -> TemplatesRoute
    }
    navigate(route) { popUpTo(InboxRoute) }
}

/** The folder open, whatever is over it. */
private fun NavHostController.folder(): ListChoice =
    currentBackStack.value.asReversed().firstNotNullOfOrNull { entry ->
        when {
            entry.destination.hasRoute(MailboxRoute::class) -> entry.toRoute<MailboxRoute>().let { route ->
                mailboxOf(route.mailbox)?.let { ListChoice.Listing(ListingKey(route.accountId, it)) }
            }
            entry.destination.hasRoute(ScheduledRoute::class) -> ListChoice.Scheduled(entry.toRoute<ScheduledRoute>().accountId)
            entry.destination.hasRoute(TemplatesRoute::class) -> ListChoice.Templates
            else -> null
        }
    } ?: ListChoice.Inbox

/** A thread, whose action bar takes the bar's place. */
private fun NavDestination.isThread(): Boolean = hasRoute(ThreadRoute::class) || hasRoute(GatekeeperThreadRoute::class)

private fun NavDestination.isSearch(): Boolean = hasRoute(SearchRoute::class)

/** A thread or Search: the bar slides away under them. */
private fun NavDestination.coversBar(): Boolean = isThread() || isSearch()

/** The account a listed row is in: its own in a merged list, else the listing's. */
private fun ThreadRow.accountOf(key: ListingKey?): String = accountId ?: key?.accountId.orEmpty()
