package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxFilter
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.nextUnreadSplit
import com.riangle.nimbra.model.shownSplit

/**
 * Beside the list's first heading, what to read next: only the unread mail of the box shown,
 * then, once it is all read, the next box with some (iOS: UnreadLine).
 */
@Composable
fun UnreadLine(state: AppState, onFilter: (InboxFilter) -> Unit, onSplit: (InboxSplit?) -> Unit) {
    val unread = state.unreadCount(state.shownSplit)
    when {
        state.inboxFilter == InboxFilter.Unread -> LineButton(stringResource(R.string.show_all_mail)) { onFilter(InboxFilter.All) }
        unread > 0 -> LineButton(pluralStringResource(R.plurals.see_unread, unread, unread)) { onFilter(InboxFilter.Unread) }
        else -> NextCategoryButton(state, onSplit)
    }
}

/** Opens the first other box with unread mail; nothing when there is none. */
@Composable
private fun NextCategoryButton(state: AppState, onSplit: (InboxSplit?) -> Unit) {
    val next = state.nextUnreadSplit ?: return
    LineButton(stringResource(R.string.next_category, stringResource(next.title), state.unreadCount(next))) { onSplit(next) }
}

/**
 * A list showing only unread mail, all of it read: says so and, where the inbox has boxes
 * ([offersNext]), offers the next one (iOS: NoUnreadMail).
 */
@Composable
fun NoUnreadMail(state: AppState, offersNext: Boolean, onSplit: (InboxSplit?) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.no_unread_mail),
            style = NimbraTextStyle.Footnote.style,
            color = NimbraTheme.colors.textTertiary,
            textAlign = TextAlign.Center,
        )
        if (offersNext) NextCategoryButton(state, onSplit)
    }
}

/** Words that act, level with a heading and tall enough for a finger. */
@Composable
private fun LineButton(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = NimbraTextStyle.Footnote.style,
        color = NimbraTheme.colors.accent,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .wrapContentHeight()
            .padding(horizontal = 12.dp),
    )
}
