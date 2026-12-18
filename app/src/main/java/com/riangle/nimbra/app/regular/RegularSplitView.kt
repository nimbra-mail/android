package com.riangle.nimbra.app.regular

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import com.riangle.nimbra.features.thread.ThreadScreen
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.endRelatedSearch
import com.riangle.nimbra.model.isInboxZero
import com.riangle.nimbra.model.nextSelection
import com.riangle.nimbra.model.notifiedThreadShown
import com.riangle.nimbra.model.refreshMailbox
import com.riangle.nimbra.model.setInboxMergesAccounts
import com.riangle.nimbra.model.threadKeys
import com.riangle.nimbra.model.undoToast
import com.riangle.nimbra.features.selection.SelectionActionBarHeight
import com.riangle.nimbra.model.cancelToast

/**
 * The tablet's layout (the regular width, `AppLayout.Regular`; iOS: RegularSplitView): the
 * floating sidebar, the list and the thread (02 · Inbox), each column with its own bar.
 *
 * - Landscape opens with the sidebar; hiding it leaves the list and a wider thread
 *   (06 · Sidebar hidden).
 * - Portrait opens without it; Show sidebar floats it over the list and the thread, over a
 *   scrim (06 · Sidebar shown · Portrait).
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
    // Landscape opens with the sidebar, portrait without; turning the tablet starts over.
    var showsSidebar by remember(isLandscape) { mutableStateOf(isLandscape) }
    var floatsSidebar by remember(isLandscape) { mutableStateOf(false) }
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

    fun setSidebar(shown: Boolean) {
        if (isLandscape) showsSidebar = shown else floatsSidebar = shown
    }
    fun setFullScreen(fullScreen: Boolean) {
        isThreadFullScreen = fullScreen
        floatsSidebar = false
        // Back from the thread on its own: every column again.
        if (!fullScreen && isLandscape) showsSidebar = true
    }
    fun choose(choice: ListChoice) {
        if (choice != list) selection = null
        list = choice
        floatsSidebar = false
    }

    // The first thread is shown at once, and another when the list changes under it: the next
    // one after a thread that left it (Done, snoozed, trashed), as the Mac moves on.
    val listed = state.threadKeys(list)
    var before by remember(list) { mutableStateOf(emptyList<ThreadKey>()) }
    LaunchedEffect(listed) {
        selection = nextSelection(before, listed, selection)
        before = listed
    }
    // All inboxes picked again at Inbox zero: no list shows to bring it up to date.
    LaunchedEffect(list) {
        (list as? ListChoice.Listing)?.let { if (state.isInboxZero(it)) model.refreshMailbox(it.key) }
    }
    // A tapped notification's thread fills the screen.
    LaunchedEffect(state.notifications.notifiedThread) {
        val notified = state.notifications.notifiedThread ?: return@LaunchedEffect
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
    BackHandler(floatsSidebar) { floatsSidebar = false }

    val sidebarInline = isLandscape && showsSidebar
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
            swipes = swipes,
            modifier = modifier,
        )
    }

    Box(Modifier.fillMaxSize().background(colors.bgList)) {
        if (state.isInboxZero(list) && !isThreadFullScreen) {
            // Inbox zero: the sky over the whole screen, the sidebar's glass floating over it
            // (landscape), and the list's bar across the rest, with no thread.
            InboxZeroView(leadingInset = if (sidebarInline) SidebarWidth + 16.dp else 0.dp)
            Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(sidebarInline, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
                    sidebar(Modifier.statusBarsPadding().padding(start = 8.dp, top = TopGap, bottom = 8.dp).navigationBarsPadding())
                }
                listColumn(Modifier.weight(1f))
            }
        } else {
            // The sidebar (landscape), the list and the thread, side by side. The sidebar
            // floats on its own glass beside the list, as it does over Inbox zero's sky.
            Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(sidebarInline && !isThreadFullScreen, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
                    sidebar(Modifier.statusBarsPadding().padding(start = 8.dp, top = TopGap, bottom = 8.dp).navigationBarsPadding())
                }
                AnimatedVisibility(!isThreadFullScreen, enter = slideInHorizontally() + fadeIn(), exit = slideOutHorizontally() + fadeOut()) {
                    Row {
                        listColumn(Modifier.width(ListWidth).fillMaxHeight())
                        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.borderSubtle))
                    }
                }
                ThreadColumn(
                    model = model,
                    state = state,
                    list = list,
                    selection = selection,
                    onSelect = { selection = it },
                    isFullScreen = isThreadFullScreen,
                    hideColumns = if (isLandscape) ({ setFullScreen(true) }) else null,
                    back = { setFullScreen(false) },
                    keys = if (searching) null else keys,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Portrait's floating sidebar, over a scrim that hides it when tapped.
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
                SearchScreen(model, state, onOpen = { searchThread = it }, onBack = { searching = false })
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
/** The list column's width (Figma: 384). */
private val ListWidth = 384.dp
/** The sidebar's width (Figma: 320, floating 8 dp in). */
private val SidebarWidth = 320.dp
