package com.riangle.nimbra.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.loadPreferences
import com.riangle.nimbra.model.removeStarredSenderOf

/**
 * 08 · Settings · Appearance · Starred sender list (iOS: StarredSendersView): the senders whose
 * new mail gets a star. Swiped away (or Remove, for TalkBack), one is taken off the list, with
 * Undo; its stars stay.
 */
@Composable
fun StarredSendersScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    val senders = state.starredSenders
    LaunchedEffect(Unit) { model.loadPreferences() }
    SettingsScreen(stringResource(R.string.starred_senders), SheetLeading.Back, onBack) {
        GroupCard {
            if (senders.isEmpty()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.starred_senders_empty), style = NimbraTextStyle.Body.style, color = colors.textSecondary)
                    Text(stringResource(R.string.starred_senders_empty_note), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
                }
            }
            senders.forEachIndexed { index, sender ->
                key(sender.address) {
                    SenderRow(sender.address, divider = index > 0) { model.removeStarredSenderOf(sender.address) }
                }
            }
        }
        GroupFootnote(stringResource(R.string.starred_senders_note))
    }
}

/** A starred sender's address; swiped from the end, it goes. */
@Composable
private fun SenderRow(address: String, divider: Boolean, onRemove: () -> Unit) {
    val colors = NimbraTheme.colors
    SwipeRemoveRow(divider, onRemove) {
        Icon(NimbraIcon.User, tint = colors.accent)
        Text(address, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}
