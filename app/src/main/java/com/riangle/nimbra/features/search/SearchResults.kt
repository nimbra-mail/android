package com.riangle.nimbra.features.search

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.LocalAccountStripes
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PillButton
import com.riangle.nimbra.design.RowPill
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.design.WarningCard
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.features.inbox.ThreadSwipes
import com.riangle.nimbra.features.inbox.rowActions
import com.riangle.nimbra.features.mailboxes.ThreadRowMenu
import com.riangle.nimbra.features.mailboxes.icon
import com.riangle.nimbra.features.mailboxes.rowMenuItems
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.FoundFile
import com.riangle.nimbra.model.RecentSearch
import com.riangle.nimbra.model.SearchAnywhere
import com.riangle.nimbra.model.SearchAsk
import com.riangle.nimbra.model.SearchWords
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.canSnooze
import com.riangle.nimbra.model.isListedInInbox
import com.riangle.nimbra.model.isOwnAddress
import com.riangle.nimbra.model.key
import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.place
import com.riangle.nimbra.model.searchedAccounts
import com.riangle.nimbra.model.shownHub

/**
 * What a search found, from the field down (iOS: SearchResults): the people it is from, the
 * files, then the mail, newest first, more as the list is scrolled.
 */
@Composable
internal fun SearchResults(
    state: AppState,
    ask: SearchAsk,
    list: LazyListState,
    files: FileActions,
    swipes: ThreadSwipes,
    /** Someone called what is typed: all the mail with them, in place of it. */
    pick: (FoundPerson) -> Unit,
    /** Someone the results are from: those from them alone. */
    pickSender: (FoundPerson) -> Unit,
    openThread: (ThreadKey) -> Unit,
    more: () -> Unit,
    retry: () -> Unit,
    searchAnywhere: () -> Unit,
    searchEveryAccount: () -> Unit,
) {
    val search = state.search
    val asksServer = SearchWords.asksServer(ask.typed, ask.filters)
    val isAnswered = search.answered == ask
    // Those an account that failed still has wait for Try again.
    val hasMore = search.nextPages.keys.any { it !in search.failed }
    val senders = remember(search.results, state.allAccounts) { senders(state) }
    val faces = remember(senders, search.people, ask) { faces(state, ask, senders) }
    val counts = if (isAnswered && !search.isFinding && !hasMore) senders.associate { (person, count) -> person.address.lowercase() to count } else emptyMap()
    val found = remember(state.shownHub, ask, state.opened, state.listings) { files(state, ask) }
    val named = search.people.map { it.address }.toSet()
    val exchanged = stringResource(R.string.search_person_hint)
    val fromThem = stringResource(R.string.search_mail_from_them)

    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
    ) {
        // Always there, so what comes in over the mail keeps the list at its top.
        item(key = "top") {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(8.dp))
                if (faces.isNotEmpty()) {
                    SearchFaces(state, faces, hint = { if (it.address in named) exchanged else fromThem }, counts = counts, size = 46.dp) {
                        if (it.address in named) pick(it) else pickSender(it)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (found.isNotEmpty()) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(found, key = { it.id }) { SearchFilePill(it, files) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (search.failed.isNotEmpty() && !search.isFinding) Missed(state, retry)
            }
        }
        items(search.results, key = { "${it.accountId}/${it.id}" }, contentType = { "row" }) { row ->
            ResultRow(state, row, swipes, Modifier.animateItem()) { openThread(row.key) }
        }
        item(key = "status") {
            when {
                search.isFinding || (!isAnswered && asksServer) -> Finding(state)
                hasMore -> {
                    LaunchedEffect(search.nextPage) { more() }
                    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) { Wheel() }
                }
                SearchWords.awaitsValue(ask.typed) -> Hint(stringResource(R.string.search_type_value))
                !asksServer -> Hint(stringResource(R.string.search_type_one_more))
                search.results.isEmpty() && search.failed.isEmpty() -> SearchNothing(
                    searched = RecentSearch(ask.typed, ask.filters).title(),
                    searchAnywhere = searchAnywhere.takeUnless { ask.filters.anywhere || SearchAnywhere.isIn(ask.typed) },
                    searchEveryAccount = searchEveryAccount.takeIf { ask.accounts.size == 1 && state.spaceAccounts.size > 1 },
                )
            }
        }
    }
}

/** Everyone the results are from, most mail first, with how many: not the user. */
private fun senders(state: AppState): List<Pair<FoundPerson, Int>> = state.search.results
    .filter { !it.senderAddress.isNullOrEmpty() && !state.isOwnAddress(it.senderAddress.orEmpty()) }
    .groupBy { it.senderAddress.orEmpty().lowercase() }
    .map { (_, rows) -> FoundPerson(rows.first().sender, rows.first().senderAddress.orEmpty(), "", false) to rows.size }
    .sortedWith(compareByDescending<Pair<FoundPerson, Int>> { it.second }.thenBy { it.first.address })

/**
 * The people called what is typed, then those the results are from. None once someone is chosen,
 * or when a single sender would change nothing.
 */
private fun faces(state: AppState, ask: SearchAsk, senders: List<Pair<FoundPerson, Int>>): List<FoundPerson> {
    if (ask.filters.who != null) return emptyList()
    val named = state.search.people
    val all = (named + senders.map { it.first }).distinctBy { it.address.lowercase() }
    return if (named.isEmpty() && all.size < 2) emptyList() else all.take(10)
}

