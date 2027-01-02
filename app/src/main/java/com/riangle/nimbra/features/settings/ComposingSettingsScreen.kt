package com.riangle.nimbra.features.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.design.color
import com.riangle.nimbra.design.text
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.UndoSendDelay
import com.riangle.nimbra.model.doneAfterAnswer
import com.riangle.nimbra.model.sendNewMessagesFrom
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.standardPreferences
import kotlin.time.Duration.Companion.seconds

/**
 * 08 · Settings · Composing, as on the Mac: the account new messages come from, undo send,
 * quoting, and what an answer does to its conversation.
 */
@Composable
fun ComposingSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    val choosesFrom = state.accounts.size > 1
    val slot = if (choosesFrom) 28.dp else null
    SettingsScreen(stringResource(R.string.settings_composing), SheetLeading.Back, onBack) {
        GroupCard {
            if (choosesFrom) SendFromRow(state.accounts) { model.sendNewMessagesFrom(it) }
            MenuRow(
                stringResource(R.string.undo_send),
                selection = UndoSendDelay.of(preferences.undoSendSeconds),
                options = UndoSendDelay.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(undoSendSeconds = choice.seconds) } },
                icon = NimbraIcon.Undo,
                divider = choosesFrom,
                iconSlot = slot,
            )
            ToggleRow(
                stringResource(R.string.quote_in_replies), preferences.quoteReplies,
                { on -> model.setPreference { it.copy(quoteReplies = on) } },
                icon = NimbraIcon.Quote, iconSlot = slot,
            )
            ToggleRow(
                stringResource(R.string.done_after_answer), preferences.doneAfterAnswer,
                { on -> model.setPreference { it.copy(doneAfterAnswer = on) } },
                icon = NimbraIcon.Check, iconSlot = slot,
            )
        }
        if (choosesFrom) GroupFootnote(stringResource(R.string.send_from_footnote))
    }
}

/**
 * Settings › Composing › Send new messages from: the kit's Account Row with the account's face,
 * the title and its address, and the up-and-down mark; it opens a menu of the accounts, the
 * one picked checked. Shown only with more than one account, as on the Mac.
 */
@Composable
private fun SendFromRow(accounts: List<Account>, onPick: (String) -> Unit) {
    val colors = NimbraTheme.colors
    val current = accounts.firstOrNull { it.isDefault } ?: accounts.firstOrNull() ?: return
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { open = true }
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(current, size = 28.dp)
            Column(Modifier.weight(1f)) {
                // Wraps where a language says it at length, as the switches' titles do; the address keeps to one line.
                Text(stringResource(R.string.send_new_messages_from), style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 2)
                Text(current.email, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textFaint)
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                for (account in accounts) {
                    val chosen = account.id == current.id
                    DropdownMenuItem(
                        text = { Text(account.email, style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                        trailingIcon = if (chosen) {
                            { Icon(NimbraIcon.Check, size = 16.dp, tint = colors.accent) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            if (!chosen) onPick(account.id)
                        },
                        modifier = Modifier.semantics { selected = chosen },
                    )
                }
            }
        }
    }
}
