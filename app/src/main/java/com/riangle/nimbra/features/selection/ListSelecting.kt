package com.riangle.nimbra.features.selection

import com.riangle.nimbra.model.BulkAction
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.ThreadKey

/**
 * What a list does while threads are picked in it to act on together (iOS: SelectionChrome's
 * `selectsThreads`), the lists' own (`threadSwipes`): start selecting (a row's Select, with
 * that row picked, or the list's More), pick and unpick, Shift to extend, Select all and
 * Deselect all, Cancel; and the bar's actions, with what they bring up (the Labels and Snooze
 * sheets, Delete forever's question).
 */
class ListSelecting(
    val begin: (ListingKey, ThreadKey?) -> Unit,
    val toggle: (ThreadKey) -> Unit,
    val extend: (ThreadKey) -> Unit,
    val end: () -> Unit,
    /** Ends selecting in that list, if it is the one selected in (it went, or changed). */
    val endIn: (ListingKey) -> Unit,
    val selectAll: () -> Unit,
    val deselectAll: () -> Unit,
    /** Runs an action on what is picked, ending the selection. */
    val act: (BulkAction) -> Unit,
    /** Label… and Move to…: the Labels sheet for what is picked. */
    val label: (LabelRequest) -> Unit,
    /** Snooze…: the Snooze sheet for what is picked. */
    val snooze: () -> Unit,
    /** Delete forever (Trash): asked first. */
    val deleteForever: (List<ThreadKey>) -> Unit,
)

/** A list's rows while it is selecting: which are picked, and what a tap and a Shift-click do. */
class RowSelecting(
    val picked: Set<ThreadKey>,
    val toggle: (ThreadKey) -> Unit,
    val extend: (ThreadKey) -> Unit,
)
