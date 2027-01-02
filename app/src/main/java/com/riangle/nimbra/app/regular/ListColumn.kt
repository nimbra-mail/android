package com.riangle.nimbra.app.regular

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.ComposeButton
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.gatekeeper.GatekeeperScreen
import com.riangle.nimbra.features.inbox.CheckedItem
import com.riangle.nimbra.features.inbox.FollowsSelectedThread
import com.riangle.nimbra.features.inbox.InboxScreen
import com.riangle.nimbra.features.inbox.LocalListInset
import com.riangle.nimbra.features.inbox.LocalThreadSelection
import com.riangle.nimbra.features.inbox.ThreadSelection
import com.riangle.nimbra.features.inbox.ThreadSwipes
import com.riangle.nimbra.features.inbox.connectionOverline
import com.riangle.nimbra.features.inbox.markAllReadText
import com.riangle.nimbra.features.labels.LabelEditing
import com.riangle.nimbra.features.mailboxes.EmptyBinDialogs
import com.riangle.nimbra.features.mailboxes.MailboxListScreen
import com.riangle.nimbra.features.mailboxes.listSubtitle
import com.riangle.nimbra.features.mailboxes.listTitle
import com.riangle.nimbra.features.scheduled.ScheduledScreen
import com.riangle.nimbra.features.selection.CancelSelectionButton
import com.riangle.nimbra.features.selection.ListSelecting
import com.riangle.nimbra.features.selection.SelectAllButton
import com.riangle.nimbra.features.selection.SelectionActionBar
import com.riangle.nimbra.features.selection.SelectionActionBarHeight
import com.riangle.nimbra.features.selection.selectionTitle
import com.riangle.nimbra.features.templates.TemplatesScreen
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxFilter
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.hasUnread
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.listShown
import com.riangle.nimbra.model.listingKey
import com.riangle.nimbra.model.listsAccountsToSignIn
import com.riangle.nimbra.model.loadMoreInbox
import com.riangle.nimbra.model.loadMoreMailbox
import com.riangle.nimbra.model.markAllRead
import com.riangle.nimbra.model.openDraft
import com.riangle.nimbra.model.refreshCountingNew
import com.riangle.nimbra.model.refreshInboxCountingNew
import com.riangle.nimbra.model.selectSplit
import com.riangle.nimbra.model.selectableThreads
import com.riangle.nimbra.model.setInboxFilter
import com.riangle.nimbra.model.showListing
import com.riangle.nimbra.model.startCompose
import com.riangle.nimbra.model.threadKeys

/**
 * The list column of the tablet's split view (iOS: ListColumn, 02 · Inbox): its bar (Show
 * sidebar while the sidebar is hidden, the title with today's date or the account under it,
 * More and Compose), then the inbox or the mailbox picked in the sidebar. A row picks the
 * thread the column beside it shows ([onSelect]); a draft opens in the composer.
 *
 * [isSidebarHidden]: the bar has the sidebar button ([onShowSidebar]), and the inbox its
 * chips. [isInboxZero]: nothing to list, the sky behind the columns shows through.
 *
 * Selecting in the list (More's Select, a row's Select), the bar has how many are picked,
 * Select all and Cancel, and the selection's actions float over the column's foot.
 */
