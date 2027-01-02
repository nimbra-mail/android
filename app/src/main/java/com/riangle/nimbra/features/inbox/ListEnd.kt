package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.Listing
import com.riangle.nimbra.model.ListingKey
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * The foot of a list with more to load: the next page comes while it is on screen, one after
 * another as long as they bring rows ([rows] is how many the list has). A page that brings
 * none, all of it in groups ([grouped]), is the last until a scroll. One that did not come
 * [offline] is asked for again once the connection is back. (iOS: ListEnd.swift.)
 */
@Composable
internal fun ListEnd(
    key: ListingKey?,
    listing: Listing,
    rows: Int,
    grouped: Boolean,
    list: LazyListState,
    offline: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scrolls by remember(key) { mutableIntStateOf(0) }
    val isOffline by rememberUpdatedState(offline)
    LaunchedEffect(key, list) {
        countRetries(snapshotFlow { list.isScrollInProgress }, snapshotFlow { isOffline }) { scrolls++ }
    }
    val place by rememberUpdatedState(listing.endPlace(rows, scrolls, grouped))
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(key) { loadAtListEnd(snapshotFlow { place }) { load() } }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = NimbraTheme.colors.accent)
    }
}

/** Calls [again] at each scroll, and each time the connection comes back, once the end is on screen. */
internal suspend fun countRetries(scrolling: Flow<Boolean>, offline: Flow<Boolean>, again: () -> Unit): Unit = coroutineScope {
    // The scroll that brought it on screen is not counted.
    launch { scrolling.drop(1).collect { if (it) again() } }
    launch { offline.drop(1).collect { if (!it) again() } }
}

/**
 * What a page is asked for at, once each: the rows above, and the scrolls since the end showed
 * (the connection coming back counts as one).
 * Without groups, the page and how much is loaded too: one the Unread filter hides all of
 * brings no row, and the next one may.
 */
internal data class ListEndPlace(val rows: Int, val scrolls: Int, val page: String? = null, val loaded: Int = 0)

/** Where the next page is due; null with one on its way. */
internal fun Listing.endPlace(rows: Int, scrolls: Int, grouped: Boolean): ListEndPlace? = when {
    isLoadingMore || isRefreshing -> null
    grouped -> ListEndPlace(rows, scrolls)
    else -> ListEndPlace(rows, scrolls, nextPage, threads.size)
}

/** Loads a page at each new place of [places]. */
internal suspend fun loadAtListEnd(places: Flow<ListEndPlace?>, load: () -> Unit) {
    var asked: ListEndPlace? = null
    places.collectLatest { place ->
        if (place == null || place == asked) return@collectLatest
        // The rows a page brought push the end out of sight first.
        delay(100)
        asked = place
        load()
    }
}
