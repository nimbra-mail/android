package com.riangle.nimbra.features.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme

/**
 * Where Search looks, under its field: All accounts, then each account of the Space by its
 * address. [searched]: the one account looked in, or null for them all. (Figma: Search accounts.)
 */
@Composable
fun SearchScopes(accounts: List<Account>, searched: String?, onPick: (accountId: String?) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScopeChip(stringResource(R.string.all_accounts), searched == null, { onPick(null) }) {
            Box(Modifier.size(FaceSize).background(NimbraTheme.colors.surfaceHover, CircleShape), contentAlignment = Alignment.Center) {
                Icon(NimbraIcon.Mail, size = 15.dp, tint = NimbraTheme.colors.textSecondary)
            }
        }
        for (account in accounts) {
            ScopeChip(account.email, searched == account.id, { onPick(account.id) }) {
                AccountAvatar(account, size = FaceSize, initialsSize = 10.5f)
            }
        }
    }
}

/** The kit's iOS/Scope Chip: a face and what it stands for; the one picked is selected for TalkBack too. */
@Composable
private fun ScopeChip(title: String, isSelected: Boolean, onClick: () -> Unit, face: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    val fill by animateColorAsState(if (isSelected) colors.surfaceSelected else colors.surfaceHover, label = "scope fill")
    val edge by animateColorAsState(if (isSelected) colors.accent else colors.borderSubtle, label = "scope edge")
    val text by animateColorAsState(if (isSelected) colors.textPrimary else colors.textSecondary, label = "scope text")
    Row(
        Modifier
            .clip(CircleShape)
            .background(fill, CircleShape)
            .border(1.dp, edge, CircleShape)
            .selectable(isSelected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 38.dp)
            .padding(start = 6.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        face()
        Text(title, style = NimbraTextStyle.SubheadMedium.style, color = text, maxLines = 1)
    }
}

private val FaceSize = 26.dp
