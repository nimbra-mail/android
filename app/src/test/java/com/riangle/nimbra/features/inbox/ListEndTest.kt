package com.riangle.nimbra.features.inbox

import androidx.compose.runtime.mutableStateOf
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.FakeEngine
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.groupsBySender
import com.riangle.nimbra.model.loadMoreListing
import com.riangle.nimbra.model.refresh
import com.riangle.nimbra.model.show
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the end of a list, left on screen, loads the next page. */
class ListEndTest {
    private val trash = ListingKey("g1", Mailbox.Trash)
    private val scrolls = MutableStateFlow(0)
    /** A filter shows none of the rows. */
    private var hidesAll = false
    private lateinit var model: AppModel
    private var due: ListEndPlace? = null
    private val asked = mutableStateOf<ListEndPlace?>(null)

    /**
     * Trash with its end on screen, 10 conversations a page. [senders]: how many people a page
     * is from; null: each from someone new.
     */
    private suspend fun TestScope.atTheEnd(pages: Int, senders: Int?, firstFails: Boolean = false, grouped: Boolean = true): FakeEngine {
        val engine = FakeEngine(listOf(gmail))
        val all = (0..pages).map { page ->
            val rows = (0 until 10).map { index ->
                val sender = if (senders == null) "p$page-$index" else "s${index % senders}"
                row("$page-$index", seconds = 10_000L - page * 10 - index).copy(senderAddress = "$sender@example.com")
            }
            ThreadPage(rows, "${page + 1}".takeIf { page < pages })
        }
        engine.cached[trash] = all[0].threads
        engine.pages[trash] = all[0]
        for (page in 1..pages) engine.morePages["$page"] = all[page]
        engine.prefs = engine.prefs.copy(groupBySender = grouped)
        if (firstFails) engine.failingOnce["loadMore"] = NimbraException.Offline()
        model = model(engine, this).also { it.start() }
        model.show(trash)
        backgroundScope.launch { watch(model) }
        settle()
        return engine
    }

    private suspend fun TestScope.watch(model: AppModel) {
        val places = combine(model.state, scrolls) { state, scrolls ->
            state.listings[trash]?.takeIf { it.nextPage != null }?.endPlace(if (hidesAll) 0 else state.entries(trash).size, scrolls, state.groupsBySender, state.isOffline)
                .also { due = it }
        }
        loadAtListEnd(places, asked) { backgroundScope.launch { model.loadMoreListing(trash) } }
    }

    private fun TestScope.settle() {
        advanceTimeBy(5_000)
        runCurrent()
    }

    private fun asked(engine: FakeEngine) = engine.calls.count { it.startsWith("loadMore ") }

    @Test
    fun pagesThatBringRowsFollowOneAnother() = runTest {
        assertEquals(3, asked(atTheEnd(pages = 3, senders = null)))
    }

    @Test
    fun withoutGroupsPagesAFilterHidesFollowOneAnother() = runTest {
        hidesAll = true
        assertEquals(3, asked(atTheEnd(pages = 3, senders = null, grouped = false)))
    }

    @Test
    fun aPageThatAllGoesIntoGroupsIsTheLastUntilAScroll() = runTest {
        val engine = atTheEnd(pages = 8, senders = 5)
        assertEquals(1, asked(engine))
        scrolls.value++
        settle()
        assertEquals(2, asked(engine))
    }

    @Test
    fun aPageThatFailedIsAskedForAgainWithAScroll() = runTest {
        val engine = atTheEnd(pages = 1, senders = null, firstFails = true)
        assertEquals(1, asked(engine))
        scrolls.value++
        settle()
        assertEquals(2, asked(engine))
    }

    /** The page fails offline, and a mail check then gets through, with no scroll. */
    private suspend fun TestScope.askedOnceBackOnline(grouped: Boolean) {
        val engine = atTheEnd(pages = 1, senders = null, firstFails = true, grouped = grouped)
        assertTrue(model.state.value.isOffline)
        assertEquals(1, asked(engine))
        model.refresh(trash)
        settle()
        assertFalse(model.state.value.isOffline)
        assertEquals(2, asked(engine))
    }

    @Test
    fun aPageThatFailedOfflineIsAskedForAgainOnceBackOnline() = runTest { askedOnceBackOnline(grouped = true) }

    @Test
    fun withoutGroupsAPageThatFailedOfflineIsAskedForAgainOnceBackOnline() = runTest { askedOnceBackOnline(grouped = false) }

    @Test
    fun theSpinnerShowsOnlyWhileAPageIsDueOrOnItsWay() {
        val place = ListEndPlace(rows = 10, scrolls = 0)
        assertFalse(place.isResting(asked = null))
        assertFalse(place.copy(scrolls = 1).isResting(asked = place))
        // On its way.
        assertFalse(null.isResting(asked = place))
        assertTrue(place.isResting(asked = place))
    }

    @Test
    fun theSpinnerRestsAfterAPageThatFailedOffline() = runTest {
        atTheEnd(pages = 1, senders = null, firstFails = true)
        assertTrue(due.isResting(asked.value))
    }
}