@Composable
fun ListColumn(
    model: AppModel,
    state: AppState,
    list: ListChoice,
    selection: ThreadKey?,
    onSelect: (ThreadKey) -> Unit,
    isSidebarHidden: Boolean,
    onShowSidebar: () -> Unit,
    onLabelGone: () -> Unit,
    onGatekeeper: (accountId: String?) -> Unit,
    onGatekeeperClosed: () -> Unit,
    onTemplatesClosed: () -> Unit,
    swipes: ThreadSwipes,
    modifier: Modifier = Modifier,
) {
    val rows = rememberLazyListState()
    // The list in front: an opened thread's neighbours are read ahead from it first.
    val shown = when (list) {
        ListChoice.Inbox -> state.inboxKey
        is ListChoice.Listing -> list.key
        is ListChoice.Gatekeeper, is ListChoice.Scheduled, ListChoice.Templates -> null
    }
    val selecting = state.isSelecting(shown)
    val bar = @Composable {
        Crossfade(selecting, animationSpec = tween(250), label = "bar") { selectingNow ->
            if (selectingNow) SelectingBar(state, swipes.selecting) else Bar(model, state, list, isSidebarHidden, onShowSidebar, swipes.selecting)
        }
    }
    // Clear of the selection's actions at the foot.
    val bottomInset = if (selecting) 24.dp + SelectionActionBarHeight + 8.dp else 24.dp
    FollowsSelectedThread(rows, state.threadKeys(list), selection)
    LaunchedEffect(shown) { model.listShown(shown) }
    Box(modifier) {
        // Rows pick the thread beside the list, highlighted, 8 dp in from the column's sides.
        CompositionLocalProvider(LocalThreadSelection provides ThreadSelection(selection), LocalListInset provides 8.dp) {
            when (list) {
                ListChoice.Inbox -> InboxScreen(
                    model = model,
                    state = state,
                    bottomInset = bottomInset,
                    reselections = 0,
                    onShowInbox = {},
                    onSearch = {},
                    onFilter = { model.setInboxFilter(it) },
                    onSplit = { model.selectSplit(it) },
                    onRefresh = { model.refreshInboxCountingNew() },
                    onLoadMore = { model.loadMoreInbox() },
                    onOpen = { row -> onSelect(ThreadKey(row.accountOf(state.inboxKey?.accountId), row.id)) },
                    list = rows,
                    swipes = swipes,
                    bar = bar,
                    showsChips = isSidebarHidden,
                    showsInboxZero = false,
                    onGatekeeper = onGatekeeper,
                )
                // Its own bar, with Back.
                is ListChoice.Gatekeeper -> GatekeeperScreen(model, state, list.accountId, bottomInset, onOpen = onSelect, onBack = onGatekeeperClosed, selection = selection)
                ListChoice.Templates -> TemplatesScreen(model, state, bottomInset, onBack = onTemplatesClosed)
                is ListChoice.Scheduled -> ScheduledScreen(
                    model = model,
                    state = state,
                    accountId = list.accountId,
                    bottomInset = bottomInset,
                    onSearch = {},
                    onBack = onLabelGone,
                    bar = bar,
                )
                is ListChoice.Listing -> {
                    val key = list.key
                    MailboxListScreen(
                        model = model,
                        state = state,
                        key = key,
                        bottomInset = bottomInset,
                        onShow = { model.showListing(key) },
                        onRefresh = { model.refreshCountingNew(key) },
                        onLoadMore = { model.loadMoreMailbox(key) },
                        onOpen = { row ->
                            val thread = ThreadKey(row.accountOf(key.accountId), row.id)
                            // A draft opens in the composer, as on the phone.
                            if (key.mailbox == Mailbox.Drafts) model.openDraft(thread) else onSelect(thread)
                        },
                        onSearch = {},
                        onBack = onLabelGone,
                        editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                        emptyBin = { emptying, done -> EmptyBinDialogs(model, state, emptying, done) },
                        swipes = swipes,
                        bar = bar,
                        showsInboxZero = false,
                        list = rows,
                        onGatekeeper = onGatekeeper,
                    )
                }
            }
        }
        // Selection: the actions over the list's foot (no tabs beside a thread).
        AnimatedVisibility(
            visible = selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it * 2 } + fadeIn(tween(250)),
            exit = slideOutVertically { it * 2 } + fadeOut(tween(250)),
        ) {
            SelectionActionBar(state, swipes.selecting, Modifier.navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
        }
    }
}

/** The list's bar while selecting: how many are picked, Select all and Cancel. */
@Composable
private fun SelectingBar(state: AppState, selecting: ListSelecting) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 8.dp)
            .height(FloatingChrome.itemSize),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            selectionTitle(state),
            style = NimbraTextStyle.Headline.style,
            color = NimbraTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        SelectAllButton(state, selecting)
        CancelSelectionButton(selecting)
    }
}

