package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SpaceChip
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.design.color
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.mailboxes.AccountLines
import com.riangle.nimbra.features.spaces.SpaceColorRow
import com.riangle.nimbra.features.spaces.SpaceEditing
import com.riangle.nimbra.features.spaces.SpaceEditingHost
import com.riangle.nimbra.features.spaces.SpaceIconGrid
import com.riangle.nimbra.features.spaces.SpacePreview
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Words
import com.riangle.nimbra.model.accountsIn
import com.riangle.nimbra.model.accountsToMove
import com.riangle.nimbra.model.hideSpaceFromBadge
import com.riangle.nimbra.model.muteSpace
import com.riangle.nimbra.model.palette
import com.riangle.nimbra.model.placeAccount
import com.riangle.nimbra.model.space
import com.riangle.nimbra.model.spaceNameChars
import com.riangle.nimbra.model.spaceNameCut
import com.riangle.nimbra.model.updateSpace

/**
 * Settings › Accounts and Spaces › a Space (iOS: SpaceSettingsView): how it looks in the bar,
 * its name, its accounts, each to move to another Space, the others' to move here, whether it
 * notifies and counts on the badge, its icon and colour, and deleting it. What changes is kept
 * at once, the name when its field is left.
 */
@Composable
fun SpaceSettingsScreen(model: AppModel, state: AppState, spaceId: String, onBack: () -> Unit) {
    val found = state.space(spaceId)
    // Deleted: back to the list, showing it as it was meanwhile.
    var last by remember { mutableStateOf(found) }
    LaunchedEffect(found) { if (found != null) last = found else onBack() }
    val space = found ?: last ?: return
    var name by rememberSaveable(spaceId) { mutableStateOf(space.name) }
    var editing by remember { mutableStateOf<SpaceEditing?>(null) }
    val limit = model.spaceNameChars()
    val focus = LocalFocusManager.current

    fun keep(icon: String? = space.icon, color: String? = space.color) {
        // Left empty, it goes back to the last one.
        if (name.isBlank()) name = space.name
        val typed = name.trim()
        if (typed != space.name || icon != space.icon || color != space.color) model.updateSpace(spaceId, typed, icon, color)
    }
    val leaves by rememberUpdatedState { if (found != null) keep() }
    DisposableEffect(Unit) { onDispose { leaves() } }

    Box(Modifier.fillMaxSize().imePadding()) {
        SettingsScreen(stringResource(R.string.settings_account_space), SheetLeading.Back, onBack) {
            SpacePreview(space.icon, name, space.color, Modifier.padding(vertical = 12.dp).align(Alignment.CenterHorizontally))
            GroupCard {
                var wasFocused by remember { mutableStateOf(false) }
                FieldRow(
                    label = stringResource(R.string.spaces_name_placeholder),
                    value = name,
                    // One line, no longer than the engine keeps.
                    onValueChange = { typed -> name = spaceNameCut(typed, limit) },
                    divider = false,
                    fieldModifier = Modifier.onFocusChanged {
                        if (wasFocused && !it.isFocused) keep()
                        wasFocused = it.isFocused
                    },
                    placeholder = stringResource(R.string.spaces_name_placeholder),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
            }

            SettingsHeader(stringResource(R.string.accounts_header))
            GroupCard {
                val members = state.accountsIn(spaceId)
                members.forEachIndexed { index, account ->
                    MemberRow(model, state, account, divider = index > 0) { editing = SpaceEditing.NewWith(account.id) }
                }
                if (members.isEmpty()) {
                    ListRow(stringResource(R.string.settings_spaces_no_accounts), titleColor = NimbraTheme.colors.textTertiary, divider = false)
                }
                val others = state.accountsToMove(spaceId)
                if (others.isNotEmpty()) BringRow(others) { model.placeAccount(it, spaceId) }
            }

            SettingsHeader(stringResource(R.string.settings_notifications_header))
            GroupCard {
                ToggleRow(
                    stringResource(R.string.spaces_menu_mute), space.muted, { model.muteSpace(spaceId, it) },
                    icon = NimbraIcon.BellOff, divider = false,
                )
                // Muted, it is off the badge whatever this says.
                ToggleRow(
                    stringResource(R.string.spaces_menu_badge_show), !space.muted && !space.hiddenFromBadge, { model.hideSpaceFromBadge(spaceId, !it) },
                    icon = NimbraIcon.MailDot, enabled = !space.muted,
                )
            }
            GroupFootnote(stringResource(R.string.settings_space_muted_note))

            SettingsHeader(stringResource(R.string.spaces_icon))
            GroupCard {
                SpaceIconGrid(space.icon, name, spaceColor(space.color), { keep(icon = it) }, Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
            }
            SettingsHeader(stringResource(R.string.spaces_color))
            GroupCard { SpaceColorRow(model.palette(), space.color, { keep(color = it) }, Modifier.padding(12.dp)) }

            GroupCard(Modifier.padding(top = 12.dp)) {
                ListRow(
                    stringResource(R.string.spaces_menu_delete),
                    icon = NimbraIcon.Trash,
                    titleColor = NimbraTheme.colors.accentRose,
                    iconColor = NimbraTheme.colors.accentRose,
                    divider = false,
                    onClick = { editing = SpaceEditing.Delete(spaceId) },
                )
            }
            if (state.toast != null) Spacer(Modifier.height(64.dp))
        }
        SettingsToast(model, state, Modifier.align(Alignment.BottomCenter))
    }
    SpaceEditingHost(model, state, editing, switches = false) { editing = null }
}

/** An account of the Space, with Move to beside it (under it with larger text): the other Spaces, or a new one. */
@Composable
private fun MemberRow(model: AppModel, state: AppState, account: Account, divider: Boolean, onNewSpace: () -> Unit) {
    val isLarge = LocalDensity.current.fontScale > LargeText
    val menu: @Composable () -> Unit = { MoveToMenu(state, account, { model.placeAccount(account.id, it) }, onNewSpace) }
    if (divider) RowDivider()
    Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountAvatar(account, size = 28.dp)
                AccountLines(account, Modifier.weight(1f))
            }
            if (!isLarge) menu()
        }
        if (isLarge) Box(Modifier.padding(start = 40.dp)) { menu() }
    }
}

