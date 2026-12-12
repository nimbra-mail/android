package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppState

/** The split inbox's chips: Inbox (all of it) first, then Gmail's categories with their unread counts. */
@Composable
fun SplitChips(state: AppState, onSplit: (SplitCategory?) -> Unit, modifier: Modifier = Modifier) {
    val chips = listOf<SplitCategory?>(null) + SplitCategory.entries
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        items(chips) { category ->
            val colors = NimbraTheme.colors
            val isSelected = category == state.split
            val unread = state.unreadCount(category)
            Row(
                Modifier
                    .background(if (isSelected) colors.surfaceSelected else colors.surfaceHover, CircleShape)
                    .border(1.dp, if (isSelected) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle, CircleShape)
                    .clickable(role = Role.Tab) { onSplit(category) }
                    .semantics { selected = isSelected }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(category.title()),
                    style = NimbraTextStyle.SubheadMedium.style,
                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                )
                if (unread > 0) {
                    Text("$unread", style = NimbraTextStyle.Caption.style, color = if (isSelected) colors.accent else colors.textTertiary)
                }
            }
        }
    }
}

/** The whole Inbox (null) or a category's name. */
fun SplitCategory?.title(): Int = when (this) {
    null -> R.string.inbox
    SplitCategory.PRIMARY -> R.string.split_primary
    SplitCategory.UPDATES -> R.string.split_updates
    SplitCategory.PROMOTIONS -> R.string.split_promotions
    SplitCategory.SOCIAL -> R.string.split_social
}
