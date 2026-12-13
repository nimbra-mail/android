package com.riangle.nimbra.features.thread

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How the thread (03 · Thread) sits in its space (iOS: ThreadLayout): the phone's full width
 * with its own bar of actions at the bottom, or a column beside the list (tablet), whose
 * actions are in its top bar and whose text keeps to a readable width.
 */
@Immutable
data class ThreadLayout(
    /** Space on either side of the text. */
    val margin: Dp = 20.dp,
    /** The text's widest, centred in the column; null fills it. */
    val maxWidth: Dp? = null,
    /** Space above the labels. */
    val top: Dp = 8.dp,
    /** The bar of actions at the bottom (the phone's); a column puts them in its top bar. */
    val hasActionBar: Boolean = true,
) {
    companion object {
        val Phone = ThreadLayout()

        /** Between the labels, the participants and the messages. */
        val spacing = 18.dp
    }
}

/** How the thread on screen is laid out; the phone's unless a column says otherwise. */
val LocalThreadLayout = staticCompositionLocalOf { ThreadLayout.Phone }