/** The files at hand that match what is typed, or who it is about. */
private fun files(state: AppState, ask: SearchAsk): List<FoundFile> {
    val words = ask.typed.trim()
    val filters = ask.filters
    if ((words.length < 2 && filters.who == null) || ':' in words) return emptyList()
    val start = filters.age?.let { System.currentTimeMillis() - it.days * 86_400_000L } ?: 0
    return state.shownHub.files.asSequence()
        .filter { it.matches(words) && it.timestampMs >= start }
        .filter { !filters.isUnread || state.thread(it.thread)?.unread == true }
        .filter { file -> filters.who?.let { file.from.address.contains(it.address, true) || file.from.name.contains(it.address, true) } != false }
        .take(8).toList()
}

/**
 * A mail Search found: it opens its thread, swipes and has the menu of the lists' rows, for the
 * mailbox it is in, and says where that is when it is not the inbox.
 */
@Composable
private fun ResultRow(state: AppState, row: ThreadRow, swipes: ThreadSwipes, modifier: Modifier, open: () -> Unit) {
    val key = row.key
    // Mail in the inbox says so: with no label at all, it is archived.
    val mailbox = row.place ?: if (state.isListedInInbox(key)) Mailbox.Inbox else Mailbox.Done
    val swiped = swipes.row(row, key, mailbox, state.canSnooze(key))
    val menu = rowMenuItems(state, row, key, mailbox, swipes.menu)
    var isMenuOpen by remember { mutableStateOf(false) }
    val labels = state.labelNames(row, key.accountId)
    // A shared mailbox's says which one, whatever folder it is in there.
    val shared = state.sharedFolders[key.accountId]?.firstOrNull { it.id in row.labels }
    val place = row.place?.takeIf { it != Mailbox.Inbox }
    SwipeActionsRow(
        id = ThreadSwipes.key(key),
        openRow = swipes.openRow,
        leading = swiped.leading,
        trailing = swiped.trailing,
        fullSwipeLeading = swiped.fullSwipeLeading,
        fullSwipeTrailing = swiped.fullSwipeTrailing,
        // The row offers them to TalkBack, with its menu's.
        announcesActions = false,
        modifier = modifier,
    ) {
        Box {
            ThreadRowView(
                row = row,
                onClick = open,
                stripe = if (state.searchedAccounts.size > 1) LocalAccountStripes.current[key.accountId] else null,
                labels = labels,
                labelDot = labels.firstOrNull()?.let { engineColor(state.labelColor(it, key.accountId)) },
                pill = when {
                    shared != null -> RowPill(shared.mailbox, NimbraTheme.colors.accent, NimbraIcon.Users)
                    else -> place?.let { RowPill(it.title(), NimbraTheme.colors.accent, it.icon) }
                },
                onLongClick = { isMenuOpen = true },
                actions = rowActions(menu, swiped.leading + swiped.trailing),
            )
            ThreadRowMenu(isMenuOpen, { isMenuOpen = false }, menu)
        }
    }
}

/** Over the results when an account could not be asked: they are not all there is (iOS: SearchMissed). */
@Composable
private fun Missed(state: AppState, retry: () -> Unit) {
    val names = state.spaceAccounts.filter { it.id in state.search.failed }.map { it.email }
    WarningCard(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, spacing = 2.dp) {
        Text(
            if (state.isOffline || names.isEmpty()) stringResource(R.string.search_offline)
            else stringResource(R.string.search_not_searched, ListFormatter.getInstance().format(names)),
            style = NimbraTextStyle.Subhead.style,
            color = NimbraTheme.colors.textPrimary,
        )
        PillButton(stringResource(R.string.try_again), accent = false, onClick = retry)
    }
}

/** No results: what was not looked in, and a button to look there with the same search (iOS: SearchNothing). */
@Composable
internal fun SearchNothing(searched: String, searchAnywhere: (() -> Unit)? = null, searchEveryAccount: (() -> Unit)? = null) {
    val colors = NimbraTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(R.string.no_results), style = NimbraTextStyle.Headline.style, color = colors.textPrimary, textAlign = TextAlign.Center)
            if (searched.isNotEmpty()) Explained(stringResource(R.string.nothing_matches, searched))
            if (searchAnywhere != null) Explained(stringResource(R.string.search_bins_not_searched))
        }
        Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (searchAnywhere != null) PillButton(stringResource(R.string.search_trash_and_spam_too), accent = true, onClick = searchAnywhere)
            if (searchEveryAccount != null) PillButton(stringResource(R.string.search_all_accounts), accent = searchAnywhere == null, onClick = searchEveryAccount)
        }
    }
}

@Composable
private fun Explained(text: String) = Text(text, style = NimbraTextStyle.Subhead.style, color = NimbraTheme.colors.textTertiary, textAlign = TextAlign.Center)

@Composable
private fun Hint(text: String) = Box(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 16.dp), contentAlignment = Alignment.Center) { Explained(text) }

@Composable
private fun Finding(state: AppState) {
    val isGmailOnly = state.searchedAccounts.all { state.account(it)?.kind == AccountKind.GMAIL }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Wheel()
        Explained(stringResource(if (isGmailOnly) R.string.searching_gmail else R.string.searching))
    }
}

@Composable
private fun Wheel() = CircularProgressIndicator(Modifier.size(18.dp), color = NimbraTheme.colors.textTertiary, strokeWidth = 2.dp)
