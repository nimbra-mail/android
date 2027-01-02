package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.LocalAccessibilityOn
import com.riangle.nimbra.design.LocalAccountMarks
import com.riangle.nimbra.design.RowPill
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.features.mailboxes.RowMenuItem
import com.riangle.nimbra.features.mailboxes.ThreadRowMenu
import com.riangle.nimbra.features.selection.RowSelecting
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.ThreadKey

/**
 * Threads under their overlines (TODAY, YESTERDAY and so on, as [groups] has them), each row opening its thread. With [starred] (the Inbox with Starred
 * first), those under STARRED above the groups, which go under EVERYTHING ELSE. [labels]
 * names a row's own labels ([labelColors] gives a label's colour by its name and account),
 * [pill] and [time] are what a list puts on its rows instead. With
 * [swipes], each row swipes as chosen in Settings, as [mailbox] has it ([Swipes.buttons]);
 * [menu], a mailbox's list's, is each row's long-press menu. Both are TalkBack's actions on
 * the row too. [accountOf] says which account a row's thread is in. [inDrafts] shows only
 * what drafts say, without their quotes. [ownCopies]: Sent or Drafts, whose rows show the
 * user's own picture. [listsEveryAccount]: the rows are of several accounts (All inboxes, an
 * every-account mailbox), so with Account colors on each wears its account's colour.
 *
 * While the list is [selecting], a tap picks or unpicks a row and Shift-click picks every row
 * from the last one picked; nothing opens, and rows neither swipe nor have their menu.
 */
fun LazyListScope.threadSections(
    groups: List<ThreadGroup>,
    onOpen: (ThreadRow) -> Unit,
    labels: (ThreadRow) -> List<String>,
    labelColors: ((name: String, accountId: String) -> String?)? = null,
    pill: ((ThreadRow) -> RowPill?)? = null,
    time: ((ThreadRow) -> String?)? = null,
    swipes: ThreadSwipes? = null,
    mailbox: Mailbox = Mailbox.Inbox,
    canSnooze: Boolean = true,
    menu: ((ThreadRow, ThreadKey) -> List<RowMenuItem>)? = null,
    accountOf: (ThreadRow) -> String = { it.accountId.orEmpty() },
    inDrafts: Boolean = false,
    ownCopies: Boolean = false,
    starred: List<ThreadRow>? = null,
    selecting: RowSelecting? = null,
    listsEveryAccount: Boolean = false,
    /** The group standing at a conversation, in its place (`senderGroupRows`). */
    groupRow: ((ThreadRow) -> (@Composable () -> Unit)?)? = null,
    headers: Boolean = true,
    /** Across from the first heading, in the room of a button. */
    besideFirst: (@Composable () -> Unit)? = null,
) {
    fun header(key: String, isFirst: Boolean, title: @Composable () -> String) = item(key = key, contentType = "header") {
        val beside = besideFirst.takeIf { isFirst }
        Row(Modifier.animateItem().then(if (beside == null) Modifier else Modifier.heightIn(min = 48.dp).padding(end = 8.dp)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionHeaderRow(title()) }
            beside?.invoke()
        }
    }

    fun rows(threads: List<ThreadRow>) = items(threads, key = { "${it.accountId}/${it.id}" }, contentType = { "row" }) { row ->
        groupRow?.invoke(row)?.let {
            Box(Modifier.animateItem()) { it() }
            return@items
        }
        // Beside the thread (tablet, foldable): the thread shown there is highlighted.
        val selection = LocalThreadSelection.current
        val inset = LocalListInset.current
        val key = ThreadKey(accountOf(row), row.id)
        // Selecting: a tap picks the row; it neither opens nor swipes, and has no menu.
        val swiped = if (selecting == null) swipes?.row(row, key, mailbox, canSnooze) else null
        val leading = swiped?.leading.orEmpty()
        val trailing = swiped?.trailing.orEmpty()
        val hasMenu = menu != null && selecting == null
        var menuOpen by remember { mutableStateOf(false) }
        var menuUsed by remember { mutableStateOf(false) }
        // Built once it is wanted: its choices look the thread up in every list, too much for each row scrolled by.
        val items = if (hasMenu && (menuUsed || LocalAccessibilityOn.current)) menu.invoke(row, key) else emptyList()
        val actions = if (LocalAccessibilityOn.current) rowActions(items, leading + trailing) else emptyList()
        val shownLabels = labels(row)
        val account = if (listsEveryAccount) LocalAccountMarks.current[key.accountId] else null
        val view = @Composable {
            Box {
                ThreadRowView(
                    row = row,
                    onClick = { if (selecting != null) selecting.toggle(key) else onOpen(row) },
                    accountId = key.accountId,
                    labels = shownLabels,
                    labelDot = shownLabels.firstOrNull()?.let { name -> engineColor(labelColors?.invoke(name, key.accountId)) },
                    pill = pill?.invoke(row),
                    time = time?.invoke(row),
                    inDrafts = inDrafts,
                    isSelected = selection?.let { it.selected == key },
                    inset = inset,
                    ownCopies = ownCopies,
                    onLongClick = if (!hasMenu) null else ({
                        menuUsed = true
                        menuOpen = true
                    }),
                    actions = actions,
                    check = selecting?.let { key in it.picked },
                    onShiftClick = selecting?.let { { it.extend(key) } },
                    account = account,
                )
                if (menuUsed && items.isNotEmpty()) ThreadRowMenu(menuOpen, { menuOpen = false }, items)
            }
        }
        if (swipes == null || swiped == null) {
            view()
        } else {
            SwipeActionsRow(
                id = ThreadSwipes.key(key),
                openRow = swipes.openRow,
                leading = leading,
                trailing = trailing,
                fullSwipeLeading = swiped.fullSwipeLeading,
                fullSwipeTrailing = swiped.fullSwipeTrailing,
                // The row offers them to TalkBack, with its menu's.
                announcesActions = false,
                modifier = Modifier.animateItem(),
                content = view,
            )
        }
    }

    if (starred != null) {
        header("header-starred", isFirst = true) { stringResource(R.string.group_starred) }
        rows(starred)
        if (groups.isNotEmpty()) {
            header("header-everything-else", isFirst = false) { stringResource(R.string.group_everything_else) }
        }
    }
    for (group in groups) {
        if (headers) header("header-${group.title}", isFirst = starred == null && group === groups.first()) { group.title.text() }
        rows(group.threads)
    }
}

