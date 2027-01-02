package com.riangle.nimbra.features.search

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.inbox.ThreadSwipes
import com.riangle.nimbra.features.thread.openFile
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.FoundFile
import com.riangle.nimbra.model.RecentSearch
import com.riangle.nimbra.model.SearchAsk
import com.riangle.nimbra.model.SearchFilters
import com.riangle.nimbra.model.SearchShelf
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.attachmentFile
import com.riangle.nimbra.model.clearRecentSearches
import com.riangle.nimbra.model.find
import com.riangle.nimbra.model.findMore
import com.riangle.nimbra.model.findPeople
import com.riangle.nimbra.model.forgetSearch
import com.riangle.nimbra.model.keepSearch
import com.riangle.nimbra.model.loadRecentSearches
import com.riangle.nimbra.model.loadSearchHub
import com.riangle.nimbra.model.openDraft
import com.riangle.nimbra.model.prepareToOpen
import com.riangle.nimbra.model.removeAttachmentFiles
import com.riangle.nimbra.model.searchAgain
import com.riangle.nimbra.model.searchOnly
import com.riangle.nimbra.model.searchOpened
import com.riangle.nimbra.model.searchQuery
import com.riangle.nimbra.model.searchedAccounts
import com.riangle.nimbra.model.showLocalMatches
import com.riangle.nimbra.model.shownRecentSearches
import com.riangle.nimbra.model.takeSearchRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Search (iOS: SearchView): the field at the top and everything under it. Before anything is
 * typed, a shelf for each sort of thing at hand ([SearchHubView]): people, files, drafts, the
 * mail read last. Once something is, the people and files that match come first, then the mail,
 * the newest first: what the phone has listed at once, and the server's merged in. It looks in
 * the account shown (every one of the Space with [everyAccount], from All inboxes) unless
 * another is picked, and leaves Trash and Spam out unless their chip is on. Find related opens
 * it with its search ([com.riangle.nimbra.model.SearchState.request]).
 *
 * Back leaves the shelf or the search first, then Search. [isCovered]: a thread is open over it
 * (tablet, foldable), which back closes.
 */
