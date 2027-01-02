package com.riangle.nimbra.features.inbox

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.LoadingRows
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PullToCheckBox
import com.riangle.nimbra.design.gap
import com.riangle.nimbra.features.gatekeeper.KeepsTopForWaitingLine
import com.riangle.nimbra.features.gatekeeper.waitingLine
import com.riangle.nimbra.features.inboxzero.InboxZeroView
import com.riangle.nimbra.features.mailboxes.MessagesUnavailable
import com.riangle.nimbra.features.mailboxes.rowMenuItems
import com.riangle.nimbra.features.selection.SelectionHeaderRow
import com.riangle.nimbra.features.selection.SelectsThreads
import com.riangle.nimbra.features.selection.rowSelecting
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.ListEntry
import com.riangle.nimbra.model.canOpenInbox
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.groupsBySender
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxFilter
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.InboxType
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.inboxAccountsToSignIn
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.shownSplit
import com.riangle.nimbra.model.signedOutAccounts
import com.riangle.nimbra.model.startReconnecting
import com.riangle.nimbra.model.stopReconnecting
import com.riangle.nimbra.model.waitingPeople
import java.time.LocalDate

/**
 * 02 · Inbox: every account's inbox merged (or the account picked; a Gmail account's split
 * by category), newest first, every thread or only the unread ones; Inbox zero when it is
 * empty. [bottomInset] keeps the last rows above the tab bar; [reselections] counts taps on
 * the open tab, which scroll the list back to its top. Pulled down, [onRefresh] checks for
 * mail and says how many threads came in.
 *
 * In a column beside the thread (tablet, foldable), [bar] takes the phone's top bar's place,
 * [showsChips] is off where the sidebar lists the categories, and [showsInboxZero] is off
 * where the layout draws Inbox zero behind every column (iOS: InboxList).
 *
 * While someone waits for an answer in Gatekeeper, its line is first in the list, empty or not;
 * [onGatekeeper] opens theirs, of the account listed or (null) of every one.
 *
 * With [swipes], the list can select (its More's Select, a row's Select): the top bar gives way
 * to Cancel, how many are picked and Select all (where the layout's [bar] does not draw its
 * own), and rows pick instead of opening.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    model: AppModel,
    state: AppState,
    bottomInset: Dp,
    reselections: Int,
    onShowInbox: (accountId: String?) -> Unit,
    onSearch: () -> Unit,
    onFilter: (InboxFilter) -> Unit,
    onSplit: (InboxSplit?) -> Unit,
    onRefresh: suspend () -> Int?,
    onLoadMore: () -> Unit,
    onOpen: (ThreadRow) -> Unit,
    onMarkAllRead: (() -> Unit)? = null,
    onAddAccount: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    list: LazyListState = rememberLazyListState(),
    swipes: ThreadSwipes? = null,
    bar: (@Composable () -> Unit)? = null,
    showsChips: Boolean = true,
    showsInboxZero: Boolean = true,
    titleLeads: Boolean = false,
    onGatekeeper: ((accountId: String?) -> Unit)? = null,
) {
    val colors = NimbraTheme.colors
    val key = state.inboxKey
    val listing = state.inboxListing
    val threads = listing?.threads.orEmpty()
    // Worked out again when the mail changes, not at each of the state's other changes.
    val shown = remember(threads, state.inboxFilter) { state.inboxFilter.apply(threads) }
    LaunchedEffect(reselections) { if (reselections > 0) list.animateScrollToItem(0) }
    // An open group takes the list's place.
    val group = state.openGroup?.takeIf { it.key == key }
    if (group != null && swipes != null) return SenderGroupScreen(state, group, bottomInset, onOpen, swipes)
    val entries = if (key == null || !state.groupsBySender) remember(shown) { shown.map(ListEntry::Conversation) } else state.entries(key, shown)
    val starredFirst = state.inboxType == InboxType.StarredFirst
    val layout = remember(entries, starredFirst, LocalDate.now()) { ThreadGroup.inbox(entries.map { it.thread }, starredFirst) }
    val groupRows = key?.let { senderGroupRows(state, it, entries, swipes) }
    val selecting = swipes?.selecting
    if (selecting != null) SelectsThreads(state, key, selecting)
    val isSelecting = state.isSelecting(key)
    // Inbox zero fills the screen behind the bar and the category strip; its words come down with the pull.
    // Nothing to show until they are signed in to: they are listed in the mail's place.
    val toSignIn = state.inboxAccountsToSignIn
    val signedOut = if (toSignIn.isEmpty() && !isSelecting) state.signedOutAccounts(key) else emptyList()
    var signsIn by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val isZero = threads.isEmpty() && listing?.isListed == true && toSignIn.isEmpty()
    val pull = rememberPullToRefreshState()
    if (isZero && showsInboxZero) InboxZeroView(state.zeroLook, pull = pull.gap)
    // In a category the strip stays: it is the way back to the whole inbox.
    val strip = showsChips && state.inboxHasSplit && (toSignIn.isEmpty() || state.shownSplit != null)
    signsIn?.let { ids -> SignInSheet(model, state, ids) { signsIn = null } }
    Column(Modifier.fillMaxSize().then(if (isZero) Modifier else Modifier.background(colors.bgList)).statusBarsPadding()) {
        if (bar != null) {
            bar()
        } else {
            Crossfade(isSelecting && selecting != null, animationSpec = tween(250), label = "bar") { selectingNow ->
                if (selectingNow && selecting != null) {
                    // Selection: Cancel, how many, Select all.
                    SelectionHeaderRow(state, selecting, Modifier.padding(top = 6.dp))
                } else {
                    InboxToolbar(
                        state = state,
                        onShowInbox = onShowInbox,
                        onSearch = onSearch,
                        onFilter = onFilter,
                        onAddAccount = onAddAccount,
                        onSettings = onSettings,
                        modifier = Modifier.padding(top = 6.dp),
                        titleLeads = titleLeads,
                        onMarkAllRead = onMarkAllRead.takeIf { toSignIn.isEmpty() },
                        onSelect = if (selecting != null && key != null && shown.isNotEmpty() && toSignIn.isEmpty()) ({ selecting.begin(key, null) }) else null,
                    )
                }
            }
        }
        // Another box starts at its newest: the strip chooses it from anywhere in the list.
        val split = state.shownSplit
        var listedSplit by rememberSaveable { mutableStateOf(split) }
        LaunchedEffect(split) {
            if (split != listedSplit) list.scrollToItem(0)
            listedSplit = split
        }
        val metrics = categoryStripMetrics()
        val isFolded by rememberStripFolded(list)
        PullToCheckBox(onCheck = onRefresh, modifier = Modifier.weight(1f), state = pull) {
            val isLineShown = onGatekeeper != null && !isSelecting && toSignIn.isEmpty() && state.waitingPeople(key).isNotEmpty()
            KeepsTopForWaitingLine(list, isLineShown)
            KeepsTopForWaitingLine(list, signedOut.isNotEmpty())
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = if (strip) metrics.room else 0.dp, bottom = bottomInset)) {
                // First whatever comes in under it, so a list at its top stays there.
                if (strip) item(key = "under-strip") { Spacer(Modifier.height(4.dp)) }
                signedOutCard(signedOut) { signsIn = ArrayList(it) }
                if (isLineShown) waitingLine(state, key, onGatekeeper, overSky = isZero)
                when {
                    toSignIn.isNotEmpty() -> item(key = "sign-in") {
                        SignInList(
                            model, state, toSignIn, Modifier.animateItem(),
                            starts = { model.startReconnecting() },
                            open = if (state.canOpenInbox) ({ model.stopReconnecting() }) else null,
                        )
                    }
                    threads.isNotEmpty() -> {
                        if (!strip && !isLineShown) item(key = "gap") { Spacer(Modifier.height(12.dp)) }
                        val line: (@Composable () -> Unit)? = if (strip && !isSelecting) ({ UnreadLine(state, onFilter, onSplit) }) else null
                        if (shown.isEmpty()) {
                            if (line != null) item(key = "unread-line") { Box(Modifier.fillMaxWidth().padding(end = 8.dp), contentAlignment = Alignment.CenterEnd) { line() } }
                            item(key = "no-unread") {
                                NoUnreadMail(state, offersNext = strip, onSplit, Modifier.padding(top = if (line == null) 40.dp else 8.dp))
                            }
                        }
                        threadSections(
                            groups = layout.groups,
                            starred = layout.starred,
                            onOpen = onOpen,
                            labels = { row -> state.labelNames(row, key?.accountId.orEmpty()) },
                            labelColors = state::labelColor,
                            swipes = swipes,
                            // The Mac's row menu on a long press (iOS: ThreadRowMenu).
                            menu = swipes?.let { swipes ->
                                { row, thread ->
                                    val select = key?.let { key -> { swipes.selecting.begin(key, thread) } }
                                    rowMenuItems(state, row, thread, Mailbox.Inbox, swipes.menu, select)
                                }
                            },
                            accountOf = { row -> row.accountId ?: key?.accountId.orEmpty() },
                            selecting = state.rowSelecting(key, selecting),
                            // All inboxes: each row can show its account's colour.
                            listsEveryAccount = key?.isEveryAccount == true,
                            groupRow = groupRows,
                            besideFirst = line,
                        )
                        if (listing?.nextPage != null) {
                            item(key = "more") {
                                ListEnd(key, listing, entries.size, state.groupsBySender, list, state.isOffline, onLoadMore, Modifier.padding(bottom = 24.dp))
                            }
                        }
                    }
                    // Inbox zero is behind the list (above).
                    listing?.isListed == true -> Unit
                    // An empty Space: nothing of another Space's (Mailboxes says how to fill it).
                    key == null && state.spaces.isNotEmpty() -> item(key = "empty-space") {
                        Text(
                            stringResource(R.string.spaces_empty_list),
                            style = NimbraTextStyle.Footnote.style,
                            color = colors.textTertiary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                        )
                    }
                    listing?.isUnavailable == true -> item(key = "unavailable") { MessagesUnavailable(onRefresh) }
                    else -> item(key = "loading") {
                        LoadingRows(stringResource(R.string.loading_mail), Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (strip) CategoryStrip(state, isFolded, metrics, onSplit, overSky = isZero)
        }
    }
}
