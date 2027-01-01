package com.riangle.nimbra.app

import com.riangle.nimbra.model.showedRequestedList
import com.riangle.nimbra.model.showsMailboxList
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.riangle.nimbra.R
import com.riangle.nimbra.app.keyboard.LocalMailKeys
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.TabBar
import com.riangle.nimbra.design.TabBarItem
import com.riangle.nimbra.design.TabBarMeasures
import com.riangle.nimbra.features.gatekeeper.GatekeeperScreen
import com.riangle.nimbra.features.inbox.InboxScreen
import com.riangle.nimbra.features.inbox.threadSwipes
import com.riangle.nimbra.features.labels.LabelEditing
import com.riangle.nimbra.features.mailboxes.EmptyBinDialogs
import com.riangle.nimbra.features.mailboxes.MailboxListScreen
import com.riangle.nimbra.features.mailboxes.MailboxesActions
import com.riangle.nimbra.features.mailboxes.MailboxesScreen
import com.riangle.nimbra.features.scheduled.ScheduledScreen
import com.riangle.nimbra.features.search.SearchScreen
import com.riangle.nimbra.features.selection.SelectionActionBar
import com.riangle.nimbra.features.selection.SelectionActionBarHeight
import com.riangle.nimbra.features.spaces.SpacesBar
import com.riangle.nimbra.features.spaces.foldsSpaces
import com.riangle.nimbra.features.spaces.rememberSpacesBarState
import com.riangle.nimbra.features.templates.TemplatesScreen
import com.riangle.nimbra.features.thread.ThreadScreen
import com.riangle.nimbra.model.closeSenderGroup
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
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
import com.riangle.nimbra.model.markAllRead
import com.riangle.nimbra.model.moveListedAccount
import com.riangle.nimbra.model.notifiedThreadShown
import com.riangle.nimbra.model.openDraft
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.refreshCountingNew
import com.riangle.nimbra.model.refreshInboxCountingNew
import com.riangle.nimbra.model.refreshMailboxesShown
import com.riangle.nimbra.model.routeId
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
import kotlinx.serialization.Serializable

// Each tab keeps its own stack (a graph of its own, saved and restored as the tab changes).
@Serializable private data object InboxTab
@Serializable private data object InboxRoute
@Serializable private data class InboxThreadRoute(val accountId: String, val threadId: String)
@Serializable private data object InboxSearchRoute
/** Gatekeeper's list, of an account or (null) of every one of the Space, and a mail opened from it. */
@Serializable private data class GatekeeperRoute(val accountId: String?)
@Serializable private data class GatekeeperThreadRoute(val accountId: String, val threadId: String, val listed: String?)
@Serializable private data object MailboxesTab
@Serializable private data object MailboxesRoute
@Serializable private data class MailboxRoute(val accountId: String, val mailbox: String)
/** Scheduled, of an account or (null) of every one of the Space. */
@Serializable private data class ScheduledRoute(val accountId: String?)
/** The templates, from Mailboxes. */
@Serializable private data object TemplatesRoute
@Serializable private data class MailboxThreadRoute(val accountId: String, val threadId: String)
@Serializable private data object MailboxesSearchRoute
@Serializable private data class MailboxesGatekeeperRoute(val accountId: String?)
@Serializable private data class MailboxesGatekeeperThreadRoute(val accountId: String, val threadId: String, val listed: String?)

/**
 * Inbox and Mailboxes in the floating tab bar, and Compose beside it (iOS: MainTabView).
 * Each tab keeps its own stack; the open tab tapped again goes back to its first page, or up
 * to its top. The bar slides away under a thread or Search and back as they close. With Spaces
 * it folds between the tabs and the Spaces ([SpacesBar]).
 */