@Composable
private fun MoveToMenu(state: AppState, account: Account, onPick: (spaceId: String) -> Unit, onNewSpace: () -> Unit) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.move_to)
    Box {
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(colors.surfaceSelected)
                .clickable(role = Role.DropdownList) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = "$label, ${account.email}" }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(label, style = NimbraTextStyle.SubheadMedium.style, color = colors.accent, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
            for (space in state.spaces.filter { it.id != account.space }) {
                DropdownMenuItem(
                    text = { Text(space.name, style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                    leadingIcon = { SpaceChip(space, side = 24.dp, glyph = 14.dp, radius = 7.dp) },
                    onClick = {
                        open = false
                        onPick(space.id)
                    },
                )
            }
            HorizontalDivider(color = colors.borderSubtle)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.spaces_new), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                leadingIcon = { Icon(NimbraIcon.Plus, size = 18.dp, tint = colors.textSecondary) },
                onClick = {
                    open = false
                    onNewSpace()
                },
            )
        }
    }
}

/** Move an account here: a menu of the other Spaces' accounts. */
@Composable
private fun BringRow(others: List<Account>, onPick: (accountId: String) -> Unit) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        ListRow(
            stringResource(R.string.settings_space_bring),
            icon = NimbraIcon.Plus,
            titleColor = colors.accent,
            iconSlot = 28.dp,
            role = Role.DropdownList,
            onClick = { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
            for (account in others) {
                DropdownMenuItem(
                    text = { AccountLines(account) },
                    leadingIcon = { AccountAvatar(account, size = 28.dp) },
                    onClick = {
                        open = false
                        onPick(account.id)
                    },
                )
            }
        }
    }
}
