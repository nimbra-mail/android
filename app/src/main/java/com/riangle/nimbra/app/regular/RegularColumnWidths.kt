package com.riangle.nimbra.app.regular

import kotlin.math.roundToInt

/**
 * How the tablet's layout ([RegularSplitView]) shares the width inside the system bars
 * between the sidebar, the list and the thread (iOS: RegularColumnWidths), in dp.
 *
 * The sidebar docks beside the list only in landscape, and only where the thread keeps at
 * least about an iPad mini's landscape width beside it; elsewhere it floats over the columns,
 * as in portrait. So a foldable's open screen in landscape reads beside the list alone, and
 * Show sidebar floats it.
 */
data class RegularColumnWidths(
    /** The width inside the system bars. */
    val available: Float,
    val isLandscape: Boolean,
) {
    /** Whether the sidebar can sit beside the list; otherwise it floats over the columns. */
    val canDockSidebar: Boolean
        get() = isLandscape && available >= SIDEBAR_WIDTH + SIDEBAR_INSET + LIST_WIDTH + SEPARATOR_WIDTH + MINIMUM_READER_WIDTH

    /** The list column's width: its own, unless that would leave the thread the smaller part. */
    val list: Float
        get() = minOf(available, LIST_WIDTH, maxOf(MINIMUM_LIST_WIDTH, (available * LIST_SHARE).roundToInt().toFloat()))

    companion object {
        /** The sidebar's width (Figma: 320). */
        const val SIDEBAR_WIDTH = 320f
        /** The docked sidebar's glass, in from the screen's edge (Figma: 8). */
        const val SIDEBAR_INSET = 8f
        /** The list column's width (Figma: 384). */
        const val LIST_WIDTH = 384f
        /** The narrowest the list gets beside the thread. */
        const val MINIMUM_LIST_WIDTH = 300f
        /** The list's share of a width too narrow for its own, so the thread keeps the larger part. */
        const val LIST_SHARE = 0.42f
        /** The line between the list and the thread. */
        const val SEPARATOR_WIDTH = 1f
        /**
         * The narrowest thread the docked sidebar may leave: a little under an iPad mini's in
         * landscape, so tablets keep it there while a foldable's open screen does not.
         */
        const val MINIMUM_READER_WIDTH = 400f
    }
}