@Composable
fun MainTabs(model: AppModel, state: AppState) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val tab = if (destination?.hierarchy?.any { it.hasRoute(MailboxesTab::class) } == true) AppTab.Mailboxes else AppTab.Inbox
    val reselections = remember { mutableStateMapOf<AppTab, Int>() }
    // Selecting in the list shown: the selection's actions take the tab bar's place.
    val shownList = when {
        destination?.hasRoute(InboxRoute::class) == true -> state.inboxKey
        destination?.hasRoute(MailboxRoute::class) == true -> entry?.toRoute<MailboxRoute>()?.let { route ->
            mailboxOf(route.mailbox)?.let { ListingKey(route.accountId, it) }
        }
        else -> null
    }
    val selecting = state.isSelecting(shownList)
    val showsBar = (destination == null || !destination.coversTabBar()) && !selecting
    val bottomInset = TabBarMeasures.height + TabBarMeasures.bottomGap + 16.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // The Spaces, beside the tabs; folded whenever the bar goes.
    val spacesBar = rememberSpacesBarState()
    LaunchedEffect(showsBar) { if (!showsBar) spacesBar.fold() }

    // The phone's Inbox is every account's, as the iPhone's is.
    LaunchedEffect(Unit) { model.setInboxMergesAccounts(true) }
    val swipes = threadSwipes(model, state)
    // The keyboard's Search (Ctrl+F) opens the open tab's.
    val keys = LocalMailKeys.current
    SideEffect {
        keys?.search = { nav.navigate(if (tab == AppTab.Inbox) InboxSearchRoute else MailboxesSearchRoute) }
        keys?.isSearching = destination?.isSearch() == true
    }
    DisposableEffect(keys) { onDispose { keys?.search = null } }
    // Find related: the open tab's Search with its search, back on its list of results when a
    // thread was opened from it, else over the thread it came from.
    LaunchedEffect(state.search.request) {
        if (state.search.request == null) return@LaunchedEffect
        val search: Any = if (tab == AppTab.Inbox) InboxSearchRoute else MailboxesSearchRoute
        if (!nav.popBackStack(search, inclusive = false)) nav.navigate(search)
    }
    // Back on a list, Search is closed: a Find related search's account gives way to the one shown.
    LaunchedEffect(destination) {
        if (destination != null && !destination.isSearch() && !destination.isThread()) model.endRelatedSearch()
    }
    // Another Space shown: a mailbox left open in the one before is not its own, so Mailboxes is
    // back on its first page, in front or kept behind the Inbox (iOS: MainTabView). Before the
    // accounts are read there is no Space to tell; one shown while the tabs were away counts.
    // Before the notified thread below, whose Space is shown first.
    var spaceSeen by rememberSaveable { mutableStateOf("") }
    var spaceChanges by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.activeSpace, state.allAccounts.isEmpty()) {
        if (state.allAccounts.isEmpty() || state.activeSpace == spaceSeen) return@LaunchedEffect
        val isAnother = spaceSeen.isNotEmpty()
        spaceSeen = state.activeSpace
        if (isAnother) {
            nav.emptyMailboxes()
            // Who waits in the Space before is not this one's.
            nav.popBackStack<GatekeeperRoute>(inclusive = true)
            spaceChanges++
        }
    }
    // The Mailboxes tab's list, a thread over it or not; its first page lists none.
    LaunchedEffect(destination) {
        when {
            destination?.hasRoute(MailboxRoute::class) == true -> model.showsMailboxList(shownList)
            destination?.hasRoute(MailboxesRoute::class) == true -> model.showsMailboxList(null)
        }
    }
    // Show all under the Starred section: that mailbox on the Mailboxes tab, over its first page.
    LaunchedEffect(state.requestedList) {
        val key = state.requestedList ?: return@LaunchedEffect
        if (tab != AppTab.Mailboxes) select(nav, AppTab.Mailboxes, tab, reselections)
        nav.popBackStack(MailboxesRoute, inclusive = false)
        nav.navigate(MailboxRoute(key.accountId, key.mailbox.routeId))
        model.showedRequestedList()
    }
    // A tapped notification's thread opens in the Inbox, as a tap on its row does.
    LaunchedEffect(state.notifications.notifiedThread) {
        val notified = state.notifications.notifiedThread ?: return@LaunchedEffect
        if (tab != AppTab.Inbox) select(nav, AppTab.Inbox, tab, reselections)
        nav.popBackStack(InboxRoute, inclusive = false)
        // Back from it goes to the inbox, not to a group left open.
        model.state.value.openGroup?.let { model.closeSenderGroup(it.key) }
        nav.navigate(InboxThreadRoute(notified.accountId, notified.threadId))
        model.notifiedThreadShown()
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = InboxTab, modifier = Modifier.foldsSpaces(spacesBar)) {
            navigation<InboxTab>(startDestination = InboxRoute) {
                composable<InboxRoute> {
                    InboxScreen(
                        state = state,
                        bottomInset = bottomInset,
                        reselections = reselections[AppTab.Inbox] ?: 0,
                        onShowInbox = { model.showInboxOf(it) },
                        onSearch = { nav.navigate(InboxSearchRoute) },
                        onFilter = { model.setInboxFilter(it) },
                        onSplit = { model.selectSplit(it) },
                        onRefresh = { model.refreshInboxCountingNew() },
                        onLoadMore = { model.loadMoreInbox() },
                        onOpen = { row -> nav.navigate(InboxThreadRoute(row.accountOf(state.inboxKey), row.id)) },
                        onMarkAllRead = { model.markAllRead(ListChoice.Inbox) },
                        onAddAccount = { model.addAccount(AddAccountStart.Providers) },
                        onSettings = { model.openSettings() },
                        // At its top once another Space is shown, also when it was changed on Mailboxes.
                        list = key(spaceChanges) { rememberLazyListState() },
                        swipes = swipes,
                        onGatekeeper = { nav.navigate(GatekeeperRoute(it)) },
                    )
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
                composable<InboxThreadRoute> { back ->
                    val route = back.toRoute<InboxThreadRoute>()
                    ThreadScreen(model, state, ThreadKey(route.accountId, route.threadId)) { nav.popBackStack() }
                }
                composable<InboxSearchRoute> {
                    SearchScreen(model, state, everyAccount = state.isInboxMerged, onOpen = { nav.navigate(InboxThreadRoute(it.accountId, it.threadId)) }, onBack = { nav.popBackStack() })
                }
            }
            navigation<MailboxesTab>(startDestination = MailboxesRoute) {
                composable<MailboxesRoute> {
                    MailboxesScreen(
                        state = state,
                        bottomInset = bottomInset,
                        reselections = reselections[AppTab.Mailboxes] ?: 0,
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
                            open = { key -> nav.navigate(MailboxRoute(key.accountId, key.mailbox.routeId)) },
                            openScheduled = { nav.navigate(ScheduledRoute(it)) },
                            openTemplates = { nav.navigate(TemplatesRoute) },
                            moveAccount = { from, to -> model.moveListedAccount(from, to) },
                            setAppearance = { model.setAppearance(it) },
                            addAccount = { model.addAccount(AddAccountStart.Providers) },
                            settings = { model.openSettings() },
                            editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                            switchSpaceBy = { model.switchSpaceBy(it) },
                            moveHere = { id -> state.shownSpace?.let { model.setAccountSpace(id, it.id) } },
                        ),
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
                                nav.navigate(MailboxThreadRoute(row.accountOf(key), row.id))
                            }
                        },
                        onSearch = { nav.navigate(MailboxesSearchRoute) },
                        onBack = { nav.popBackStack() },
                        onMarkAllRead = { model.markAllRead(ListChoice.Listing(key)) },
                        editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                        emptyBin = { emptying, done -> EmptyBinDialogs(model, state, emptying, done) },
                        swipes = swipes,
                        onGatekeeper = { nav.navigate(MailboxesGatekeeperRoute(it)) },
                    )
                }
                composable<MailboxesGatekeeperRoute> { back ->
                    val listed = back.toRoute<MailboxesGatekeeperRoute>().accountId
                    GatekeeperScreen(
                        model, state, listed, bottomInset,
                        onOpen = { nav.navigate(MailboxesGatekeeperThreadRoute(it.accountId, it.threadId, listed)) },
                        onBack = { nav.popBackStack<MailboxesGatekeeperRoute>(inclusive = true) },
                    )
                }
                composable<MailboxesGatekeeperThreadRoute> { back ->
                    val route = back.toRoute<MailboxesGatekeeperThreadRoute>()
                    ThreadScreen(
                        model, state, ThreadKey(route.accountId, route.threadId),
                        // Answered: back to the others, or to the inbox after the last.
                        onAnswer = { accept ->
                            model.answerSender(ThreadKey(route.accountId, route.threadId), accept)
                            if (model.state.value.waiting(route.listed).isEmpty()) nav.popBackStack<MailboxesGatekeeperRoute>(inclusive = true)
                            else nav.popBackStack<MailboxesGatekeeperRoute>(inclusive = false)
                        },
                    ) { nav.popBackStack(route, inclusive = true) }
                }
                composable<ScheduledRoute> { back ->
                    ScheduledScreen(
                        model = model,
                        state = state,
                        accountId = back.toRoute<ScheduledRoute>().accountId,
                        bottomInset = bottomInset,
                        onSearch = { nav.navigate(MailboxesSearchRoute) },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable<TemplatesRoute> {
                    TemplatesScreen(model, state, bottomInset) { nav.popBackStack<TemplatesRoute>(inclusive = true) }
                }
                composable<MailboxThreadRoute> { back ->
                    val route = back.toRoute<MailboxThreadRoute>()
                    ThreadScreen(model, state, ThreadKey(route.accountId, route.threadId)) { nav.popBackStack() }
                }
                composable<MailboxesSearchRoute> {
                    SearchScreen(model, state, everyAccount = state.showsEveryAccount, onOpen = { nav.navigate(MailboxThreadRoute(it.accountId, it.threadId)) }, onBack = { nav.popBackStack() })
                }
            }
        }

        AnimatedVisibility(
            visible = showsBar,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 1f, stiffness = 400f)) { it * 2 } + fadeIn(tween(250)),
            exit = slideOutVertically(tween(350)) { it * 2 } + fadeOut(tween(250)),
        ) {
            val tabs = AppTab.entries.map { TabBarItem(it.icon, stringResource(it.title)) }
            val onSelect: (Int) -> Unit = { index ->
                // The open tab tapped again goes back to its top: out of an open group too.
                if (index == tab.ordinal) model.state.value.openGroup?.let { model.closeSenderGroup(it.key) }
                select(nav, AppTab.entries[index], tab, reselections)
            }
            val place = Modifier.navigationBarsPadding().padding(bottom = TabBarMeasures.bottomGap)
            // Without Spaces (the first is made in Settings) the bar is the tabs and Compose alone.
            if (state.spaces.isEmpty()) {
                TabBar(
                    items = tabs,
                    selected = tab.ordinal,
                    onSelect = onSelect,
                    composeLabel = stringResource(R.string.compose),
                    onCompose = { model.startCompose() },
                    modifier = place,
                )
            } else {
                SpacesBar(
                    model = model,
                    state = state,
                    bar = spacesBar,
                    tabs = tabs,
                    selectedTab = tab.ordinal,
                    onSelectTab = onSelect,
                    compose = TabBarItem(NimbraIcon.Compose, stringResource(R.string.compose)),
                    onCompose = { model.startCompose() },
                    modifier = place,
                )
            }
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

        // The toast (Undo) over the tab bar, or over a thread's or a selection's action bar where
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
}

