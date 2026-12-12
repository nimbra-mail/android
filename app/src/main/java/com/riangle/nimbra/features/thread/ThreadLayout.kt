package com.riangle.nimbra.features.thread

import androidx.compose.ui.unit.dp

/**
 * How the thread (03 · Thread) sits on the phone: the full width with its own bar of actions at
 * the bottom (iOS: ThreadLayout.phone; the tablet's column comes with the tablet layouts).
 */
object ThreadLayout {
    /** Space on either side of the text. */
    val margin = 20.dp
    /** Space above the labels. */
    val top = 8.dp
    /** Between the labels, the participants and the messages. */
    val spacing = 18.dp
}
