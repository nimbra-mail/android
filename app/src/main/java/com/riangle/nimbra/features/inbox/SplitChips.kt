package com.riangle.nimbra.features.inbox

import androidx.annotation.StringRes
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
import com.riangle.nimbra.design.ChipLabel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.inboxSplits
import com.riangle.nimbra.model.namesAsGmail
import com.riangle.nimbra.model.shownSplit

/** The inbox's chips: Inbox (all of it) first, then its categories with their unread counts. */
@Composable
fun SplitChips(state: AppState, onSplit: (InboxSplit?) -> Unit, modifier: Modifier = Modifier) {
    val chips = listOf<InboxSplit?>(null) + state.inboxSplits
    val asGmail = state.namesAsGmail(state.accountId.takeUnless { state.isInboxMerged })
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        items(chips) { category ->
            val isSelected = category == state.shownSplit
            ChipLabel(
                title = stringResource(category.title(asGmail)),
                isSelected = isSelected,
                count = state.unreadCount(category),
                modifier = Modifier
                    .clickable(role = Role.Tab) { onSplit(category) }
                    .semantics { selected = isSelected },
            )
        }
    }
}

/** The whole Inbox (null) or a category's name; [asGmail]: as Gmail names its own ([namesAsGmail]). */
@StringRes
fun InboxSplit?.title(asGmail: Boolean): Int = when (this) {
    null -> R.string.inbox
    InboxSplit.IMPORTANT -> R.string.mailbox_important
    InboxSplit.PRIMARY -> if (asGmail) R.string.split_primary else R.string.category_people
    InboxSplit.UPDATES -> if (asGmail) R.string.split_updates else R.string.category_notifications
    InboxSplit.PROMOTIONS -> if (asGmail) R.string.split_promotions else R.string.category_newsletters
    InboxSplit.OTHER -> R.string.category_other
}
