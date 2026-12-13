package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.RowPill
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.ThreadKey

/**
 * Threads under their overlines (TODAY and EARLIER in an inbox, and as [groups] has them in
 * the other mailboxes), each row opening its thread. [labels] names a row's own labels,
 * [pill] and [time] are what a list puts on its rows instead. With [swipes], each row swipes
 * to Done, Snooze and Trash; [accountOf] says which account a row's thread is in. [inDrafts]
 * shows only what drafts say, without their quotes. [ownCopies]:
 * Sent or Drafts, whose rows show the user's own picture.
 */
fun LazyListScope.threadSections(
    groups: List<ThreadGroup>,
    onOpen: (ThreadRow) -> Unit,
    labels: (ThreadRow) -> List<String>,
    pill: ((ThreadRow) -> RowPill?)? = null,
    time: ((ThreadRow) -> String?)? = null,
    swipes: ThreadSwipes? = null,
    accountOf: (ThreadRow) -> String = { it.accountId.orEmpty() },
    inDrafts: Boolean = false,
    ownCopies: Boolean = false,
) {
    for (group in groups) {
        item(key = "header-${group.title}", contentType = "header") {
            SectionHeaderRow(group.title)
        }
        items(group.threads, key = { "${it.accountId}/${it.id}" }, contentType = { "row" }) { row ->
            // Beside the thread (tablet, foldable): the thread shown there is highlighted.
            val selection = LocalThreadSelection.current
            val inset = LocalListInset.current
            val view = @androidx.compose.runtime.Composable {
                ThreadRowView(
                    row = row,
                    onClick = { onOpen(row) },
                    labels = labels(row),
                    pill = pill?.invoke(row),
                    time = time?.invoke(row),
                    inDrafts = inDrafts,
                    isSelected = selection?.let { it.selected == ThreadKey(accountOf(row), row.id) },
                    inset = inset,
                    ownCopies = ownCopies,
                )
            }
            if (swipes == null) {
                view()
            } else {
                val key = ThreadKey(accountOf(row), row.id)
                SwipeActionsRow(
                    id = ThreadSwipes.key(key),
                    openRow = swipes.openRow,
                    leading = swipes.leading(key),
                    trailing = swipes.trailing(key),
                    fullSwipeLeading = true,
                    fullSwipeTrailing = true,
                    modifier = Modifier.animateItem(),
                    content = view,
                )
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun SectionHeaderRow(title: ThreadGroup.Title) {
    SectionHeader(stringResource(title.text()), Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp))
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
