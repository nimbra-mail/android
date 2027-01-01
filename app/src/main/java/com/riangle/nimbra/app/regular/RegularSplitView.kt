package com.riangle.nimbra.app.regular

import com.riangle.nimbra.model.showedRequestedList
import com.riangle.nimbra.model.showsMailboxList
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.app.FirstSyncHost
import com.riangle.nimbra.app.ToastHost
import com.riangle.nimbra.app.WindowShape
import com.riangle.nimbra.app.keyboard.LocalMailKeys
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.features.inbox.threadSwipes
import com.riangle.nimbra.features.inboxzero.InboxZeroView
import com.riangle.nimbra.features.labels.LabelEditing
import com.riangle.nimbra.features.search.SearchScreen
import com.riangle.nimbra.features.selection.SelectionActionBarHeight
import com.riangle.nimbra.features.thread.ThreadScreen
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.answerSender
import com.riangle.nimbra.model.cancelToast
import com.riangle.nimbra.model.closeSenderGroup
import com.riangle.nimbra.model.endRelatedSearch
import com.riangle.nimbra.model.hasLeft
import com.riangle.nimbra.model.isInboxZero
import com.riangle.nimbra.model.isOlder
import com.riangle.nimbra.model.notifiedThreadShown
import com.riangle.nimbra.model.refreshMailbox
import com.riangle.nimbra.model.selectionBeside
import com.riangle.nimbra.model.setInboxMergesAccounts
import com.riangle.nimbra.model.threadKeys
import com.riangle.nimbra.model.undoToast
import com.riangle.nimbra.model.waiting

/**
 * The tablet's layout (the regular width, `AppLayout.Regular`; iOS: RegularSplitView): the
 * floating sidebar, the list and the thread (02 · Inbox), each column with its own bar.
 *
 * - Landscape opens with the sidebar where the thread keeps room beside it
 *   ([RegularColumnWidths]); hiding it leaves the list and a wider thread (06 · Sidebar hidden).
 * - Portrait, and a landscape window too narrow for it (a foldable's open screen), opens
 *   without it; Show sidebar floats it over the list and the thread, over a scrim (06 ·
 *   Sidebar shown · Portrait).
 * - In landscape, the thread's sidebar button (before Done) hides the sidebar and the list,
 *   and the thread fills the screen on its own (03 · Thread), with Back to Inbox; so does a
 *   notification.
 * - Inbox zero (07) has no thread column: the list's bar spans the screen and the sky spreads
 *   behind the sidebar.
 *
 * Search opens over the whole screen, its threads over it. [onSettings] opens Settings from
 * the sidebar's foot.
 */
