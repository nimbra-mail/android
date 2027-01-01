package com.riangle.nimbra.features.inbox

import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.showsOpenThread
import com.riangle.nimbra.model.showAllStarred
import com.riangle.nimbra.model.inboxLayout
import com.riangle.nimbra.model.beginSelecting
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import com.riangle.nimbra.model.ListEntry
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.groupsBySender
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxFilter
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.InboxType
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.waitingPeople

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
    val shown = state.inboxFilter.apply(threads)
    LaunchedEffect(reselections) { if (reselections > 0) list.animateScrollToItem(0) }
    // An open group takes the list's place.
    val group = state.openGroup?.takeIf { it.key == key }
    if (group != null && swipes != null) return SenderGroupScreen(state, group, bottomInset, onOpen, swipes)
    val entries = if (key == null) shown.map(ListEntry::Conversation) else state.entries(key, shown)
    val groupRows = key?.let { senderGroupRows(state, it, entries, swipes) }
    val selecting = swipes?.selecting
    // In the Inbox, a selection takes only what the sections list.
    fun select(key: ListingKey, thread: ThreadKey?) {
        swipes?.model?.beginSelecting(key, thread, sectioned = true)
    }
    // Beside the thread (tablet, foldable): the Starred section keeps the open one.
    val open = LocalThreadSelection.current?.selected
    LaunchedEffect(open) { swipes?.model?.showsOpenThread(open) }
    if (selecting != null) SelectsThreads(state, key, selecting)
    val isSelecting = state.isSelecting(key)
    // Inbox zero fills the screen behind the bar and the chips; its words come down with the pull.
    val isZero = threads.isEmpty() && listing?.isListed == true
    val pull = rememberPullToRefreshState()
    if (isZero && showsInboxZero) InboxZeroView(state.zeroLook, pull = pull.gap)
    val chips = showsChips && state.inboxHasSplit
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
                        onMarkAllRead = onMarkAllRead,
                        onSelect = if (selecting != null && key != null && shown.isNotEmpty()) ({ select(key, null) }) else null,
                    )
                }
            }
        }
        PullToCheckBox(onCheck = onRefresh, modifier = Modifier.weight(1f), state = pull) {
            val isLineShown = onGatekeeper != null && !isSelecting && state.waitingPeople(key).isNotEmpty()
            KeepsTopForWaitingLine(list, isLineShown)
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = bottomInset)) {
                if (chips) {
                    item(key = "chips") { SplitChips(state, onSplit, Modifier.padding(top = 12.dp, bottom = 16.dp)) }
                }
                if (isLineShown) waitingLine(state, key, onGatekeeper, overSky = isZero)
                when {
                    threads.isNotEmpty() -> {
                        if (!chips && !isLineShown) item(key = "gap") { Spacer(Modifier.height(12.dp)) }
                        if (shown.isEmpty()) {
                            item(key = "no-unread") {
                                Text(
                                    stringResource(R.string.no_unread_mail),
                                    style = NimbraTextStyle.Footnote.style,
                                    color = colors.textTertiary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                                )
                            }
                        }
                        val layout = state.inboxLayout(entries.map { it.thread })
                        threadSections(
                            groups = layout.groups,
                            starred = layout.starred,
                            starredMarked = layout.isStarredMarked,
                            onShowAll = if (layout.hasMoreStarred && !isSelecting) swipes?.model?.let { model -> model::showAllStarred } else null,
                            onOpen = onOpen,
                            labels = { row -> state.labelNames(row, key?.accountId.orEmpty()) },
                            labelColors = state::labelColor,
                            swipes = swipes,
                            // The Mac's row menu on a long press (iOS: ThreadRowMenu).
                            menu = swipes?.let { swipes ->
                                { row, thread ->
                                    val select = key?.let { key -> { select(key, thread) } }
                                    rowMenuItems(state, row, thread, Mailbox.Inbox, swipes.menu, select)
                                }
                            },
                            accountOf = { row -> row.accountId ?: key?.accountId.orEmpty() },
                            selecting = state.rowSelecting(key, selecting),
                            // All inboxes: each row can show its account's colour.
                            listsEveryAccount = key?.isEveryAccount == true,
                            groupRow = groupRows,
                        )
                        if (listing?.nextPage != null) {
                            item(key = "more") {
                                ListEnd(key, listing, entries.size, state.groupsBySender, list, onLoadMore, Modifier.padding(bottom = 24.dp))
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
        }
    }
}