/**
 * Another tab: its stack as it was left. The open one: back to its first page, or (already
 * there) up to its top.
 */
private fun select(nav: NavHostController, chosen: AppTab, open: AppTab, reselections: MutableMap<AppTab, Int>) {
    if (chosen == open) {
        val root: Any = if (chosen == AppTab.Inbox) InboxRoute else MailboxesRoute
        if (!nav.popBackStack(root, inclusive = false)) {
            reselections[chosen] = (reselections[chosen] ?: 0) + 1
        }
        return
    }
    val graph: Any = if (chosen == AppTab.Inbox) InboxTab else MailboxesTab
    nav.navigate(graph) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Mailboxes back on its first page, whichever tab is open: the Inbox's own stack stays as it is. */
private fun NavHostController.emptyMailboxes() {
    if (currentDestination?.hierarchy?.any { it.hasRoute(MailboxesTab::class) } == true) {
        popBackStack(MailboxesRoute, inclusive = false)
    } else {
        clearBackStack(MailboxesTab)
    }
}

/** The toast's gap above the tab bar (or the screen's foot), as iOS floats it. */
private val ToastGap = 21.dp

/** A thread, whose action bar takes the tab bar's place. */
private fun NavDestination.isThread(): Boolean = hasRoute(InboxThreadRoute::class) || hasRoute(MailboxThreadRoute::class) ||
        hasRoute(GatekeeperThreadRoute::class) || hasRoute(MailboxesGatekeeperThreadRoute::class)

/** Search, in either tab. */
private fun NavDestination.isSearch(): Boolean = hasRoute(InboxSearchRoute::class) || hasRoute(MailboxesSearchRoute::class)

/** A thread or Search: the tab bar slides away under them. */
private fun NavDestination.coversTabBar(): Boolean =
    isThread() || isSearch()

/** The account a listed row is in: its own in a merged list, else the listing's. */
private fun ThreadRow.accountOf(key: ListingKey?): String = accountId ?: key?.accountId.orEmpty()
