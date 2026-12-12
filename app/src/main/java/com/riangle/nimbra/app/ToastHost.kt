package com.riangle.nimbra.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.ToastView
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
    }
    ToastView(icon, text, modifier, action = toast.undo?.let { stringResource(R.string.undo) }, onAction = onUndo)
}