/**
 * What TalkBack offers on a row: its menu's choices, then the swipes the menu has no choice
 * of the same name for (Snooze…).
 */
@Composable
internal fun rowActions(items: List<RowMenuItem>, swipes: List<SwipeAction>): List<CustomAccessibilityAction> {
    val menu = items.map { item ->
        CustomAccessibilityAction(item.words()) {
            item.run()
            true
        }
    }
    val named = menu.map { it.label }.toSet()
    return menu + swipes.filter { it.accessibilityName !in named }.map { swipe ->
        CustomAccessibilityAction(swipe.accessibilityName) {
            swipe.run()
            true
        }
    }
}

@Composable
internal fun SectionHeaderRow(title: String) {
    SectionHeader(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp))
}

/** The overline's words. */
@Composable
@ReadOnlyComposable
fun ThreadGroup.Title.text(): String = when (this) {
    ThreadGroup.Title.Today -> stringResource(R.string.group_today)
    ThreadGroup.Title.Yesterday -> stringResource(R.string.group_yesterday)
    ThreadGroup.Title.Tomorrow -> stringResource(R.string.group_tomorrow)
    ThreadGroup.Title.ThisWeek -> stringResource(R.string.group_this_week)
    ThreadGroup.Title.LastWeek -> stringResource(R.string.group_last_week)
    ThreadGroup.Title.NextWeek -> stringResource(R.string.group_next_week)
    ThreadGroup.Title.Later -> stringResource(R.string.group_later)
    is ThreadGroup.Title.InMonth -> MailDate.month(month)
    is ThreadGroup.Title.InYear -> MailDate.year(year)
}
