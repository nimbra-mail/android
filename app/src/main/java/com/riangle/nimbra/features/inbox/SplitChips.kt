package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.design.ChipLabel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.splitCategories

/** The split inbox's chips: Inbox (all of it) first, then Gmail's categories with their unread counts. */
@Composable
fun SplitChips(state: AppState, onSplit: (SplitCategory?) -> Unit, modifier: Modifier = Modifier) {
    val chips = listOf<SplitCategory?>(null) + state.account?.let { state.splitCategories(it.id) }.orEmpty()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        items(chips) { category ->
            val isSelected = category == state.split
            ChipLabel(
                title = stringResource(category.title()),
                isSelected = isSelected,
                count = state.unreadCount(category),
                modifier = Modifier
                    .clickable(role = Role.Tab) { onSplit(category) }
                    .semantics { selected = isSelected },
            )
        }
    }
}

/** The whole Inbox (null) or a category's name. */
fun SplitCategory?.title(): Int = when (this) {
    null -> R.string.inbox
    SplitCategory.PRIMARY -> R.string.split_primary
    SplitCategory.UPDATES, SplitCategory.SOCIAL -> R.string.split_updates
    SplitCategory.PROMOTIONS -> R.string.split_promotions
}
