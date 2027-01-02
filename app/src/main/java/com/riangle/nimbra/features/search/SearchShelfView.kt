package com.riangle.nimbra.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.LocalAccountStripes
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.SearchShelf
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.hasWords
import com.riangle.nimbra.model.key
import com.riangle.nimbra.model.matches
import com.riangle.nimbra.model.searchedAccounts
import com.riangle.nimbra.model.shownHub

/**
 * One shelf in full, the newest first, narrowed by what is typed in the field (iOS:
 * SearchShelfView). [pickTyped]: From what was typed, as it is (From only).
 */
@Composable
internal fun SearchShelfView(
    state: AppState,
    shelf: SearchShelf,
    words: String,
    list: LazyListState,
    files: FileActions,
    pick: (FoundPerson) -> Unit,
    pickTyped: () -> Unit,
    openDraft: (ThreadKey) -> Unit,
    openThread: (ThreadKey) -> Unit,
) {
    val hub = state.shownHub
    val typed = words.trim()
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp
    if (shelf == SearchShelf.Files) {
        val found = hub.files.filter { it.matches(typed) }
        if (found.isEmpty()) return SearchNothing(typed)
        LazyVerticalGrid(
            GridCells.Adaptive(116.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = foot),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(found, key = { it.id }) { SearchFileCard(state, it, files) }
        }
        return
    }
    val stripes = LocalAccountStripes.current.takeIf { state.searchedAccounts.size > 1 }
    val hint = stringResource(if (shelf == SearchShelf.Senders) R.string.search_mail_from_them else R.string.search_person_hint)
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 8.dp, bottom = foot)) {
        when (shelf) {
            SearchShelf.People, SearchShelf.Senders -> {
                // The people written to last, and with something typed those the accounts know too.
                val near = hub.people.filter { hasWords(typed, listOf(it.name, it.address)) }
                val known = near.map { it.address.lowercase() }.toSet()
                val people = if (typed.isEmpty()) near else near + state.search.people.filter { it.address.lowercase() !in known }
                if (shelf == SearchShelf.Senders && typed.isNotEmpty()) item(key = "typed") { TypedSender(typed, pickTyped) }
                if (people.isEmpty() && shelf == SearchShelf.People) item(key = "none") { SearchNothing(typed) }
                items(people, key = { it.address.lowercase() }) { SearchPerson(state, it, typed, hint) { pick(it) } }
            }
            SearchShelf.Drafts -> {
                val drafts = hub.drafts.filter { it.matches(typed) }
                if (drafts.isEmpty()) item(key = "none") { SearchNothing(typed) }
                items(drafts, key = { "${it.accountId}/${it.id}" }) { draft ->
                    ThreadRowView(draft, onClick = { openDraft(draft.key) }, inDrafts = true, ownCopies = true, stripe = stripes?.get(draft.accountId))
                }
            }
            SearchShelf.Read -> {
                val read = hub.read.filter { it.row.matches(typed) }
                if (read.isEmpty()) item(key = "none") { SearchNothing(typed) }
                items(read, key = { "${it.key.accountId}/${it.key.threadId}" }) { SearchReadRow(it, open = openThread) }
            }
            SearchShelf.Files -> Unit
        }
    }
}

@Composable
private fun TypedSender(typed: String, pick: () -> Unit) {
    val colors = NimbraTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = pick).heightIn(min = 52.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { Icon(NimbraIcon.Search, size = 20.dp, tint = colors.textTertiary) }
        Text(stringResource(R.string.search_from, typed), style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
