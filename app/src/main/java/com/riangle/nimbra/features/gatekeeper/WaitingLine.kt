package com.riangle.nimbra.features.gatekeeper

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SenderAvatar
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.waitingPeople

/**
 * Gatekeeper's line at the top of an inbox, while someone waits for an answer: the newest of
 * them ([people], one row each), how many they are, and the way to their list. [ring] parts the
 * faces: the list's background, or none over Inbox zero's sky.
 */
@Composable
fun WaitingLine(people: List<ThreadRow>, onOpen: () -> Unit, modifier: Modifier = Modifier, ring: Color = NimbraTheme.colors.bgList) {
    val colors = NimbraTheme.colors
    // Then the room the first day's title has under a top bar.
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 20.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-9).dp)) {
                for (person in people.take(FACES)) {
                    Box(Modifier.background(ring, CircleShape).padding(2.dp)) {
                        SenderAvatar(person.sender, person.senderAddress.orEmpty(), authenticity = person.authenticity, size = 24.dp)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.gatekeeper), style = NimbraTextStyle.Sender.style, color = colors.textPrimary)
                Text(
                    pluralStringResource(R.plurals.gatekeeper_waiting, people.size, people.size),
                    style = NimbraTextStyle.Subhead.style,
                    color = colors.textTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ListRowChevron()
        }
        HorizontalDivider(color = colors.borderSubtle)
    }
}

/** [WaitingLine] first in an inbox's list, while someone waits; [overSky], Inbox zero is behind it. */
fun LazyListScope.waitingLine(state: AppState, listing: ListingKey?, onOpen: (accountId: String?) -> Unit, overSky: Boolean) {
    val people = state.waitingPeople(listing)
    if (people.isEmpty()) return
    item(key = "gatekeeper", contentType = "gatekeeper") {
        WaitingLine(
            people,
            onOpen = { onOpen(listing?.accountId?.ifEmpty { null }) },
            modifier = Modifier.animateItem(),
            ring = if (overSky) Color.Transparent else NimbraTheme.colors.bgList,
        )
    }
}

/**
 * Keeps an inbox at its top there when [waitingLine] comes in over it, which is read after the
 * mail: a list otherwise stays on the row it showed first, with the line out of sight above.
 */
@Composable
fun KeepsTopForWaitingLine(list: LazyListState, isShown: Boolean) {
    // Before the list is measured with the line in it, where an effect launched is too late.
    DisposableEffect(isShown) {
        if (isShown && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0)
        onDispose {}
    }
}

/** The faces shown at most. */
private const val FACES = 3