@Composable
fun RegularSplitView(model: AppModel, state: AppState, window: WindowShape, onSettings: (() -> Unit)? = null) {
    val colors = NimbraTheme.colors
    val isLandscape = window.width > window.height
    // The width inside the system bars (a display cutout or a side navigation bar), as iOS
    // measures it inside the safe area.
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val bars = WindowInsets.safeDrawing
    val insets = with(density) { (bars.getLeft(density, direction) + bars.getRight(density, direction)).toDp().value }
    val widths = RegularColumnWidths(available = window.width - insets, isLandscape = isLandscape)
    val canDockSidebar = widths.canDockSidebar
    // Opens with the sidebar where it docks, without it elsewhere; turning the tablet across
    // that line starts over.
    var showsSidebar by remember(canDockSidebar) { mutableStateOf(canDockSidebar) }
    var floatsSidebar by remember(canDockSidebar) { mutableStateOf(false) }
    // All inboxes, if it was picked (Mailboxes, or the sidebar last run).
    var list by remember {
        mutableStateOf<ListChoice>(if (state.showsEveryAccount) ListChoice.Listing(ListingKey.allInboxes) else ListChoice.Inbox)
    }
    var selection by remember { mutableStateOf<ThreadKey?>(null) }
    var isThreadFullScreen by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchThread by remember { mutableStateOf<ThreadKey?>(null) }
    var labelEdit by remember { mutableStateOf<LabelEdit?>(null) }
    val swipes = threadSwipes(model, state)
    val keys = LocalMailKeys.current

    // The tablet's Inbox is the account's; All inboxes is its own in the sidebar.
    LaunchedEffect(Unit) { model.setInboxMergesAccounts(false) }
    // A Space opened: its All inboxes or its account's Inbox, nothing of the last one's beside.
    LaunchedEffect(state.spaceLandings) {
        if (state.spaceLandings == 0) return@LaunchedEffect
        list = if (state.showsEveryAccount) ListChoice.Listing(ListingKey.allInboxes) else ListChoice.Inbox
        selection = null
    }

    fun setSidebar(shown: Boolean) {
        if (canDockSidebar) showsSidebar = shown else floatsSidebar = shown
    }
    fun setFullScreen(fullScreen: Boolean) {
        isThreadFullScreen = fullScreen
        floatsSidebar = false
        // Back from the thread on its own: every column again.
        if (!fullScreen && canDockSidebar) showsSidebar = true
    }
    fun choose(choice: ListChoice) {
        if (choice != list) {
            selection = null
            state.openGroup?.let { model.closeSenderGroup(it.key) }
        }
        list = choice
        floatsSidebar = false
    }

    fun closeGatekeeper() {
        val closed = list as? ListChoice.Gatekeeper ?: return
        choose(if (closed.accountId == null) ListChoice.Listing(ListingKey.allInboxes) else ListChoice.Inbox)
    }

    fun closeTemplates() = choose(if (state.showsEveryAccount) ListChoice.Listing(ListingKey.allInboxes) else ListChoice.Inbox)

    // The first thread is shown at once, and another when the list changes under it: the next
    // one after a thread that left it (Done, snoozed, trashed), as the Mac moves on.
    val listed = state.threadKeys(list, selection)
    // A group opened or left keeps the thread beside it.
    var before by remember(list, state.openGroup) { mutableStateOf(emptyList<ThreadKey>()) }
    // An open group's older one is not in the list: it may be gone without the list changing.
    var older by remember(selection) { mutableStateOf(false) }
    SideEffect { if (selection?.let { state.isOlder(it, list) } == true) older = true }
    val left = older && selection?.let { model.hasLeft(it, list) } == true
    LaunchedEffect(listed, left) {
        // A new sender's mail is opened by a tap only.
        selection = if (list is ListChoice.Gatekeeper) selection?.takeIf { it in listed } else model.selectionBeside(list, before, selection, older)
        before = listed
    }
    // All inboxes picked again at Inbox zero: no list shows to bring it up to date.
    LaunchedEffect(list) {
        (list as? ListChoice.Listing)?.let { if (state.isInboxZero(it)) model.refreshMailbox(it.key) }
    }
    LaunchedEffect(list) { model.showsMailboxList((list as? ListChoice.Listing)?.key) }
    // Show all under the Starred section.
    LaunchedEffect(state.requestedList) {
        val key = state.requestedList ?: return@LaunchedEffect
        choose(ListChoice.Listing(key))
        model.showedRequestedList()
    }
    // A tapped notification's thread fills the screen, over the Inbox when Gatekeeper was listed.
    LaunchedEffect(state.notifications.notifiedThread) {
        val notified = state.notifications.notifiedThread ?: return@LaunchedEffect
        state.openGroup?.let { model.closeSenderGroup(it.key) }
        closeGatekeeper()
        selection = notified
        setFullScreen(true)
        model.notifiedThreadShown()
    }
    // The keyboard's Search.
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
    BackHandler(isThreadFullScreen && !searching) { setFullScreen(false) }
    BackHandler(list is ListChoice.Gatekeeper && !searching && !isThreadFullScreen && !floatsSidebar) { closeGatekeeper() }
    BackHandler(list == ListChoice.Templates && !searching && !floatsSidebar) { closeTemplates() }
    BackHandler(floatsSidebar) { floatsSidebar = false }

    // The sidebar beside the list, not floating.
    val sidebarInline = canDockSidebar && showsSidebar
    val sidebar = @Composable { modifier: Modifier ->
        SidebarView(
            model = model,
            state = state,
            list = list,
            onList = ::choose,
            onHide = { setSidebar(false) },
            onSearch = { searching = true },
            onSettings = onSettings,
            onEditLabel = { labelEdit = it },
            modifier = modifier.width(SidebarWidth).glass(RoundedCornerShape(26.dp)),
        )
    }
    val listColumn = @Composable { modifier: Modifier ->
        ListColumn(
            model = model,
            state = state,
            list = list,
            selection = selection,
            onSelect = { selection = it },
            isSidebarHidden = !sidebarInline,
            onShowSidebar = { setSidebar(true) },
            onLabelGone = { choose(ListChoice.Inbox) },
            onGatekeeper = { choose(ListChoice.Gatekeeper(it)) },
            onGatekeeperClosed = ::closeGatekeeper,
            onTemplatesClosed = ::closeTemplates,
            swipes = swipes,
            modifier = modifier,
        )
    }

    Box(Modifier.fillMaxSize().background(colors.bgList)) {
        if (state.isInboxZero(list) && !isThreadFullScreen) {
            // Inbox zero: the sky over the whole screen, the sidebar's glass floating over it
            // (where it docks), and the list's bar across the rest, with no thread.
            InboxZeroView(state.zeroLook, leadingInset = if (sidebarInline) SidebarWidth + 16.dp else 0.dp)
            Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(sidebarInline, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
                    sidebar(Modifier.statusBarsPadding().padding(start = RegularColumnWidths.SIDEBAR_INSET.dp, top = TopGap, bottom = 8.dp).navigationBarsPadding())
                }
                listColumn(Modifier.weight(1f))
            }
        } else {
            // The sidebar (where it docks), the list and the thread, side by side. The sidebar
            // floats on its own glass beside the list, as it does over Inbox zero's sky.
            Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(sidebarInline && !isThreadFullScreen, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
                    sidebar(Modifier.statusBarsPadding().padding(start = RegularColumnWidths.SIDEBAR_INSET.dp, top = TopGap, bottom = 8.dp).navigationBarsPadding())
                }
                AnimatedVisibility(!isThreadFullScreen, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
                    Row {
                        listColumn(Modifier.width(widths.list.dp).fillMaxHeight())
                        Box(Modifier.width(RegularColumnWidths.SEPARATOR_WIDTH.dp).fillMaxHeight().background(colors.borderSubtle))
                    }
                }
                ThreadColumn(
                    model = model,
                    state = state,
                    list = list,
                    selection = selection,
                    onSelect = { selection = it },
                    isFullScreen = isThreadFullScreen,
                    hidesSidebar = sidebarInline,
                    hideColumns = if (isLandscape) ({ setFullScreen(true) }) else null,
                    back = { setFullScreen(false) },
                    keys = if (searching) null else keys,
                    onAnswer = (list as? ListChoice.Gatekeeper)?.let { shown ->
                        { key, accept ->
                            model.answerSender(key, accept)
                            setFullScreen(false)
                            if (model.state.value.waiting(shown.accountId).isEmpty()) closeGatekeeper()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // The floating sidebar (portrait, or where it doesn't dock), over a scrim that hides it when tapped.
        AnimatedVisibility(floatsSidebar, enter = fadeIn(), exit = fadeOut()) {
            val hide = stringResource(R.string.hide_sidebar)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { setSidebar(false) }
                    .semantics { contentDescription = hide },
            )
        }
        AnimatedVisibility(floatsSidebar, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
            sidebar(Modifier.statusBarsPadding().navigationBarsPadding().padding(8.dp))
        }

        // Notices (sending, undo) at the foot of the screen, and the first sync's card there.
        // Over the selection's actions at the list's foot while selecting.
        val noticeBottom = if (state.selection != null) 12.dp + SelectionActionBarHeight + 8.dp else 12.dp
        FirstSyncHost(state, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = noticeBottom).widthIn(max = 480.dp))
        AnimatedContent(
            targetState = state.toast,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = noticeBottom).widthIn(max = 480.dp),
            transitionSpec = { (slideInVertically { it } + fadeIn(tween(250))) togetherWith (slideOutVertically { it } + fadeOut(tween(200))) },
            contentKey = { it?.id },
            label = "toast",
        ) { toast ->
            if (toast != null) ToastHost(toast = toast, onUndo = { model.undoToast() }, onCancel = { model.cancelToast() })
        }

        // Search over the whole screen, a found thread over it.
        AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(colors.bgList)) {
                SearchScreen(model, state, everyAccount = state.showsEveryAccount, onOpen = { searchThread = it }, onBack = { searching = false })
                searchThread?.let { found ->
                    ThreadScreen(model, state, found) { searchThread = null }
                }
            }
        }
    }
    LabelEditing(model, state, labelEdit) { labelEdit = null }
}

/** Space between the status bar and the sidebar's glass, level with the columns' bars. */
private val TopGap = 6.dp
/** The sidebar's width (Figma: 320, floating 8 dp in). */
private val SidebarWidth = RegularColumnWidths.SIDEBAR_WIDTH.dp
