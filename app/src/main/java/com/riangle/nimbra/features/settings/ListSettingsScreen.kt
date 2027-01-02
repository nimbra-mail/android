package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SwipeRole
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.design.color
import com.riangle.nimbra.features.inbox.CheckedItem
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxType
import com.riangle.nimbra.model.SwipeChoice
import com.riangle.nimbra.model.setAccountColors
import com.riangle.nimbra.model.setInboxType
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.setSwipes
import com.riangle.nimbra.model.standardPreferences

/**
 * 08 · Settings · Lists and swipes (iOS: ListSettingsView): the swipes on a conversation's row,
 * as on the Mac, then how a list's rows look. A preview over them shows each choice on two
 * sample rows; it stays in sight unless it would leave the choices no room.
 */
@Composable
fun ListSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    val swipes = state.swipes
    val staysInSight = LocalDensity.current.fontScale <= LargeText && LocalConfiguration.current.screenHeightDp >= 600
    val preview: @Composable () -> Unit = { SwipePreview(state) { model.setSwipes(it) } }
    SettingsScreen(
        stringResource(R.string.settings_lists), SheetLeading.Back, onBack,
        pinned = if (staysInSight) preview else null,
    ) {
        if (!staysInSight) preview()
        SettingsHeader(stringResource(R.string.swipe_actions_header))
        GroupCard {
            SwipeChoiceRow(stringResource(R.string.swipe_right), swipes.right, divider = false) { model.setSwipes(swipes.copy(right = it)) }
            SwipeChoiceRow(stringResource(R.string.swipe_left), swipes.left) { model.setSwipes(swipes.copy(left = it)) }
            SwipeChoiceRow(stringResource(R.string.full_swipe_left), swipes.leftFull) { model.setSwipes(swipes.copy(leftFull = it)) }
        }
        GroupFootnote(
            stringResource(
                when {
                    swipes.left == SwipeChoice.None && swipes.leftFull == SwipeChoice.None -> R.string.swipe_left_none_note
                    swipes.left == swipes.leftFull -> R.string.swipe_left_same_note
                    else -> R.string.full_swipe_note
                },
            ),
        )

        SettingsHeader(stringResource(R.string.layout_header))
        GroupCard {
            ToggleRow(
                stringResource(R.string.subject_own_line), preferences.subjectOwnLine,
                { on -> model.setPreference { it.copy(subjectOwnLine = on) } }, icon = NimbraIcon.List, divider = false,
            )
            // Only a list of several accounts has rows to tell apart.
            if (state.accounts.size > 1) {
                ToggleRow(stringResource(R.string.account_colors), state.accountColors, { model.setAccountColors(it) }, icon = NimbraIcon.Users)
            }
            ToggleRow(
                stringResource(R.string.group_conversations), preferences.conversations,
                { on -> model.setPreference { it.copy(conversations = on) } }, icon = NimbraIcon.Mail,
            )
            ToggleRow(
                stringResource(R.string.group_mail_by_sender), preferences.groupBySender,
                { on -> model.setPreference { it.copy(groupBySender = on) } }, icon = NimbraIcon.Users,
            )
            ToggleRow(
                stringResource(R.string.inbox_type_starred_first), state.inboxType == InboxType.StarredFirst,
                { on -> model.setInboxType(if (on) InboxType.StarredFirst else InboxType.Standard) }, icon = NimbraIcon.Star,
            )
        }
        GroupFootnote(stringResource(R.string.group_conversations_footnote))
        GroupFootnote(stringResource(R.string.group_mail_by_sender_footnote))
    }
}

/** A swipe's action to pick, its glyph on the colour its button has. */
@Composable
private fun SwipeChoiceRow(title: String, selection: SwipeChoice, divider: Boolean = true, onSelect: (SwipeChoice) -> Unit) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Column {
        if (divider) RowDivider()
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.DropdownList) { open = true }
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(28.dp).background(selection.tint, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                    Icon(selection.icon, size = 16.dp, tint = colors.onAccent)
                }
                Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
                ListRowValue(stringResource(selection.label))
                Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textFaint)
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
                SwipeChoiceMenu(open, selection, onSelect) { open = false }
            }
        }
    }
}

/** The actions a swipe can have, the one picked checked. */
@Composable
internal fun SwipeChoiceMenu(isOpen: Boolean, selection: SwipeChoice, onSelect: (SwipeChoice) -> Unit, onDismiss: () -> Unit) {
    DropdownMenu(expanded = isOpen, onDismissRequest = onDismiss, containerColor = NimbraTheme.colors.surfaceRaised) {
        for (choice in SwipeChoice.entries) {
            CheckedItem(stringResource(choice.label), checked = choice == selection) {
                onDismiss()
                onSelect(choice)
            }
        }
    }
}

/** The glyph and colour of its button (`ThreadSwipes`). */
private val SwipeChoice.icon: NimbraIcon
    get() = when (this) {
        SwipeChoice.None -> NimbraIcon.X
        SwipeChoice.Done -> NimbraIcon.Done
        SwipeChoice.Snooze -> NimbraIcon.Clock
        SwipeChoice.Trash -> NimbraIcon.Trash
        SwipeChoice.Read -> NimbraIcon.MailOpen
        SwipeChoice.Star -> NimbraIcon.Star
    }

private val SwipeChoice.tint: Color
    @Composable get() = when (this) {
        SwipeChoice.None -> NimbraTheme.colors.textTertiary
        SwipeChoice.Done -> SwipeRole.Done.tint
        SwipeChoice.Snooze -> SwipeRole.Snooze.tint
        SwipeChoice.Trash -> SwipeRole.Destructive.tint
        SwipeChoice.Read -> SwipeRole.Read.tint
        SwipeChoice.Star -> SwipeRole.Star.tint
    }
