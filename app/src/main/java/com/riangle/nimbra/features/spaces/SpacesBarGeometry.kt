package com.riangle.nimbra.features.spaces

import com.riangle.nimbra.design.TabBarMeasures
import kotlin.math.abs
import kotlin.math.max

// The folding Spaces bar's arithmetic, apart from Compose so it can be tested: where everything
// is for how far the bar is open, what is under a finger, and what a touch means. All of it is in
// dp, measured from the bar's start edge (the right one in a right-to-left language), so nothing
// here knows about direction except [logicalX].

/** The bar's measures (Figma: Android/Spaces Bar and the kit's Space Bar Item; iOS: SpacesBar). */
object SpacesBarMeasures {
    val height = TabBarMeasures.height.value
    /** From the screen's sides. */
    val margin = TabBarMeasures.margin.value
    /** Between the folder's capsule and the Spaces. */
    const val gap = 8f
    /** The widest the bar gets (a phone on its side), so its parts stay together. */
    const val maxWidth = 480f
    /** The highlight's distance from the edges, and an item's from the row's ends. */
    const val inset = 4f
    /** A Space in the open row with its glyph alone. */
    const val item = 44f
    const val itemGap = 4f
    /** A Space with its name, at the widest, and the narrowest that still says something. */
    const val named = 168f
    const val leastNamed = 96f
    /** The glyph, its distance from the name, and from the item's sides when it has one. */
    const val glyph = 22f
    const val glyphGap = 8f
    const val itemStart = 14f
    const val itemEnd = 18f
    /** What an item with a name has beside the name itself. */
    const val aroundName = itemStart + glyph + glyphGap + itemEnd
    /** What the mark that the shown Space opens its accounts takes after its name. */
    const val opens = 18f
    /** Search's and Compose's width in the capsule. */
    const val action = 52f
    /** What "+" takes after the last Space, or at the row's end once they overflow. */
    const val add = 48f
    /** The open folder's icon, alone in the circle. */
    const val foldedGlyph = 24f
    /** How far the row can be pulled past its ends. */
    const val stretch = 30f
    /** How far above the bar a finger lets go of the Spaces. */
    const val cancelAbove = 70f
}

internal fun mix(from: Float, to: Float, by: Float): Float = from + (to - from) * by

/** A point's distance from the bar's start edge, for a touch at [x] from its left. */
internal fun logicalX(x: Float, width: Float, isRtl: Boolean): Float = if (isRtl) width - x else x

/** Where something is along the bar, and how much it shows. */
data class BarPlace(val start: Float, val width: Float, val alpha: Float = 1f)

/** What is under a finger. */
sealed interface BarTarget {
    data class Space(val index: Int) : BarTarget
    data object Add : BarTarget
    /** Well above the bar, or past "+": letting go there changes nothing. */
    data object Away : BarTarget
}

/**
 * The open row: each Space [named] wide when it is the highlighted one, [SpacesBarMeasures.item]
 * when it is not, and between the two as the highlight moves ([weight], 0 to 1, summing to 1),
 * seen through a window [view] wide. [addAtEnd]: "+" is fixed at the window's end (the sidebar's row).
 */
class SpacesRow(private val named: List<Float>, private val view: Float, private val addAtEnd: Boolean = false, private val weight: (Int) -> Float) {
    val count: Int get() = named.size

    fun width(index: Int): Float = mix(SpacesBarMeasures.item, named[index], weight(index))

    /** An item's start, before scrolling. */
    fun start(index: Int): Float {
        var at = SpacesBarMeasures.inset
        for (i in 0 until index) at += width(i) + SpacesBarMeasures.itemGap
        return at
    }

    /** How far the row scrolls; 0 when every Space fits. */
    val maxScroll: Float
        get() = if (count == 0) 0f else max(0f, start(count - 1) + width(count - 1) + SpacesBarMeasures.inset - view)

    /** Where "+" starts: right after the last Space, and at the window's end once they overflow. */
    val add: Float
        get() = if (addAtEnd) view else if (count == 0) SpacesBarMeasures.inset else (start(count - 1) + width(count - 1) + SpacesBarMeasures.itemGap).coerceAtMost(view)

    fun clamp(scroll: Float): Float = scroll.coerceIn(0f, maxScroll)

    /** The scroll that puts [index] in the middle, or as near as the row goes. */
    fun centered(index: Int): Float =
        if (index !in named.indices) 0f else clamp(start(index) + width(index) / 2 - view / 2)

    /** The nearest scroll to [scroll] that shows all of [index] at the row's far end. */
    fun showingEnd(index: Int, scroll: Float): Float =
        clamp(max(scroll, start(index) + width(index) + SpacesBarMeasures.inset - view))

