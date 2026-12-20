package com.riangle.nimbra.features.spaces

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SpaceGlyph
import com.riangle.nimbra.design.SpacePill
import com.riangle.nimbra.design.SpaceWash
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.design.spaceInk
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.accountsOutside
import com.riangle.nimbra.model.spaceOf

/** How many accounts the move list shows before "Show all" (Figma: 3). */
private const val FirstShown = 3

/**
 * Mailboxes of a Space with no account yet (18 · Spaces · Empty): its glyph in its colour,
 * "Make Work yours.", what a Space is, then ADD AN ACCOUNT (the account added joins this
 * Space) and OR MOVE ONE HERE: the other Spaces' accounts in their order, the first three then
 * "Show all", each with its Space and Move here.
 */
@Composable
fun EmptySpaceView(state: AppState, space: Space, onAddAccount: (() -> Unit)?, onMoveHere: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val tint = spaceColor(space.color)
    val others = state.accountsOutside(space.id)
    var showsAll by rememberSaveable(space.id) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .background(tint.copy(alpha = SpaceWash), RoundedCornerShape(20.dp))
                    .border(1.dp, tint.copy(alpha = 0.3f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                SpaceGlyph(space.icon, space.name, spaceInk(tint, colors.bgList, colors.isDark), size = 32.dp)
            }
            Text(
                stringResource(R.string.spaces_empty_title, space.name),
                style = NimbraTextStyle.Subject.style,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 20.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.spaces_empty_line),
                style = NimbraTextStyle.Subhead.style,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp),
            )
        }
        if (onAddAccount != null) {
            SectionHeader(stringResource(R.string.spaces_empty_add), Modifier.padding(start = 4.dp, top = 10.dp))
            PrimaryButton(stringResource(R.string.add_account), onAddAccount)
        }
        if (others.isNotEmpty()) {
            SectionHeader(stringResource(R.string.spaces_empty_move_heading), Modifier.padding(start = 4.dp, top = 10.dp))
            val shown = if (showsAll) others else others.take(FirstShown)
            GroupCard {
                shown.forEachIndexed { index, account ->
                    val from = state.spaceOf(account.id)
                    val label = stringResource(R.string.spaces_empty_move_a11y, account.email, space.name)
                    Column {
                        if (index > 0) HorizontalDivider(color = colors.borderSubtle)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                // One element: "Move mira@… to Work", acting as its button does.
                                .clearAndSetSemantics {
                                    role = Role.Button
                                    contentDescription = label
                                    onClick(label) {
                                        onMoveHere(account.id)
                                        true
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccountAvatar(account, size = 28.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(account.email, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (from != null) SpacePill(from.name, from.color)
                            }
                            Box(
                                Modifier
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceGlass, CircleShape)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .clickable { onMoveHere(account.id) }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(stringResource(R.string.spaces_empty_move), style = NimbraTextStyle.SubheadMedium.style, color = colors.accent)
                            }
                        }
                    }
                }
                if (!showsAll && others.size > FirstShown) {
                    HorizontalDivider(color = colors.borderSubtle)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { showsAll = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.spaces_empty_show_all, others.size), style = NimbraTextStyle.Subhead.style, color = colors.accent)
                        Icon(NimbraIcon.Down, size = 14.dp, tint = colors.accent)
                    }
                }
            }
        }
    }
}
