package com.riangle.nimbra.features.inbox

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.GroupAsk

/** Whether the question says how many of them are starred. */
internal val GroupAsk.saysStarred: Boolean get() = starred > 0

@Composable
internal fun GroupAskDialog(ask: GroupAsk, confirm: () -> Unit, dismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val count = ask.ids.size
    val title = when (ask.kind) {
        GroupAsk.Kind.Done -> pluralStringResource(R.plurals.group_done_title, count, count)
        GroupAsk.Kind.Trash -> pluralStringResource(R.plurals.group_trash_title, count, count)
        GroupAsk.Kind.DeleteForever -> pluralStringResource(R.plurals.group_delete_title, count, count)
    }
    val lines = listOfNotNull(
        if (ask.saysStarred) {
            pluralStringResource(R.plurals.group_starred, ask.starred, ask.starred)
        } else null,
        if (ask.more) stringResource(R.string.group_older_stay) else null,
    )
    val action = when (ask.kind) {
        GroupAsk.Kind.Done -> R.string.row_mark_done
        GroupAsk.Kind.Trash -> R.string.move_to_trash
        GroupAsk.Kind.DeleteForever -> R.string.delete_forever
    }
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(title, style = NimbraTextStyle.Headline.style) },
        text = if (lines.isEmpty()) null else ({ Text(lines.joinToString(" "), style = NimbraTextStyle.Subhead.style) }),
        confirmButton = {
            TextButton(onClick = confirm) {
                Text(stringResource(action), color = if (ask.kind == GroupAsk.Kind.Done) colors.accent else colors.accentRose)
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel), color = colors.textPrimary) } },
    )
}
