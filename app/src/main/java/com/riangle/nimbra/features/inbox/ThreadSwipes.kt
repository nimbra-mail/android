package com.riangle.nimbra.features.inbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeRole
import com.riangle.nimbra.features.snooze.SnoozeSheet
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.markDoneFromThread
import com.riangle.nimbra.model.shownSubject
import com.riangle.nimbra.model.snooze
import com.riangle.nimbra.model.trash
import kotlinx.coroutines.launch

/**
 * The swipes on a thread's row, as the thread's own bar has them (iOS: ThreadSwipes): Done to
 * the right (a full swipe marks it done), Snooze then Trash to the left (a full swipe trashes
 * it). Done and Trash show the Undo toast, as from the open thread. [openRow] is the one row
 * open in the lists.
 */
class ThreadSwipes(
    val openRow: MutableState<String?>,
    private val done: (ThreadKey) -> Unit,
    private val snooze: (ThreadKey) -> Unit,
    private val trash: (ThreadKey) -> Unit,
) {
    @Composable
    fun leading(key: ThreadKey): List<SwipeAction> = listOf(
        SwipeAction("done", NimbraIcon.Done, stringResource(R.string.swipe_done), stringResource(R.string.swipe_mark_done), SwipeRole.Done) { done(key) },
    )

    @Composable
    fun trailing(key: ThreadKey): List<SwipeAction> = listOf(
        SwipeAction("snooze", NimbraIcon.Clock, stringResource(R.string.swipe_snooze), stringResource(R.string.swipe_snooze_more), SwipeRole.Snooze) { snooze(key) },
        SwipeAction("trash", NimbraIcon.Trash, stringResource(R.string.swipe_trash), stringResource(R.string.move_to_trash), SwipeRole.Destructive) { trash(key) },
    )

    companion object {
        /** The row's key in [openRow]: its account and thread, apart. */
        fun key(thread: ThreadKey): String = "${thread.accountId}\u001F${thread.threadId}"
    }
}

/** The lists' swipes, with the Snooze sheet for the thread a swipe picked. */
@Composable
fun threadSwipes(model: AppModel, state: AppState): ThreadSwipes {
    val scope = rememberCoroutineScope()
    val openRow = remember { mutableStateOf<String?>(null) }
    var snoozing by remember { mutableStateOf<ThreadKey?>(null) }
    snoozing?.let { key ->
        val subject = shownSubject(state.thread(key)?.subject.orEmpty(), stringResource(R.string.untitled))
        SnoozeSheet(subject = subject, functions = model.functions, onDismiss = { snoozing = null }) { untilMs, onlyIfNoReply ->
            scope.launch { model.snooze(key, untilMs, onlyIfNoReply) }
        }
    }
    return remember(model) {
        ThreadSwipes(
            openRow = openRow,
            done = { scope.launch { model.markDoneFromThread(it) } },
            snooze = { snoozing = it },
            trash = { scope.launch { model.trash(it) } },
        )
    }
}