@Composable
fun SearchScreen(
    model: AppModel,
    state: AppState,
    everyAccount: Boolean,
    swipes: ThreadSwipes,
    onOpen: (ThreadKey) -> Unit,
    onBack: () -> Unit,
    isCovered: Boolean = false,
) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var isTyping by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    // From its start in another Space: what was looked for in one is never asked of the other's provider.
    var place by rememberSaveable(state.activeSpace, stateSaver = remember(model) { SearchPlace.saver(model) }) {
        val request = state.search.request
        mutableStateOf(SearchPlace(query = request?.query.orEmpty(), isHidden = request?.isKept == false))
    }

    /** Another search, or another shelf: from its start again. */
    fun go(to: SearchPlace) {
        // A search that is not kept stays so, whatever is added to it, until the field is emptied.
        place = if (to.query.isEmpty()) to.copy(isHidden = false) else to
        swipes.openRow.value = null
        list.requestScrollToItem(0)
    }

    fun keep() {
        if (!place.isHidden) model.keepSearch(place.query, place.filters)
    }

    // Once as it opens, not when a thread opened from it closes: what was picked since stays.
    var isOpened by rememberSaveable { mutableStateOf(false) }
    // Where it looks, kept for when Android closed the app meanwhile.
    var searchesAll by rememberSaveable { mutableStateOf(everyAccount) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.search.isOpen, state.search.everyAccount, state.search.account) {
        if (!state.search.isOpen) return@LaunchedEffect
        searchesAll = state.search.everyAccount
        account = state.search.account
    }
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    LaunchedEffect(Unit) {
        if (!isOpened) {
            model.searchOpened(everyAccount)
        } else if (!state.search.isOpen) {
            model.searchOpened(searchesAll)
            account?.takeIf { id -> state.spaceAccounts.any { it.id == id } }?.let(model::searchOnly)
        }
        // The keyboard stays down, so the shelves show; a hardware one covers nothing.
        if (!isOpened && hasKeyboard && place.isAtStart) focus.requestFocus()
        isOpened = true
        model.loadRecentSearches()
    }
    // Find related: its search alone, opened with it or taken in while open.
    LaunchedEffect(state.search.request) {
        val request = state.search.request ?: return@LaunchedEffect
        go(SearchPlace(query = request.query, isHidden = !request.isKept))
        model.takeSearchRequest()
    }

    val ask = SearchAsk(place.query, place.filters, state.searchedAccounts)
    LaunchedEffect(ask, state.search.again, state.search.isOpen) {
        val search = model.state.value.search
        // Back from a result: its list is still there.
        if (!search.isOpen || search.answered == ask) return@LaunchedEffect
        // The phone's matches at once; the server once typing pauses.
        model.showLocalMatches(place.query, place.filters)
        delay(TYPING_PAUSE_MS)
        // Another Space was shown meanwhile: these words are not for its accounts.
        if (model.state.value.searchedAccounts != ask.accounts) return@LaunchedEffect
        model.find(place.query, place.filters)
    }
    // Back online: the accounts that could not be asked are, again.
    var wasOffline by remember { mutableStateOf(state.isOffline) }
    LaunchedEffect(state.isOffline) {
        if (wasOffline && !state.isOffline && state.search.failed.isNotEmpty() && !state.search.isFinding) model.searchAgain()
        wasOffline = state.isOffline
    }
    // The person being chosen, or called what is searched, unless it is already about someone.
    val typedForPeople = when (place.shelf) {
        SearchShelf.People, SearchShelf.Senders -> place.shelfWords
        SearchShelf.Files, SearchShelf.Drafts, SearchShelf.Read -> ""
        null -> if (place.filters.who == null) place.query else ""
    }
    LaunchedEffect(typedForPeople) { model.findPeople(typedForPeople) }
    // The shelves, as Search opens and once what was opened over it closes.
    val isShown = !isCovered && state.composer == null
    LaunchedEffect(state.searchedAccounts, state.spaceLandings, state.search.again, isShown) { if (isShown) model.loadSearchHub() }

    // Files

    var opening by remember { mutableStateOf<String?>(null) }
    val handed = remember { mutableSetOf<ThreadKey>() }
    DisposableEffect(Unit) { onDispose { handed.forEach(model::removeAttachmentFiles) } }

    /** Downloads a file and opens it in another app, as from its mail. One at a time. */
    fun openFile(file: FoundFile) {
        if (opening != null) return
        opening = file.id
        handed += file.thread
        scope.launch {
            try {
                model.attachmentFile(file.attachment, file.thread)?.let { openFile(context, it, file.attachment.mime) }
            } finally {
                opening = null
            }
        }
    }

    // Picking

    fun openThread(key: ThreadKey) {
        // A result was opened: this search was worth making.
        if (place.shelf == null) keep()
        focusManager.clearFocus()
        swipes.openRow.value = null
        model.prepareToOpen(key)
        onOpen(key)
    }

    fun choose(who: SearchFilters.Who, query: String) {
        focusManager.clearFocus()
        go(place.copy(query = query, filters = place.filters.copy(who = who), shelf = null, shelfWords = ""))
    }

    /** What was typed for From, as it is. */
    fun pickTyped() {
        val typed = place.shelfWords.replace("\"", "").trim()
        if (typed.isNotEmpty()) choose(SearchFilters.Who.from(typed), place.query)
    }

    /**
     * Someone: only the mail from them for the From filter, else all the mail exchanged with
     * them, in place of what was typed to find them. Nothing changes for one that cannot be
     * searched for.
     */
    fun pick(person: FoundPerson) {
        val isSender = place.shelf == SearchShelf.Senders
        scope.launch {
            val words = model.searchQuery(person) ?: return@launch
            if (isSender) {
                choose(SearchFilters.Who.from(person.address, person.name), place.query)
            } else {
                choose(SearchFilters.Who(person.name, person.address, isAnyDirection = true, query = words), "")
            }
        }
    }

    fun run(search: RecentSearch) {
        focusManager.clearFocus()
        go(SearchPlace(query = search.words, filters = search.filters))
        model.keepSearch(search.words, search.filters)
    }

    /** One step back: from a shelf or the results to the shelves, then out of Search. */
    fun back() {
        when {
            place.isAtStart -> onBack()
            place.shelf != null -> go(place.copy(shelf = null, shelfWords = ""))
            else -> go(SearchPlace())
        }
        focusManager.clearFocus()
    }
    BackHandler(!place.isAtStart && !isCovered) { back() }

    // A notice (Undo after a swipe) shows at the foot, where the keyboard would cover it.
    LaunchedEffect(state.toast?.id) { if (state.toast != null) keyboard?.hide() }
    // Scrolling puts the keyboard away; the field stays the one typed in, so nothing moves.
    val hidesKeyboard = remember(keyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) keyboard?.hide()
                return Offset.Zero
            }
        }
    }

    val title = stringResource(R.string.search)
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bgList)
            .semantics { paneTitle = title }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = ContentWidth).fillMaxSize()) {
            val shelf = place.shelf
            SearchBar(
                text = if (shelf == null) place.query else place.shelfWords,
                onTextChange = { go(if (shelf == null) place.copy(query = it) else place.copy(shelfWords = it)) },
                prompt = prompt(state, shelf),
                place = shelf?.title(),
                isBusy = shelf == null && state.search.isFinding,
                focus = focus,
                onFocus = { isTyping = it },
                onBack = ::back,
                onSearch = {
                    if (shelf == SearchShelf.Senders) pickTyped() else if (shelf == null) keep()
                    focusManager.clearFocus()
                },
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
            )
            if (shelf == null) {
                val recents = state.shownRecentSearches
                AnimatedVisibility(isTyping && place.isAtStart && recents.isNotEmpty()) {
                    SearchRecents(recents, run = ::run, remove = model::forgetSearch, clear = model::clearRecentSearches)
                }
                // Ready from the first tap on the field: a filter alone is a search too.
                AnimatedVisibility(isTyping || !place.isAtStart || place.filters != SearchFilters()) {
                    SearchChips(
                        state = state,
                        filters = place.filters,
                        onFilters = { go(place.copy(filters = it)) },
                        onAccount = { go(place); model.searchOnly(it) },
                        pickSender = {
                            go(place.copy(shelf = SearchShelf.Senders, shelfWords = ""))
                            focus.requestFocus()
                        },
                    )
                }
            }
            Box(Modifier.weight(1f).clipToBounds().nestedScroll(hidesKeyboard)) {
                val files = FileActions(opening, open = ::openFile, showMail = { openThread(it.thread) })
                when {
                    shelf != null -> SearchShelfView(
                        state = state, shelf = shelf, words = place.shelfWords, list = list, files = files,
                        pick = ::pick, pickTyped = ::pickTyped, openDraft = model::openDraft, openThread = ::openThread,
                    )
                    place.isAtStart -> SearchHubView(
                        state = state, files = files, see = { go(place.copy(shelf = it, shelfWords = "")) },
                        pick = ::pick, openDraft = model::openDraft, openThread = ::openThread,
                    )
                    else -> SearchResults(
                        state = state,
                        ask = ask,
                        list = list,
                        files = files,
                        swipes = swipes,
                        pick = ::pick,
                        pickSender = { choose(SearchFilters.Who.from(it.address, it.name), place.query) },
                        openThread = ::openThread,
                        // On its own: the row that asks leaves the list as it does.
                        more = { scope.launch { model.findMore(ask.typed, ask.filters) } },
                        retry = model::searchAgain,
                        searchAnywhere = { go(place.copy(filters = place.filters.copy(anywhere = true))) },
                        searchEveryAccount = { model.searchOnly(null) },
                    )
                }
            }
        }
    }
}