    /** The Space at [x] in the window, the gaps shared between neighbours; the last one past the end. */
    fun at(x: Float, scroll: Float): Int {
        for (i in 0 until count - 1) {
            if (x + scroll < start(i) + width(i) + SpacesBarMeasures.itemGap / 2) return i
        }
        return count - 1
    }
}

/**
 * The bar [width] wide, for any progress: 0 the folder's capsule open and the Spaces a button, 1 the
 * other way round. [leads]: the Spaces are at the bar's start instead of its end (Settings › Appearance ›
 * Spaces button). What is inside each keeps its order either way. Without [hasButton] the capsule is alone.
 */
class SpacesBarGeometry(val width: Float, val leads: Boolean = false, private val hasButton: Boolean = true) {
    private val height = SpacesBarMeasures.height

    /** The tabs' width while they are the wide one, and the Spaces' once they are. */
    val wide: Float = width - height - SpacesBarMeasures.gap

    /** The capsule while the Spaces are closed: the whole bar with one account and no Spaces, which has no button. */
    private val closed: Float = if (hasButton) wide else width

    /** The open row's window: what "+" leaves of it. */
    val view: Float = wide - SpacesBarMeasures.add

    /** The widest a Space's name makes its item here: in view whole, with some of a neighbour. */
    val named: Float = SpacesBarMeasures.named.coerceAtMost(max(SpacesBarMeasures.item, view - SpacesBarMeasures.inset * 2))

    /**
     * The widest the shown one of [count] Spaces gets: as many as fit by their glyphs are all in
     * view, so its name is cut to what they leave, or gone when that says nothing.
     */
    fun named(count: Int): Float {
        val others = (count - 1).coerceAtLeast(0) * (SpacesBarMeasures.item + SpacesBarMeasures.itemGap)
        val room = view - SpacesBarMeasures.inset * 2 - others
        return when {
            room >= SpacesBarMeasures.leastNamed -> named.coerceAtMost(room)
            room >= SpacesBarMeasures.item -> SpacesBarMeasures.item
            else -> named
        }
    }

    fun capsule(progress: Float): BarPlace {
        val across = mix(closed, height, progress).coerceAtLeast(0f)
        return BarPlace(if (leads) (width - across).coerceAtLeast(0f) else 0f, across)
    }

    fun spaces(progress: Float): BarPlace {
        val across = (width - capsule(progress).width - SpacesBarMeasures.gap).coerceAtLeast(0f)
        return BarPlace(if (leads) 0f else width - across, across)
    }

    /** Whether [x] is on the Spaces and not the folder's capsule. */
    fun isOnSpaces(x: Float, progress: Float): Boolean = hasButton && spaces(progress).let { if (leads) x <= it.width else x >= it.start }

    /** The row's window within the Spaces: all of the button, less "+" as it opens. */
    fun window(progress: Float): Float =
        (spaces(progress).width - SpacesBarMeasures.add * progress.coerceIn(0f, 1f)).coerceAtLeast(0f)

    /** The folder's name, Search and Compose: gone by the middle. */
    fun leaving(progress: Float): Float = (1 - progress * 1.9f).coerceIn(0f, 1f)

    /** The Spaces' names and the ones not shown: from the middle on. */
    fun arriving(progress: Float): Float = (progress * 1.9f - 0.9f).coerceIn(0f, 1f)

    /** The open folder's button within the capsule: what Search and Compose leave, then the whole circle. */
    fun folder(progress: Float): BarPlace {
        val by = progress.coerceIn(0f, 1f)
        val across = (closed - SpacesBarMeasures.inset * 2 - SpacesBarMeasures.action * 2).coerceAtLeast(SpacesBarMeasures.action)
        return BarPlace(mix(SpacesBarMeasures.inset, 0f, by), mix(across, height, by))
    }

    /** Search (0) and Compose (1), at the capsule's end, gone as it folds. */
    fun action(index: Int, progress: Float): BarPlace {
        val by = progress.coerceIn(0f, 1f)
        val start = closed - SpacesBarMeasures.inset - SpacesBarMeasures.action * (2 - index)
        return BarPlace(mix(start, 0f, by), mix(SpacesBarMeasures.action, height, by), leaving(progress))
    }

    /** A Space within the row's window. The highlighted one is the whole button while closed. */
    fun item(index: Int, row: SpacesRow, weight: Float, scroll: Float, progress: Float): BarPlace {
        val closedStart = mix((height - SpacesBarMeasures.item) / 2, 0f, weight)
        val closedWidth = mix(SpacesBarMeasures.item, height, weight)
        return BarPlace(
            start = mix(closedStart, row.start(index) - scroll, progress),
            width = mix(closedWidth, row.width(index), progress.coerceIn(0f, 1f)),
            alpha = mix(arriving(progress), 1f, weight),
        )
    }

