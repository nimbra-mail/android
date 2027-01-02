package com.riangle.nimbra.features.labels

import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelDeletion
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.deleteLabelConfirmed
import com.riangle.nimbra.model.deletion

/**
 * New label and Edit label (the sheet: a name and the label it goes inside), and Delete
 * label, confirmed first, as the Mac asks them (`labels.rs`), while [edit] is set (iOS:
 * LabelEditing). [onDone] once it is answered or put away.
 */
@Composable
fun LabelEditing(model: AppModel, state: AppState, edit: LabelEdit?, onDone: () -> Unit) {
    when (edit) {
        is LabelEdit.New, is LabelEdit.Rename -> key(edit) { LabelEditSheet(model, state, edit, onDone) }
        is LabelEdit.Delete -> DeleteLabelDialog(state, edit, onDone) { model.deleteLabelConfirmed(edit.label, edit.accountId) }
        null -> Unit
    }
}

/** Delete “Name”?, with what happens to the mail it was on. */
@Composable
private fun DeleteLabelDialog(state: AppState, edit: LabelEdit.Delete, onDone: () -> Unit, delete: () -> Unit) {
    val colors = NimbraTheme.colors
    val deletion = state.deletion(edit.label, edit.accountId)
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton({
                onDone()
                delete()
            }) {
                Text(
                    stringResource(deletion.button),
                    style = NimbraTextStyle.BodyMedium.style,
                    color = colors.accentRose,
                )
            }
        },
        dismissButton = {
            TextButton(onDone) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(R.string.delete_label_title, edit.label.name), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(stringResource(deletion.question), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}

/** Before deleting it: what happens to its mail. */
@get:StringRes
private val LabelDeletion.question: Int
    get() = when (this) {
        LabelDeletion.GmailLabel -> R.string.delete_label_gmail
        LabelDeletion.ServerLabel -> R.string.delete_label_jmap
        LabelDeletion.Tag -> R.string.delete_tag_server
        LabelDeletion.ProtonLabel -> R.string.delete_label_proton
        LabelDeletion.ProtonFolder -> R.string.delete_folder_proton
        LabelDeletion.FolderWithMail -> R.string.delete_folder_with_mail
    }

@get:StringRes
private val LabelDeletion.button: Int
    get() = when (this) {
        LabelDeletion.GmailLabel, LabelDeletion.ServerLabel, LabelDeletion.ProtonLabel -> R.string.delete_label
        LabelDeletion.Tag -> R.string.delete_tag
        LabelDeletion.ProtonFolder -> R.string.delete_folder
        LabelDeletion.FolderWithMail -> R.string.delete_folder_and_mail
    }

/** The toast, once deleted. */
@get:StringRes
internal val LabelDeletion.done: Int
    get() = when (this) {
        LabelDeletion.GmailLabel, LabelDeletion.ServerLabel, LabelDeletion.ProtonLabel -> R.string.label_deleted
        LabelDeletion.Tag -> R.string.tag_deleted
        LabelDeletion.ProtonFolder -> R.string.folder_deleted
        LabelDeletion.FolderWithMail -> R.string.folder_deleted_with_mail
    }
