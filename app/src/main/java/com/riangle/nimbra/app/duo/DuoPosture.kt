package com.riangle.nimbra.app.duo

import kotlin.math.roundToInt

/**
 * A foldable's hinge as the window sees it (androidx.window's `FoldingFeature`), in dp from
 * the window's top left: upright ([isVertical], the book posture) or across (tabletop).
 * [start] and [end] are its edges across the window (left and right when upright, top and
 * bottom across); a fold with no width has them equal.
 */
data class Hinge(val isVertical: Boolean, val start: Float, val end: Float)

/**
 * How an open foldable is held, by the window's size and its hinge (iOS: DuoPosture, the
 * iPhone Duo's): the two halves side by side ([Landscape], the hinge upright, the book
 * posture) or one above the other ([Portrait], the hinge across, tabletop). Narrower than
 * [MIN_WIDTH] (the cover screen, a split-screen half) is no posture: the phone's layout.
 */
enum class DuoPosture {
    Landscape, Portrait;

    /**
     * The list column's width (Figma: the crease's left edge in landscape, 445 of 890; 300 in
     * portrait, with the thread beside it). Upright, a hinge's own left edge is the crease.
     */
    fun listWidth(width: Float, hinge: Hinge?): Float = when (this) {
        Landscape -> hinge?.takeIf { it.isVertical }?.start ?: (width / 2).roundToInt().toFloat()
        Portrait -> PORTRAIT_LIST_WIDTH
    }

    /**
     * Where the thread's column starts in landscape: after the hinge (a hinge with a width
     * hides what is under it), else after the 1 dp line beside the list.
     */
    fun threadStart(width: Float, hinge: Hinge?): Float {
        val list = listWidth(width, hinge)
        val upright = hinge?.takeIf { it.isVertical && this == Landscape }
        return maxOf(list + 1, upright?.end ?: 0f)
    }

    companion object {
        /** Where the two-column layout starts (`AppLayout.DUO_WIDTH`). */
        const val MIN_WIDTH = 600f
        const val PORTRAIT_LIST_WIDTH = 300f

        /**
         * The posture of a window [width] by [height] dp; a hinge says it where there is one,
         * else the window's shape does. Null under [MIN_WIDTH].
         */
        fun of(width: Float, height: Float, hinge: Hinge? = null): DuoPosture? {
            if (width < MIN_WIDTH) return null
            if (hinge != null) return if (hinge.isVertical) Landscape else Portrait
            return if (width > height) Landscape else Portrait
        }
    }
}