    /** The wash behind the highlighted Space, between two of them while it moves. */
    fun highlight(row: SpacesRow, weight: (Int) -> Float, scroll: Float, progress: Float): BarPlace {
        var start = 0f
        var width = 0f
        for (i in 0 until row.count) {
            start += weight(i) * (row.start(i) - scroll)
            width += weight(i) * row.width(i)
        }
        val inset = SpacesBarMeasures.inset
        return BarPlace(mix(inset, start, progress), mix(height - inset * 2, width, progress.coerceIn(0f, 1f)))
    }

    /** What is at [x], [y] (from the bar's start and top) with the row open. */
    fun target(x: Float, y: Float, row: SpacesRow, scroll: Float): BarTarget {
        val inRow = x - spaces(1f).start
        return when {
            y < -SpacesBarMeasures.cancelAbove || row.count == 0 -> BarTarget.Away
            inRow > row.add -> if (inRow <= row.add + SpacesBarMeasures.add) BarTarget.Add else BarTarget.Away
            else -> BarTarget.Space(row.at(inRow, scroll))
        }
    }

    /**
     * How fast the row scrolls by itself, in dp a second, with a sliding finger at [x]: faster
     * the nearer either end, still in between and on "+".
     */
    fun edgeSpeed(x: Float, scroll: Float, maxScroll: Float): Float {
        val inRow = x - spaces(1f).start
        return when {
            inRow < EdgeZone && scroll > 0f -> -(EdgeZone - inRow).coerceAtMost(EdgeZone) * EdgeRate
            inRow > view - EdgeZone && inRow <= view && scroll < maxScroll -> (inRow - view + EdgeZone) * EdgeRate
            else -> 0f
        }
    }

    /** Whether [x] is at the end of the row a slide from the button starts at: on "+", or on its first Space. */
    fun isAtButton(x: Float): Boolean {
        val inRow = x - spaces(1f).start
        return if (leads) inRow < height else inRow > view - EdgeZone
    }

    companion object {
        private const val EdgeZone = 34f
        private const val EdgeRate = 26f

        /** Where the open row starts, after the folded capsule. */
        val rowStart = SpacesBarMeasures.height + SpacesBarMeasures.gap

        /** For an open row [width] wide with nothing beside it (the sidebar's): a point in it is [rowStart] further along. */
        fun ofRow(width: Float) = SpacesBarGeometry(width + rowStart)
    }
}

/** What a touch on the Spaces turned out to be. */
enum class BarGesture {
    /** Not known yet; let go now, it is a tap. */
    Tap,
    /** The shown Space's accounts are up over the closed button, and the finger picks one. */
    Accounts,
    /** The open row follows the finger. */
    Scroll,
    /** The Space under the finger is highlighted, and picked on release. */
    Slide,
    /** Held still: a Space's menu is open. */
    Menu,
    /** Moved off without choosing: nothing. */
    None,
}

/**
 * Which gesture a touch at [x], [y] is, as it moves. On the button a movement along the bar
 * slides, and one up from it, or holding it, brings the accounts when there are some to choose
 * from ([hasAccounts]). On the open row a sideways one scrolls when there is more to see
 * ([canScroll]), else slides. Held still it is the menu, and moving sideways from there slides.
 */
class BarTouch(
    private val wasOpen: Boolean,
    private val canScroll: Boolean,
    private val x: Float,
    private val y: Float,
    private val hasAccounts: Boolean = false,
) {
    var gesture = BarGesture.Tap
        private set

    fun moved(toX: Float, toY: Float): BarGesture {
        val dx = abs(toX - x)
        val dy = abs(toY - y)
        gesture = when (gesture) {
            BarGesture.Tap -> when {
                !wasOpen && hasAccounts && y - toY > Slop && dy > dx -> BarGesture.Accounts
                dx > Slop -> if (wasOpen && canScroll) BarGesture.Scroll else BarGesture.Slide
                dy > Slop -> if (wasOpen) BarGesture.None else BarGesture.Slide
                else -> BarGesture.Tap
            }
            BarGesture.Menu -> if (dx > MenuSlop) BarGesture.Slide else BarGesture.Menu
            else -> gesture
        }
        return gesture
    }

    /** Still for [HoldMillis]. */
    fun held(): BarGesture {
        if (gesture == BarGesture.Tap) gesture = if (!wasOpen && hasAccounts) BarGesture.Accounts else BarGesture.Menu
        return gesture
    }

    companion object {
        const val HoldMillis = 450L
        private const val Slop = 8f
        private const val MenuSlop = 14f
    }
}
