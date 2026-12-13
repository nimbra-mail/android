package com.riangle.nimbra.features.inbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeRole
import com.riangle.nimbra.features.labels.LabelsSheet
import com.riangle.nimbra.features.mailboxes.ThreadRowActions
import com.riangle.nimbra.features.mailboxes.openInBrowser
import com.riangle.nimbra.features.snooze.SnoozeSheet
import com.riangle.nimbra.features.thread.DeleteForeverDialog
import com.riangle.nimbra.features.thread.FullAccessDialog
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.DeleteOutcome
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.deleteForever
import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.grantFullAccessThenDelete
import com.riangle.nimbra.model.isInboxLike
import com.riangle.nimbra.model.markDone
import com.riangle.nimbra.model.markDoneFromThread
import com.riangle.nimbra.model.markRead
import com.riangle.nimbra.model.markUnread
import com.riangle.nimbra.model.moveToInbox
import com.riangle.nimbra.model.reportSpam
import com.riangle.nimbra.model.shownSubject
import com.riangle.nimbra.model.snooze
import com.riangle.nimbra.model.toggleStar
import com.riangle.nimbra.model.trash
import kotlinx.coroutines.launch

/**
 * The swipes on a thread's row, as the thread's own bar has them (iOS: ThreadSwipes and
 * MailboxThreadLink), by the mailbox listed: in an inbox Done to the right (a full swipe marks
 * it done), Snooze then Trash to the left (a full swipe trashes it); elsewhere Trash alone;
 * in Trash, Delete forever, which asks first and never runs on a full swipe. Done and Trash
 * show the Undo toast, as from the open thread. [openRow] is the one row open in the lists;
 * [menu] is what a mailbox's rows' long-press menu does.
 */
class ThreadSwipes(
    val openRow: MutableState<String?>,
    private val done: (ThreadKey) -> Unit,
    private val snooze: (ThreadKey) -> Unit,
    private val trash: (ThreadKey) -> Unit,
    private val deleteForever: (ThreadKey) -> Unit,
    val menu: ThreadRowActions,
) {
    /** Done, in an inbox (its account's, a Split Inbox category, or All inboxes). */
    @Composable
    fun leading(key: ThreadKey, mailbox: Mailbox = Mailbox.Inbox): List<SwipeAction> {
        if (!mailbox.isInboxLike) return emptyList()
        return listOf(
            SwipeAction("done", NimbraIcon.Done, stringResource(R.string.swipe_done), stringResource(R.string.swipe_mark_done), SwipeRole.Done) { done(key) },
        )
    }

    /** Snooze and Trash in an inbox, Trash elsewhere, Delete forever in Trash. */
    @Composable
    fun trailing(key: ThreadKey, mailbox: Mailbox = Mailbox.Inbox): List<SwipeAction> {
        if (mailbox == Mailbox.Trash) {
            return listOf(
                SwipeAction("delete", NimbraIcon.Trash, stringResource(R.string.swipe_delete), stringResource(R.string.delete_forever), SwipeRole.Destructive) {
                    deleteForever(key)
                },
            )
        }
        val trash = SwipeAction("trash", NimbraIcon.Trash, stringResource(R.string.swipe_trash), stringResource(R.string.move_to_trash), SwipeRole.Destructive) { trash(key) }
        if (!mailbox.isInboxLike) return listOf(trash)
        return listOf(
            SwipeAction("snooze", NimbraIcon.Clock, stringResource(R.string.swipe_snooze), stringResource(R.string.swipe_snooze_more), SwipeRole.Snooze) { snooze(key) },
            trash,
        )
    }

    companion object {
        /** The row's key in [openRow]: its account and thread, apart. */
        fun key(thread: ThreadKey): String = "${thread.accountId}\u001F${thread.threadId}"

        /** Delete forever asks first: never on a full swipe. */
        fun fullSwipeTrailing(mailbox: Mailbox): Boolean = mailbox != Mailbox.Trash
    }
}

/**
 * The lists' swipes and rows' menus, with what they bring up: the Snooze sheet for the thread a
 * swipe picked, Delete forever's question (and Gmail's full access after it), and the Labels
 * sheet for Label… and Move to….
 */
@Composable
fun threadSwipes(model: AppModel, state: AppState): ThreadSwipes {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val openRow = remember { mutableStateOf<String?>(null) }
    var snoozing by remember { mutableStateOf<ThreadKey?>(null) }
    var deleting by remember { mutableStateOf<ThreadKey?>(null) }
    var needsAccess by remember { mutableStateOf<ThreadKey?>(null) }
    var labelling by remember { mutableStateOf<LabelRequest?>(null) }
    snoozing?.let { key ->
        val subject = shownSubject(state.thread(key)?.subject.orEmpty(), stringResource(R.string.untitled))
        SnoozeSheet(subject = subject, functions = model.functions, onDismiss = { snoozing = null }) { untilMs, onlyIfNoReply ->
            scope.launch { model.snooze(key, untilMs, onlyIfNoReply) }
        }
    }
    deleting?.let { key ->
        DeleteForeverDialog(
            confirm = { scope.launch { if (model.deleteForever(key) == DeleteOutcome.NeedsFullAccess) needsAccess = key } },
            dismiss = { deleting = null },
        )
    }
    needsAccess?.let { key -> FullAccessDialog(grant = { model.grantFullAccessThenDelete(key) { needsAccess = key } }, dismiss = { needsAccess = null }) }
    labelling?.let { request ->
        // Move to offers Inbox where the thread is not in one (Done, Spam, Trash, a label).
        LabelsSheet(
            model = model,
            state = state,
            request = request,
            onDismiss = { labelling = null },
            onMoveToInbox = { scope.launch { model.moveToInbox(request.thread) } },
        )
    }
    return remember(model) {
        ThreadSwipes(
            openRow = openRow,
            done = { scope.launch { model.markDoneFromThread(it) } },
            snooze = { snoozing = it },
            trash = { scope.launch { model.trash(it) } },
            deleteForever = { deleting = it },
            menu = ThreadRowActions(
                markRead = { scope.launch { model.markRead(it) } },
                markUnread = { scope.launch { model.markUnread(it) } },
                toggleStar = { scope.launch { model.toggleStar(it) } },
                markDone = { scope.launch { model.markDone(it) } },
                moveToInbox = { scope.launch { model.moveToInbox(it) } },
                label = { labelling = it },
                trash = { scope.launch { model.trash(it) } },
                deleteForever = { deleting = it },
                reportSpam = { scope.launch { model.reportSpam(it) } },
                openInGmail = { openInBrowser(context, it) },
            ),
        )
    }
}