/**
 * The list's bar: Show sidebar (while it is hidden), the title over its overline, More and
 * Compose, its buttons' centres level with the thread's bar beside it.
 */
@Composable
private fun Bar(model: AppModel, state: AppState, list: ListChoice, isSidebarHidden: Boolean, onShowSidebar: () -> Unit, selecting: ListSelecting) {
    val colors = NimbraTheme.colors
    val connection = if (list == ListChoice.Inbox) connectionOverline(state) else null
    val title = when (list) {
        ListChoice.Inbox -> stringResource(R.string.inbox)
        is ListChoice.Listing -> listTitle(state, list.key)
        is ListChoice.Gatekeeper -> stringResource(R.string.gatekeeper)
        is ListChoice.Scheduled -> stringResource(R.string.mailbox_scheduled)
        ListChoice.Templates -> stringResource(R.string.template_title)
    }
    val subtitle = when (list) {
        ListChoice.Inbox -> connection ?: MailDate.today()
        is ListChoice.Listing -> listSubtitle(state, list.key).orEmpty()
        is ListChoice.Gatekeeper, ListChoice.Templates -> ""
        is ListChoice.Scheduled -> list.accountId?.let { state.account(it)?.displayName.orEmpty() } ?: stringResource(R.string.all_accounts)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (isSidebarHidden) 12.dp else 20.dp, end = 12.dp, top = 6.dp, bottom = 8.dp)
            .height(FloatingChrome.itemSize),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isSidebarHidden) {
            GlassIconButton(NimbraIcon.Sidebar, stringResource(R.string.show_sidebar), onShowSidebar, Modifier.padding(end = 4.dp))
        }
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = NimbraTextStyle.Subject.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle.uppercase(),
                style = NimbraTextStyle.Overline.style,
                color = if (connection != null) colors.accentAmber else colors.textFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Scheduled has nothing to select or to mark read.
        if (list !is ListChoice.Scheduled) More(model, state, list, selecting)
        ComposeButton(stringResource(R.string.compose), { model.startCompose() }, size = FloatingChrome.itemSize)
    }
}

/**
 * More: Select (a list with threads), the inbox's Show (All or Unread, as its filter was) and
 * Mark all as read; another list's Mark all as read. Disabled when it would be empty.
 */
@Composable
private fun More(model: AppModel, state: AppState, list: ListChoice, selecting: ListSelecting) {
    val key = state.listingKey(list)
    // Not while accounts to sign in to are listed in the mail's place: it isn't in sight.
    val inSight = key != null && !state.listsAccountsToSignIn(list)
    val canSelect = inSight && state.selectableThreads(key).isNotEmpty()
    val hasUnread = inSight && state.hasUnread(key)
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(NimbraIcon.More, stringResource(R.string.more), { open = true }, enabled = list == ListChoice.Inbox || canSelect || hasUnread)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
            if (canSelect) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.select), style = NimbraTextStyle.Body.style) },
                    onClick = {
                        open = false
                        selecting.begin(key, null)
                    },
                )
            }
            if (list == ListChoice.Inbox) {
                Text(
                    stringResource(R.string.show),
                    style = NimbraTextStyle.Footnote.style,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
                for (filter in InboxFilter.entries) {
                    CheckedItem(stringResource(if (filter == InboxFilter.All) R.string.filter_all else R.string.filter_unread), checked = filter == state.inboxFilter) {
                        open = false
                        model.setInboxFilter(filter)
                    }
                }
                if (hasUnread) HorizontalDivider(color = colors.borderSubtle)
            }
            if (hasUnread) {
                DropdownMenuItem(
                    text = { Text(markAllReadText(key), style = NimbraTextStyle.Body.style) },
                    onClick = {
                        open = false
                        model.markAllRead(list)
                    },
                )
            }
        }
    }
}

/** The account a listed row is in: its own in a merged list, else the listing's. */
private fun ThreadRow.accountOf(listing: String?): String = accountId ?: listing.orEmpty()
