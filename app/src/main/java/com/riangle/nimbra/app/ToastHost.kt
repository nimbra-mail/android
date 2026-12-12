package com.riangle.nimbra.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.ToastView
import com.riangle.nimbra.model.SnoozeTimeText
import com.riangle.nimbra.model.Toast

/** The toast the model shows, in words and with its glyph, and Undo when it offers one. */
@Composable
fun ToastHost(toast: Toast, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val (icon, text) = when (val what = toast.what) {
        is Toast.What.LabelCreated -> NimbraIcon.Tag to stringResource(R.string.label_created, what.name)
        is Toast.What.MovedToLabel -> NimbraIcon.Folder to stringResource(R.string.moved_to_label, what.name)
        is Toast.What.LabelDeleted -> NimbraIcon.Tag to stringResource(if (what.folder) R.string.folder_deleted else R.string.label_deleted)
        is Toast.What.Blocked -> NimbraIcon.Ban to stringResource(R.string.sender_blocked, what.name)
        is Toast.What.Unblocked -> NimbraIcon.Ban to stringResource(R.string.sender_unblocked, what.name)
        Toast.What.MarkedDone -> NimbraIcon.Done to stringResource(R.string.marked_done)
        Toast.What.MovedToTrash -> NimbraIcon.Trash to stringResource(R.string.moved_to_trash)
        Toast.What.Restored -> NimbraIcon.Done to stringResource(R.string.restored)
        Toast.What.MovedToInbox -> NimbraIcon.Done to stringResource(R.string.moved_to_inbox)
        Toast.What.DeletedForever -> NimbraIcon.Trash to stringResource(R.string.deleted_forever)
        is Toast.What.Snoozed -> (if (what.onlyIfNoReply) NimbraIcon.Bell else NimbraIcon.Clock) to stringResource(
            if (what.onlyIfNoReply) R.string.reminder_if_nobody_replies else R.string.snoozed_until,
            SnoozeTimeText.hint(what.untilMs),
        )
    }
    ToastView(icon, text, modifier, action = toast.undo?.let { stringResource(R.string.undo) }, onAction = onUndo)
}