/** The wait after the last letter before the server is asked. */
private const val TYPING_PAUSE_MS = 350L

/** The widest a row reads well, on a tablet. */
private val ContentWidth = 840.dp

/** Where Search is: what is typed, what it is narrowed to, and the shelf open in full. */
@Serializable
internal data class SearchPlace(
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    /** The one shelf shown in full, and what is typed to look in it: [query] waits meanwhile. */
    val shelf: SearchShelf? = null,
    val shelfWords: String = "",
    /** The search came from mail that is to leave no trace ([SearchRequest.isKept]): it is not kept. */
    val isHidden: Boolean = false,
) {
    /** The shelves, all in sight: back leaves Search. */
    val isAtStart: Boolean get() = shelf == null && query.isBlank() && filters.isEmpty

    companion object {
        /**
         * Android writes what is saved here to disk, unsealed. A search that is not kept stays in
         * the app's memory alone: still there back from a result, gone once Android closed the app.
         */
        fun saver(model: AppModel) = Saver<SearchPlace, String>(
            save = { place ->
                val written = Json.encodeToString(serializer(), place)
                model.hiddenSearch = written.takeIf { place.isHidden }
                if (place.isHidden) "" else written
            },
            restore = { saved ->
                val written = saved.ifEmpty { model.hiddenSearch }
                if (written == null) SearchPlace() else Json.decodeFromString(serializer(), written)
            },
        )
    }
}

@Composable
private fun prompt(state: AppState, shelf: SearchShelf?): String = when (shelf) {
    SearchShelf.People, SearchShelf.Senders -> stringResource(R.string.search_name_or_address)
    SearchShelf.Files, SearchShelf.Drafts, SearchShelf.Read -> stringResource(R.string.search)
    null -> {
        val accounts = state.searchedAccounts
        val only = accounts.singleOrNull()?.let(state::account)
        when {
            accounts.size > 1 -> stringResource(R.string.search_all_accounts)
            only != null -> stringResource(R.string.search_in, only.email)
            else -> stringResource(R.string.search_mail)
        }
    }
}

@Composable
internal fun SearchShelf.title(): String = stringResource(
    when (this) {
        SearchShelf.People -> R.string.category_people
        SearchShelf.Files -> R.string.files
        SearchShelf.Drafts -> R.string.mailbox_drafts
        SearchShelf.Read -> R.string.search_recently_read
        SearchShelf.Senders -> R.string.detail_from
    },
)
