package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.Listing
import com.riangle.nimbra.model.ListingKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/**
 * The foot of a list with more to load: the next page comes while it is on screen, one after
 * another as long as they bring rows ([rows] is how many the list has). A page that brings
 * none, all of it in groups ([grouped]), is the last until a scroll; one that failed offline
 * comes once back online. (iOS: ListEnd.swift.)
 */
@Composable
internal fun ListEnd(
    key: ListingKey?,
    listing: Listing,
    rows: Int,
    grouped: Boolean,
    isOffline: Boolean,
    list: LazyListState,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scrolls by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, list) {
        // The scroll that brought it on screen is not counted.
        snapshotFlow { list.isScrollInProgress }.drop(1).collect { if (it) scrolls++ }
    }
    val place by rememberUpdatedState(listing.endPlace(rows, scrolls, grouped, isOffline))
    val asked = remember(key) { mutableStateOf<ListEndPlace?>(null) }
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(key) { loadAtListEnd(snapshotFlow { place }, asked) { load() } }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (place.isResting(asked.value)) {
            // As tall as the spinner.
            Box(Modifier.height(40.dp))
        } else {
            CircularProgressIndicator(color = NimbraTheme.colors.accent)
        }
    }
}

/**
 * What a page is asked for at, once each: the rows above, and the scrolls since the end showed.
 * Without groups, the page and how much is loaded too: one the Unread filter hides all of
 * brings no row, and the next one may.
 */
internal data class ListEndPlace(
    val rows: Int,
    val scrolls: Int,
    val page: String? = null,
    val loaded: Int = 0,
    /** Once the connection is back, it asks again. */
    val isOffline: Boolean = false,
)

/** Where the next page is due; null with one on its way. */
internal fun Listing.endPlace(rows: Int, scrolls: Int, grouped: Boolean, isOffline: Boolean): ListEndPlace? = when {
    isLoadingMore || isRefreshing -> null
    grouped -> ListEndPlace(rows, scrolls, isOffline = isOffline)
    else -> ListEndPlace(rows, scrolls, nextPage, threads.size, isOffline)
}

/** Whether nothing is on its way: the page was [asked] for here, and none comes until the place changes. */
internal fun ListEndPlace?.isResting(asked: ListEndPlace?): Boolean = this != null && this == asked

/** Loads a page at each new place of [places]; [asked] is the last one it did so at. */
internal suspend fun loadAtListEnd(
    places: Flow<ListEndPlace?>,
    asked: MutableState<ListEndPlace?> = mutableStateOf(null),
    load: () -> Unit,
) {
    places.collectLatest { place ->
        if (place == null || place == asked.value) return@collectLatest
        // The connection went as the page was asked for: not a reason to ask again.
        if (place.isOffline && place.copy(isOffline = false) == asked.value) {
            asked.value = place
            return@collectLatest
        }
        // The rows a page brought push the end out of sight first.
        delay(100)
        asked.value = place
        load()
    }
}
