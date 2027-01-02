package com.riangle.nimbra.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SenderAvatar
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.DraftPreview
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.ReadThread
import com.riangle.nimbra.model.SearchShelf
import com.riangle.nimbra.model.SenderWords
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.key
import com.riangle.nimbra.model.namesSomeone
import com.riangle.nimbra.model.shownHub
import com.riangle.nimbra.model.shownSender
import com.riangle.nimbra.model.shownSubject

/**
 * Search before anything is typed (iOS: SearchHubView): a shelf for each sort of thing at hand,
 * always in the same order, so each keeps its place; one with nothing in it is left out. The
 * mail read last comes under the others and takes the height they leave.
 */
@Composable
internal fun SearchHubView(
    state: AppState,
    files: FileActions,
    see: (SearchShelf) -> Unit,
    pick: (FoundPerson) -> Unit,
    openDraft: (ThreadKey) -> Unit,
    openThread: (ThreadKey) -> Unit,
) {
    val hub = state.shownHub
    val density = LocalDensity.current
    val exchanged = stringResource(R.string.search_person_hint)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The most height it had: not what the keyboard and the chips leave.
        var room by remember(LocalConfiguration.current.orientation, maxWidth) { mutableIntStateOf(0) }
        val height = constraints.maxHeight
        SideEffect { if (height > room) room = height }
        var othersHeight by remember { mutableIntStateOf(0) }
        var rowHeight by remember { mutableIntStateOf(0) }
        val besides = with(density) { (Gap + HeadingHeight + Foot).roundToPx() }
        // How many rows of the mail read last fit under the others.
        val rows = if (rowHeight == 0) 2 else ((maxOf(room, height) - othersHeight - besides) / rowHeight).coerceAtLeast(2)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 16.dp).navigationBarsPadding()) {
            Column(Modifier.onSizeChanged { othersHeight = it.height }) {
                if (hub.people.isNotEmpty()) {
                    Shelf(SearchShelf.People, hasMore = hub.people.size > 4, see) {
                        SearchFaces(state, hub.people.take(10), hint = { exchanged }, pick = pick)
                    }
                }
                if (hub.files.isNotEmpty()) {
                    Shelf(SearchShelf.Files, hasMore = hub.files.size > 3, see) {
                        val width = 116.dp * density.fontScale.coerceIn(1f, 1.5f)
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(hub.files.take(12), key = { it.id }) { SearchFileCard(state, it, files, Modifier.width(width)) }
                        }
                    }
                }
                if (hub.drafts.isNotEmpty()) {
                    Shelf(SearchShelf.Drafts, hasMore = hub.drafts.size > 1, see) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(hub.drafts.take(8), key = { "${it.accountId}/${it.id}" }) { draft -> DraftCard(draft) { openDraft(draft.key) } }
                        }
                    }
                }
            }
            if (hub.read.isNotEmpty()) {
                Shelf(SearchShelf.Read, hasMore = hub.read.size > rows, see) {
                    for (read in hub.read.take(rows)) SearchReadRow(read, Modifier.onSizeChanged { rowHeight = it.height }, openThread)
                }
            }
        }
    }
}

private val Gap = 18.dp
private val HeadingHeight = 48.dp

/** The space kept under the last row, over the gesture bar. */
private val Foot = 48.dp

@Composable
private fun Shelf(shelf: SearchShelf, hasMore: Boolean, see: (SearchShelf) -> Unit, content: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    val title = shelf.title()
    Column(Modifier.padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (hasMore) {
                val all = stringResource(R.string.search_see_all)
                Row(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { see(shelf) }
                        .heightIn(min = 48.dp)
                        .widthIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(all, Modifier.semantics { contentDescription = "$all, $title" }, style = NimbraTextStyle.SubheadMedium.style, color = colors.accent) }
            }
        }
        content()
    }
}

/** A draft to finish: its subject and how it starts. */
@Composable
private fun DraftCard(draft: ThreadRow, open: () -> Unit) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(17.dp)
    val opens = stringResource(R.string.search_opens_draft)
    val snippet = DraftPreview.ownPart(draft.snippet).ifEmpty { draft.shownSender(drafts = true, words = senderWords()) }
    Row(
        Modifier
            .width(220.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.3f))
            .clip(shape)
            .background(colors.surfaceHover, shape)
            .clickable(role = Role.Button, onClickLabel = opens, onClick = open)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NimbraIcon.Draft, size = 20.dp, tint = colors.accent)
        Column(Modifier.weight(1f)) {
            Text(
                shownSubject(draft.subject, stringResource(R.string.untitled)), style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(snippet, style = NimbraTextStyle.Footnote.style, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A mail read before: who it is from, its subject and when it was opened. */
@Composable
internal fun SearchReadRow(read: ReadThread, modifier: Modifier = Modifier, open: (ThreadKey) -> Unit) {
    val colors = NimbraTheme.colors
    val words = senderWords()
    val row = read.row
    Row(
        modifier.fillMaxWidth().clickable { open(read.key) }.padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.namesSomeone(words)) SenderAvatar(row.sender, row.senderAddress.orEmpty(), authenticity = row.authenticity, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.shownSender(drafts = false, words = words), style = NimbraTextStyle.Sender.style, color = colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(MailDate.short(read.at, stringResource(R.string.yesterday)), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1)
            }
            Text(
                shownSubject(row.subject, stringResource(R.string.untitled)), style = NimbraTextStyle.Subhead.style, color = colors.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun senderWords() = SenderWords(
    me = stringResource(R.string.sender_me), draft = stringResource(R.string.draft), unknownSender = stringResource(R.string.unknown_sender),
)
