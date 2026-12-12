package com.riangle.nimbra.features.labels

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.deleteLabelConfirmed
import com.riangle.nimbra.model.hasLabels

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

/** Delete “Name”?, with what happens to the mail it was on, in the words of the kind of account. */
@Composable
private fun DeleteLabelDialog(state: AppState, edit: LabelEdit.Delete, onDone: () -> Unit, delete: () -> Unit) {
    val colors = NimbraTheme.colors
    val kind = state.account(edit.accountId)?.kind
    val message = when (kind) {
        AccountKind.GMAIL -> R.string.delete_label_gmail
        AccountKind.JMAP -> R.string.delete_label_jmap
        else -> R.string.delete_folder_server
    }
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton({
                onDone()
                delete()
            }) {
                Text(
                    stringResource(if (kind?.hasLabels == false) R.string.delete_folder else R.string.delete_label),
                    style = NimbraTextStyle.BodyMedium.style,
                    color = colors.accentRose,
                )
            }
        },
        dismissButton = {
            TextButton(onDone) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(R.string.delete_label_title, edit.label.name), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(stringResource(message), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}
