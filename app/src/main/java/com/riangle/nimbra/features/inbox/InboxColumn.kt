package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.model.ThreadKey

// A list beside its thread (tablet, foldable) (iOS: Features/Inbox/InboxColumn.swift).

/**
 * In a list beside the thread: the thread shown there ([selected], null while none is), which
 * its row highlights. Null in a list that pushes its threads (the phone's).
 */
data class ThreadSelection(val selected: ThreadKey?)

/** The list's [ThreadSelection]; null where rows push their thread. */
val LocalThreadSelection = staticCompositionLocalOf<ThreadSelection?> { null }

/**
 * Space between a column's edges and its rows' highlight (8 dp in a list beside the thread);
 * none on the phone, whose rows run edge to edge (iOS: `listInset`).
 */
val LocalListInset = staticCompositionLocalOf<Dp> { 0.dp }

/**
 * Keeps the thread shown beside the list in sight as it changes (the keyboard's next and
 * previous thread): scrolled only as far as shows its row, so a tapped row stays put. A row
 * out of sight is reached a row's height at a time from the one before it.
 */
@Composable
fun FollowsSelectedThread(list: LazyListState, keys: List<ThreadKey>, selected: ThreadKey?) {
    var before by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        val from = before
        before = selected
        if (selected == null) return@LaunchedEffect
        val down = from == null || keys.indexOf(selected) >= keys.indexOf(from)
        repeat(MAX_STEPS) {
            val info = list.layoutInfo
            val row = info.visibleItemsInfo.firstOrNull { (it.key as? String)?.let { key -> rowKeyIs(key, selected) } == true }
            if (row != null) {
                val top = info.viewportStartOffset
                val bottom = info.viewportEndOffset - info.afterContentPadding
                val overBottom = row.offset + row.size - bottom
                when {
                    row.offset < top -> list.animateScrollBy((row.offset - top).toFloat())
                    overBottom > 0 -> list.animateScrollBy(overBottom.toFloat())
                }
                return@LaunchedEffect
            }
            val step = info.visibleItemsInfo.lastOrNull()?.size ?: return@LaunchedEffect
            val moved = list.animateScrollBy(if (down) step.toFloat() else -step.toFloat())
            if (moved == 0f) return@LaunchedEffect
        }
    }
}

/** How many rows' heights the list moves at most to reach the selected one. */
private const val MAX_STEPS = 40

/** Whether a list item's key (`account/id`, `null/id` in an account's own list) is [thread]'s row. */
private fun rowKeyIs(key: String, thread: ThreadKey): Boolean =
    key == "${thread.accountId}/${thread.threadId}" || key == "null/${thread.threadId}"
