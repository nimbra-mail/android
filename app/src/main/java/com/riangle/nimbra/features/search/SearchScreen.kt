package com.riangle.nimbra.features.search

import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.design.engineColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.LocalAccountStripes
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SearchField
import com.riangle.nimbra.design.SearchTipRow
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.features.inbox.ChromeRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.vouched
import com.riangle.nimbra.model.SearchTip
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.find
import com.riangle.nimbra.model.findMore
import com.riangle.nimbra.model.findPeople
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.searchEveryAccount
import com.riangle.nimbra.model.searchOnly
import com.riangle.nimbra.model.searchQuery
import com.riangle.nimbra.model.searchedAccounts
import com.riangle.nimbra.model.showLocalMatches
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.design.ChipLabel
import com.riangle.nimbra.design.RowPill
import com.riangle.nimbra.features.mailboxes.icon
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.model.place
import com.riangle.nimbra.model.searchedAccount
import com.riangle.nimbra.model.takeSearchRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Search (iOS: SearchView), as the Mac's finder: the account shown, the people the accounts
 * know and the threads the device has listed at once, then the server's (Gmail's search
 * words) merged in, more as the list scrolls. Picking a person searches their mail. The
 * field's clear button empties it; with nothing typed, the search tips (Gmail's search words,
 * which the engine also understands for an account with its own servers). Trash and Spam are
 * left out unless their switch is on (`in:anywhere`), and each result names where it is when
 * that is not the inbox. Find related opens it with its search ([SearchState.request]).
 *
 * With more than one account in the Space, the chips under the field pick where it looks; it
 * opens on all of them with [everyAccount] (from All inboxes), else on the account shown.
 */
@Composable
fun SearchScreen(model: AppModel, state: AppState, everyAccount: Boolean, onOpen: (ThreadKey) -> Unit, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    var query by rememberSaveable { mutableStateOf(state.search.request?.query.orEmpty()) }
    // Trash and Spam are searched too (the Mac's switch of that name).
    var anywhere by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()

    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    // Once as it opens, not when a thread opened from it closes: what was picked since stays.
    var isOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!isOpened && state.search.request == null) model.searchEveryAccount(everyAccount)
        isOpened = true
    }
    // Find related: its search, opened with it or taken in while open.
    LaunchedEffect(state.search.request) {
        val request = state.search.request ?: return@LaunchedEffect
        query = request.query
        model.takeSearchRequest()
    }
    LaunchedEffect(query, anywhere, state.searchedAccounts) {
        // The device's matches and people at once; the server once typing pauses.
        model.showLocalMatches(query)
        model.findPeople(query)
        delay(350)
        model.find(query, anywhere)
    }
    // Scrolling the list puts the keyboard away.
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.collect { if (it) focusManager.clearFocus() }
    }

    Column(Modifier.fillMaxSize().background(colors.bgList).statusBarsPadding().imePadding()) {
        ChromeRow(
            modifier = Modifier.padding(top = 6.dp),
            leading = { GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack) },
            title = { NavTitle(stringResource(R.string.search)) },
        )
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.search_mail),
            clearLabel = stringResource(R.string.search_clear),
            focusRequester = focus,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
        )
        if (state.spaceAccounts.size > 1) {
            SearchScopes(
                accounts = state.spaceAccounts,
                searched = state.searchedAccount,
                onPick = { account -> if (account == null) model.searchEveryAccount(true) else model.searchOnly(account) },
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "anywhere") { AnywhereSwitch(anywhere) { anywhere = it } }
            if (query.isBlank()) {
                tips { query = it.query }
            } else {
                results(state, query, onOpen, onMore = { model.findMore(query, anywhere) }) { person ->
                    // A person from People: their mail. Nothing changes for one that cannot be searched for.
                    scope.launch { model.searchQuery(person)?.let { query = it } }
                }
            }
        }
    }
}

/**
 * The Trash and Spam switch, as a chip over the results (the Mac's search panel has it beside
 * its accounts).
 */
