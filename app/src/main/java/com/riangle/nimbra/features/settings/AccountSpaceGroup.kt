package com.riangle.nimbra.features.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SpaceChip
import com.riangle.nimbra.design.SpaceLabel
import com.riangle.nimbra.design.color
import com.riangle.nimbra.design.text
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.setAccountSpace
import com.riangle.nimbra.model.space
import com.riangle.nimbra.model.spaceOf

/**
 * The account page's Space (08 · Settings · Account, with Spaces only): the Space it is in,
 * as its chip and name, a menu of the Spaces to move it to, and what that means.
 */
@Composable
fun AccountSpaceGroup(model: AppModel, state: AppState, account: Account) {
    if (state.spaces.isEmpty()) return
    val colors = NimbraTheme.colors
    val current = state.spaceOf(account.id)
    var open by remember { mutableStateOf(false) }
    SettingsHeader(stringResource(R.string.settings_account_space_header))
    GroupCard {
        Box {
            ListRow(
                stringResource(R.string.settings_account_space),
                icon = NimbraIcon.Layers,
                divider = false,
                onClick = { open = true },
            ) {
                if (current != null) SpaceLabel(current)
                Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textTertiary)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                for (space in state.spaces) {
                    val picked = space.id == current?.id
                    DropdownMenuItem(
                        text = { Text(space.name, style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                        leadingIcon = { SpaceChip(space, side = 24.dp, glyph = 14.dp, radius = 7.dp) },
                        trailingIcon = { if (picked) Icon(NimbraIcon.Check, size = 18.dp, tint = colors.accent) },
                        onClick = {
                            open = false
                            if (!picked) model.setAccountSpace(account.id, space.id)
                        },
                        modifier = Modifier.semantics { selected = picked },
                    )
                }
            }
        }
    }
    GroupFootnote(stringResource(R.string.settings_account_space_detail))
}
