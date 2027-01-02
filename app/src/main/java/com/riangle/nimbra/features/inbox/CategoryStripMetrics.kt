package com.riangle.nimbra.features.inbox

import kotlin.math.max

/**
 * The category strip's sizes and decisions, in dp, apart from the view so they can be tested
 * (iOS: CategoryStripMetrics, CategoryCellLayout and CategoryStripLayout). [line] is a line of
 * the names at full size, which follows the text size.
 */
data class CategoryStripMetrics(val line: Float) {
    /** What is drawn of a box, open: its icon over its name. */
    val open: Float get() = INSET + ICON + GAP + line * OPEN_TEXT + INSET
    /** And folded: all on one line. */
    val folded: Float get() = max(ICON, line) + 20

    /** What a box is drawn in at [fold], 0 open to 1 folded; [touch] adds what takes a tap over and under it. */
    fun height(fold: Float): Float = mix(open, folded, fold)
    fun touch(fold: Float): Float = height(fold) + 2 * TOUCH_MARGIN

    /** All the strip takes at the top of the list, the space over and under it included. */
    fun total(fold: Float): Float = 2 * (AROUND - TOUCH_MARGIN) + touch(fold)

    /** Under an icon the names are smaller than beside it. */
    fun textScale(fold: Float): Float = mix(OPEN_TEXT, 1f, fold)

    /** Where the icon's and the name's middles are in a box, from its top. */
    fun iconMiddle(fold: Float): Float = mix(INSET + ICON / 2, folded / 2, fold)
    fun nameMiddle(fold: Float): Float = mix(open - INSET - line * OPEN_TEXT / 2, folded / 2, fold)

    companion object {
        const val ICON = 20f
        /** Over the strip, and under it. */
        const val AROUND = 6f
        /** What a box takes a tap on over and under what is drawn of it: folded, it is a full 48 for the finger. */
        const val TOUCH_MARGIN = 4f
        const val AFTER_ICON = 7f
        const val BEFORE_COUNT = 5f
        private const val INSET = 7f
        private const val GAP = 2f
        private const val OPEN_TEXT = 0.8f

        /** The least air around a box's content while all fit. */
        private const val TIGHT = 10f
        /** What each gets when they do not fit, at the least and the most. */
        const val LOOSE = 24
        const val LOOSEST = 44

        fun mix(from: Float, to: Float, at: Float): Float = from + (to - from) * at

        /** An open box's content: "People 3" under its icon. [count] is 0 with nothing unread. */
        fun openContent(name: Float, count: Float): Float =
            max(ICON, name * OPEN_TEXT + if (count > 0) BEFORE_COUNT + count * OPEN_TEXT else 0f)

        /** A folded box's: its icon and count, with the name only on the one shown. */
        fun foldedContent(name: Float, count: Float, isShown: Boolean): Float =
            ICON + (if (isShown) AFTER_ICON + name else 0f) + if (count > 0) BEFORE_COUNT + count else 0f

        /**
         * Each box's width, for contents this wide. While they fit in [room] they share it,
         * evenly spaced; too wide together, their air is chosen so the screen's edge ([margin]
         * further) cuts through one: it shows there is more to scroll to.
         */
        fun widths(contents: List<Float>, room: Float, margin: Float): List<Float> {
            if (contents.isEmpty()) return emptyList()
            val share = (room - contents.sum()) / contents.size
            if (share >= TIGHT) return contents.map { it + share }
            val air = (LOOSE..LOOSEST step 2).firstOrNull { cuts(contents, it.toFloat(), room + margin) } ?: LOOSE
            return contents.map { it + air }
        }

        /** Whether [edge] falls well inside a box's content. */
        private fun cuts(contents: List<Float>, air: Float, edge: Float): Boolean {
            var x = 0f
            for (content in contents) {
                val start = x + air / 2
                if (edge > start + 12 && edge < start + content - 16) return true
                x += content + air
            }
            return false
        }

        /** Where the strip scrolls so the box at [index] is in the middle, or as near as it goes. */
        fun reveal(index: Int, widths: List<Float>, room: Float): Float {
            val middle = widths.take(index).sum() + widths[index] / 2
            return (middle - room / 2).coerceIn(0f, max(0f, widths.sum() - room))
        }

        /**
         * Whether the strip is folded with the list scrolled this far: open at its top, folded
         * well under it. In between it stays as it is, so it never flickers around one point.
         */
        fun folds(scrolled: Float, isFolded: Boolean): Boolean = when {
            scrolled <= 4 -> false
            scrolled > 28 -> true
            else -> isFolded
        }
    }
}
