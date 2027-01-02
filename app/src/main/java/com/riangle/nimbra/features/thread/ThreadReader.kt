package com.riangle.nimbra.features.thread

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.features.mailboxes.groups
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxType
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.ListEntry
import com.riangle.nimbra.model.ReadingOrder
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.groupsBySender
import com.riangle.nimbra.model.listingKey
import com.riangle.nimbra.model.loadMoreMailbox
import com.riangle.nimbra.model.members
import com.riangle.nimbra.model.threads
import kotlinx.coroutines.flow.first

/** Where the conversations around an open one come from. */
sealed interface ReadingSource {
    data class InList(val list: ListChoice) : ReadingSource
    data object Search : ReadingSource
}

/**
 * A conversation opened over a list, and from it the ones above and below (iOS: ThreadReader):
 * the arrows of its top bar, and the next one after Done when Settings say so
 * ([com.riangle.nimbra.model.AfterHandling]). They take its place in the same page, so Back
 * always goes to the list.
 *
 * [source] is null where they are not gone through: one waiting in Gatekeeper is answered.
 * [select] shows another one where the layout holds the one open (beside the list, or over
 * Search); null where the page keeps it itself.
 */
@Composable
fun ThreadReader(
    model: AppModel,
    state: AppState,
    key: ThreadKey,
    source: ReadingSource?,
    select: ((ThreadKey) -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    onGone: (() -> Unit)? = null,
    onAnswer: ((accept: Boolean) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val place = rememberSaveable(saver = ReaderPlace.Saver) { ReaderPlace() }
    val shown = if (select == null) place.stepped ?: key else key
    place.shown = shown
    DisposableEffect(place) {
        place.isOnScreen = true
        onDispose { place.isOnScreen = false }
    }

    val listed = remember(state, source) { source?.let { state.readingOrder(it) }.orEmpty() }
    LaunchedEffect(listed) { place.order = place.order.updated(listed) }

    // Near the end of what is listed: the page after it, so Next goes on.
    LaunchedEffect(shown, source) {
        val choice = (source as? ReadingSource.InList)?.list ?: return@LaunchedEffect
        val listing = model.state.value.listingKey(choice) ?: return@LaunchedEffect
        // Waits for what would make it give up: a page on its way, and in a list of every
        // account, one being fetched again.
        val now = model.state.first { now ->
            now.listings[listing].let { it == null || !(it.isLoadingMore || listing.isEveryAccount && it.isRefreshing) }
        }
        if (now.openGroup?.key == listing || now.listings[listing]?.nextPage == null) return@LaunchedEffect
        if (place.order.updated(now.readingOrder(source)).remaining(shown) < PAGE_AHEAD) model.loadMoreMailbox(listing)
    }

    val steps = if (source == null) null else {
        val (previous, next) = place.order.neighbours(shown) { state.thread(it) != null }
        ThreadSteps(previous, next) { to, direction ->
            // Asked twice (the thread leaving its list, and the action's end), or after it was
            // closed: once is enough.
            if (!place.isOnScreen || place.shown != shown) return@ThreadSteps
            if (select != null) {
                select(to)
            } else {
                place.arrival = direction
                place.stepped = to
            }
        }
    }
    key(shown) {
        ThreadScreen(
            model = model,
            state = state,
            key = shown,
            leading = leading,
            steps = steps,
            arrival = place.arrival,
            onGone = onGone,
            onAnswer = onAnswer,
            onBack = onBack,
        )
    }
}

/** How few conversations are left below when the list's next page is asked for. */
private const val PAGE_AHEAD = 3

/** Where a [ThreadReader] is: the one gone to from the one opened, and those around it. */
private class ReaderPlace {
    var stepped by mutableStateOf<ThreadKey?>(null)
    var arrival by mutableStateOf<ThreadSteps.Direction?>(null)
    var order by mutableStateOf(ReadingOrder())

    /** The one on screen, for a step asked from one already left. */
    var shown: ThreadKey? = null
    var isOnScreen = true

    companion object {
        /** How many either side are kept while the app is closed: the saved state is small. */
        private const val KEPT = 40

        /** Account and thread ids in turn: the one gone to (empty for none), then the order. */
        val Saver = Saver<ReaderPlace, ArrayList<String>>(
            save = { place ->
                val around = place.shown?.let { place.order.around(it, KEPT).keys }.orEmpty()
                ArrayList<String>().apply {
                    add(place.stepped?.accountId.orEmpty())
                    add(place.stepped?.threadId.orEmpty())
                    for (key in around) {
                        add(key.accountId)
                        add(key.threadId)
                    }
                }
            },
            restore = { saved ->
                val keys = saved.chunked(2) { (account, thread) -> ThreadKey(account, thread) }
                ReaderPlace().apply {
                    stepped = keys.first().takeIf { it.threadId.isNotEmpty() }
                    order = ReadingOrder(keys.drop(1))
                }
            },
        )
    }
}

internal fun AppState.readingOrder(source: ReadingSource): List<ThreadKey> = when (source) {
    is ReadingSource.InList -> readingOrder(source.list)
    ReadingSource.Search -> search.results.mapNotNull { row -> row.accountId?.let { ThreadKey(it, row.id) } }
}

/**
 * The threads of [list] from top to bottom, as its page sets them out: starred first when the
 * Inbox is, Snoozed by when they come back. A sender group's row opens a page of its own, so it
 * is stepped over; in that page, the threads are the group's.
 */
internal fun AppState.readingOrder(list: ListChoice): List<ThreadKey> {
    val listing = listingKey(list) ?: return emptyList()
    fun key(row: ThreadRow) = ThreadKey(row.accountId ?: listing.accountId, row.id)
    openGroup?.takeIf { groupsBySender && it.key == listing }?.let { open ->
        return members(open.sender, listing, openGroupRows).map(::key)
    }
    val entries = entries(listing, threads(list))
    val grouped = entries.filterIsInstance<ListEntry.Group>().map { key(it.thread) }.toSet()
    val rows = entries.map { it.thread }
    val laidOut = if (list == ListChoice.Inbox) {
        val layout = ThreadGroup.inbox(rows, starredFirst = inboxType == InboxType.StarredFirst)
        layout.starred.orEmpty() + layout.groups.flatMap { it.threads }
    } else {
        groups(this, listing, rows).flatMap { it.threads }
    }
    return laidOut.map(::key).filter { it !in grouped }
}
