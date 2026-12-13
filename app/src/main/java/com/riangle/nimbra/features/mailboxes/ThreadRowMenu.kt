package com.riangle.nimbra.features.mailboxes

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.gmailUrl
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.isInboxLike
import com.riangle.nimbra.model.restoringAction

/**
 * What a row's long-press menu does in a mailbox's list (iOS: MailboxThreadLink's context
 * menu), the list's own: Delete forever asks first, Label… and Move to… open the Labels sheet.
 */
class ThreadRowActions(
    val markRead: (ThreadKey) -> Unit,
    val markUnread: (ThreadKey) -> Unit,
    val toggleStar: (ThreadKey) -> Unit,
    val markDone: (ThreadKey) -> Unit,
    val moveToInbox: (ThreadKey) -> Unit,
    val label: (LabelRequest) -> Unit,
    val trash: (ThreadKey) -> Unit,
    val deleteForever: (ThreadKey) -> Unit,
    val reportSpam: (ThreadKey) -> Unit,
    val openInGmail: (String) -> Unit,
)

/** One choice of a row's menu: its words, whether it is destructive, and the group it is in (a line between groups). */
data class RowMenuItem(@param:StringRes val text: Int, val group: Int, val destructive: Boolean = false, val run: () -> Unit)

/**
 * A row's menu in [mailbox], as the Mac's row actions: Mark as read or unread, Star or Remove
 * star, Mark done (an inbox) or Move to inbox (Done, Spam, Trash), Label… (accounts with
 * labels) and Move to…; then Move to trash (Delete forever in Trash) and Report spam (not in
 * Spam or Trash); then Open in Gmail for a Gmail account's thread.
 */
fun rowMenuItems(state: AppState, row: ThreadRow, key: ThreadKey, mailbox: Mailbox, actions: ThreadRowActions): List<RowMenuItem> = buildList {
    if (row.unread) {
        add(RowMenuItem(R.string.mark_as_read, 0) { actions.markRead(key) })
    } else {
        add(RowMenuItem(R.string.mark_as_unread, 0) { actions.markUnread(key) })
    }
    add(RowMenuItem(if (row.starred) R.string.remove_star else R.string.star, 0) { actions.toggleStar(key) })
    if (mailbox.isInboxLike) {
        add(RowMenuItem(R.string.row_mark_done, 0) { actions.markDone(key) })
    } else if (mailbox.restoringAction != null) {
        add(RowMenuItem(R.string.row_move_to_inbox, 0) { actions.moveToInbox(key) })
    }
    // Where a label is a folder (IMAP, Microsoft), labelling moves the thread: Move to does it.
    if (state.account(key.accountId)?.kind?.hasLabels != false) {
        add(RowMenuItem(R.string.row_label, 0) { actions.label(LabelRequest(key, LabelRequest.Mode.Label)) })
    }
    add(RowMenuItem(R.string.row_move_to, 0) { actions.label(LabelRequest(key, LabelRequest.Mode.Move)) })
    if (mailbox == Mailbox.Trash) {
        add(RowMenuItem(R.string.delete_forever, 1, destructive = true) { actions.deleteForever(key) })
    } else {
        add(RowMenuItem(R.string.move_to_trash, 1, destructive = true) { actions.trash(key) })
    }
    if (mailbox != Mailbox.Spam && mailbox != Mailbox.Trash) {
        add(RowMenuItem(R.string.report_spam, 1, destructive = true) { actions.reportSpam(key) })
    }
    state.gmailUrl(key)?.let { url -> add(RowMenuItem(R.string.open_in_gmail, 2) { actions.openInGmail(url) }) }
}

/** A row's menu, opened by a long press: Android's own, a line between its groups. */
@Composable
fun ThreadRowMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<RowMenuItem>) {
    val colors = NimbraTheme.colors
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = colors.surfaceRaised) {
        items.forEachIndexed { index, item ->
            if (index > 0 && items[index - 1].group != item.group) HorizontalDivider(color = colors.borderSubtle)
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(item.text),
                        style = NimbraTextStyle.Body.style,
                        color = if (item.destructive) colors.accentRose else colors.textPrimary,
                    )
                },
                onClick = {
                    onDismiss()
                    item.run()
                },
            )
        }
    }
}

/**
 * Opens [url] (a thread in Gmail, `AppState.gmailUrl`, which only makes plain links) in the
 * browser. Nothing happens on a phone with none.
 */
fun openInBrowser(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (none: ActivityNotFoundException) {
        // No browser on this phone: nothing to open it in.
    }
}
