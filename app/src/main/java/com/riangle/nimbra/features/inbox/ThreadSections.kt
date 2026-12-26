package com.riangle.nimbra.features.inbox

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.LocalAccountStripes
import com.riangle.nimbra.design.RowPill
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.features.mailboxes.RowMenuItem
import com.riangle.nimbra.features.mailboxes.ThreadRowMenu
import com.riangle.nimbra.features.selection.RowSelecting
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.ThreadKey

/**
 * Threads under their overlines (TODAY and EARLIER in an inbox, and as [groups] has them in
 * the other mailboxes), each row opening its thread. With [starred] (the Inbox with Starred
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
) {
    fun rows(threads: List<ThreadRow>) = items(threads, key = { "${it.accountId}/${it.id}" }, contentType = { "row" }) { row ->
        // Beside the thread (tablet, foldable): the thread shown there is highlighted.
        val selection = LocalThreadSelection.current
        val inset = LocalListInset.current
        val key = ThreadKey(accountOf(row), row.id)
        // Selecting: a tap picks the row; it neither opens nor swipes, and has no menu.
        val swiped = if (selecting == null) swipes?.row(row, key, mailbox, canSnooze) else null
        val leading = swiped?.leading.orEmpty()
        val trailing = swiped?.trailing.orEmpty()
        val items = if (selecting == null) menu?.invoke(row, key).orEmpty() else emptyList()
        var menuOpen by remember { mutableStateOf(false) }
        val actions = rowActions(items, leading + trailing)
        val shownLabels = labels(row)
        val stripe = if (listsEveryAccount) LocalAccountStripes.current[key.accountId] else null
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
                    onLongClick = if (items.isEmpty()) null else ({ menuOpen = true }),
                    actions = actions,
                    check = selecting?.let { key in it.picked },
                    onShiftClick = selecting?.let { { it.extend(key) } },
                    stripe = stripe,
                )
                if (items.isNotEmpty()) ThreadRowMenu(menuOpen, { menuOpen = false }, items)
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
        item(key = "header-starred", contentType = "header") { SectionHeaderRow(R.string.group_starred) }
        rows(starred)
        if (groups.isNotEmpty()) {
            item(key = "header-everything-else", contentType = "header") { SectionHeaderRow(R.string.group_everything_else) }
        }
    }
    for (group in groups) {
        item(key = "header-${group.title}", contentType = "header") {
            SectionHeaderRow(group.title.text())
        }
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
internal fun SectionHeaderRow(@StringRes title: Int) {
    SectionHeader(stringResource(title), Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp))
}

/** The overline's words. */
fun ThreadGroup.Title.text(): Int = when (this) {
    ThreadGroup.Title.Today -> R.string.group_today
    ThreadGroup.Title.Tomorrow -> R.string.group_tomorrow
    ThreadGroup.Title.ThisWeek -> R.string.group_this_week
    ThreadGroup.Title.NextWeek -> R.string.group_next_week
    ThreadGroup.Title.ThisMonth -> R.string.group_this_month
    ThreadGroup.Title.Earlier -> R.string.group_earlier
    ThreadGroup.Title.Later -> R.string.group_later
}
