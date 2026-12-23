package com.riangle.nimbra.features.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.model.displayName

/**
 * From: the address the message is sent from (its account's, or one of its aliases), with the
 * account's picture while picking, and the menu of accounts and their aliases (13 · Compose ·
 * From, 13 · Compose · From · Aliases). Picking one changes only this message. (iOS: FromField.)
 */
@Composable
fun FromField(account: Account?, alias: Alias?, isPicking: Boolean, pick: () -> Unit, modifier: Modifier = Modifier, seal: (@Composable () -> Unit)? = null) {
    val colors = NimbraTheme.colors
    val address = alias?.address ?: account?.email.orEmpty()
    val label = stringResource(R.string.compose_from)
    val hint = stringResource(R.string.compose_from_hint)
    ComposeField(label, modifier, tap = pick) {
        Row(
            (if (seal == null) Modifier else Modifier.weight(1f))
                .clickable(onClick = pick)
                .clearAndSetSemantics {
                    contentDescription = "$label, $address"
                    stateDescription = hint
                    role = Role.DropdownList
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isPicking) 6.dp else 4.dp),
        ) {
            if (isPicking && account != null) AccountAvatar(account, size = 20.dp)
            Text(
                address,
                style = NimbraTextStyle.Subhead.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(NimbraIcon.Down, size = 14.dp, tint = colors.textTertiary)
        }
        // Sign and Encrypt, for an account that can.
        seal?.invoke()
    }
}

/**
 * The accounts to send from, as Account Rows in a raised card, each account's aliases under it
 * (no picture, lined up with its name), and Edit addresses… at the end (Settings' Addresses).
 */
@Composable
fun FromMenu(
    accounts: List<Account>,
    selected: String,
    selectedAlias: Alias?,
    pick: (String, Alias?) -> Unit,
    editAddresses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .shadow(20.dp, shape, ambientColor = colors.scrim, spotColor = colors.scrim)
            .background(colors.surfaceRaised, shape)
            .border(1.dp, colors.borderSubtle, shape)
            .padding(vertical = 6.dp),
    ) {
        accounts.forEachIndexed { index, account ->
            AccountChoice(account, checked = account.id == selected && selectedAlias == null, divider = index > 0) { pick(account.id, null) }
            for (alias in account.aliases) {
                AliasRow(alias, checked = account.id == selected && selectedAlias?.address == alias.address) { pick(account.id, alias) }
            }
        }
        ListRow(stringResource(R.string.edit_addresses), icon = NimbraIcon.Settings, iconSlot = 28.dp, onClick = editAddresses)
    }
}

/** An account in the From menu: its picture, its name and address, and a check when it is the one. */
@Composable
private fun AccountChoice(account: Account, checked: Boolean, divider: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { selected = checked }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountAvatar(account, size = 28.dp)
            Column(Modifier.weight(1f)) {
                Text(account.shortName, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(account.email, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (checked) Icon(NimbraIcon.Check, size = 20.dp, tint = colors.accent)
        }
        if (divider) RowDivider(Modifier.align(Alignment.TopStart))
    }
}

/** An alias in the From menu: its address and the name it is sent with, without a picture, lined up with the account names above it. */
@Composable
private fun AliasRow(alias: Alias, checked: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    // The picture's width and the gap after it (as the font grows, so does the picture's row).
    val indent = with(LocalDensity.current) { 40.dp * fontScale }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { selected = checked }
                .padding(start = 16.dp + indent, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(alias.address, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (alias.name.isNotEmpty()) {
                    Text(alias.name, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (checked) Icon(NimbraIcon.Check, size = 20.dp, tint = colors.accent)
        }
        RowDivider(Modifier.align(Alignment.TopStart))
    }
}

/** What the account is called in the menu: its domain without the ending ("Riangle"). */
private val Account.shortName: String
    get() = displayName.substringBefore('.').replaceFirstChar { it.uppercase() }