@Composable
private fun AnywhereSwitch(on: Boolean, set: (Boolean) -> Unit) {
    val hint = stringResource(R.string.search_trash_and_spam_too)
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)) {
        ChipLabel(
            title = stringResource(R.string.trash_and_spam),
            isSelected = on,
            icon = NimbraIcon.Trash,
            modifier = Modifier
                .toggleable(value = on, role = Role.Switch, onValueChange = set)
                .semantics { onClick(label = hint) { set(!on); true } },
        )
    }
}

/** The search words, as the Mac's finder lists them. */
private fun LazyListScope.tips(pick: (SearchTip) -> Unit) {
    item(key = "tips") {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.search_tips_header), Modifier.padding(start = 4.dp, top = 10.dp))
            GroupCard {
                SearchTip.entries.forEachIndexed { index, tip ->
                    SearchTipRow(tip.words, stringResource(tip.meaning), onClick = { pick(tip) }, divider = index > 0)
                }
            }
        }
    }
}

private fun LazyListScope.results(
    state: AppState,
    query: String,
    onOpen: (ThreadKey) -> Unit,
    onMore: suspend () -> Unit,
    pick: (com.riangle.nimbra.core.FoundPerson) -> Unit,
) {
    val search = state.search
    if (search.people.isNotEmpty()) {
        item(key = "people-header") { Overline(stringResource(R.string.search_people_header)) }
        item(key = "people") { SearchPeople(search.people, query, state::vouched, pick) }
    }
    if (search.results.isNotEmpty()) {
        item(key = "conversations-header") { Overline(stringResource(R.string.search_conversations_header)) }
        items(search.results, key = { "${it.accountId}/${it.id}" }) { row ->
            val account = row.accountId.orEmpty()
            // Where it is, in the label's place, when that is not the inbox, as the Mac's search shows it.
            // A shared mailbox's says which one, whatever folder it is in there.
            val shared = state.sharedFolders[account]?.firstOrNull { it.id in row.labels }
            val place = row.place?.takeIf { it != Mailbox.Inbox }
            val labels = state.labelNames(row, account)
            ThreadRowView(
                row = row,
                onClick = { onOpen(ThreadKey(account, row.id)) },
                stripe = if (state.searchedAccounts.size > 1) LocalAccountStripes.current[account] else null,
                labels = labels,
                labelDot = labels.firstOrNull()?.let { engineColor(state.labelColor(it, account)) },
                pill = when {
                    shared != null -> RowPill(shared.mailbox, NimbraTheme.colors.accent, NimbraIcon.Users)
                    else -> place?.let { RowPill(it.title(), NimbraTheme.colors.accent, it.icon) }
                },
            )
        }
    }
    // An account that could not be asked is named; what the others found stays.
    if (!search.isFinding) {
        items(state.spaceAccounts.filter { it.id in search.failed }, key = { "failed-${it.id}" }) { account ->
            Text(
                stringResource(R.string.search_failed_in, account.email),
                style = NimbraTextStyle.Footnote.style,
                color = NimbraTheme.colors.textTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 12.dp),
            )
        }
    }
    when {
        search.isFinding -> item(key = "finding") {
            val gmail = state.searchedAccount?.let(state::account)?.kind == AccountKind.GMAIL
            Row(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), color = NimbraTheme.colors.textTertiary, strokeWidth = 2.dp)
                Text(
                    stringResource(if (gmail) R.string.searching_gmail else R.string.searching),
                    style = NimbraTextStyle.Subhead.style,
                    color = NimbraTheme.colors.textTertiary,
                )
            }
        }
        search.nextPage != null -> item(key = "more") {
            LaunchedEffect(search.nextPage) { onMore() }
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(18.dp), color = NimbraTheme.colors.textTertiary, strokeWidth = 2.dp)
            }
        }
        search.results.isEmpty() && search.people.isEmpty() && search.failed.isEmpty() -> item(key = "none") {
            Column(
                Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 60.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.no_results), style = NimbraTextStyle.Headline.style, color = NimbraTheme.colors.textPrimary, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.nothing_matches, query),
                    style = NimbraTextStyle.Subhead.style,
                    color = NimbraTheme.colors.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Overline(title: String) {
    Text(
        title,
        style = NimbraTextStyle.Overline.style,
        color = NimbraTheme.colors.textFaint,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp).semantics { heading() },
    )
}
