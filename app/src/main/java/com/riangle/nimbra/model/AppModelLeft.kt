package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow

// Threads that left a listing here (iOS: AppModel+Left.swift).

/**
 * A thread taken out of a listing here (Done, Trash, snoozed, blocked, moved), before the
 * server's own listing shows it gone. Gmail lists a thread in its old mailbox for a few
 * seconds after it was moved, and a refresh that started before the change brings back what
 * was listed then: either would put the thread back after it left. So what left is kept out
 * of whatever that listing brings, until a fresh listing agrees or a while has passed, as on
 * the Mac (`pending.rs`).
 */
data class LeftListing(val listing: ListingKey, val thread: ThreadKey, val atMs: Long)

/** How long a thread is kept out at most, in ms: the server's listing has caught up long before. */
internal const val LEFT_KEPT_MS = 120_000L

/** [thread] left these listings here. */
internal fun AppModel.noteLeft(thread: ThreadKey, from: Iterable<ListingKey>) {
    val now = upkeep.now()
    for (listing in from) {
        left.removeAll { it.listing == listing && it.thread == thread }
        left += LeftListing(listing, thread, now)
    }
}

/**
 * [thread] is back where it was, or the change that took it out was refused or undone:
 * listings show it again as they bring it.
 */
internal fun AppModel.forgetLeft(thread: ThreadKey) {
    left.removeAll { it.thread == thread }
}

/**
 * [rows], as [listing] brings them, without those that left it lately. [fresh]: the server's
 * whole listing, just fetched; a thread it no longer has is gone there too, and is no longer
 * kept out.
 */
internal fun AppModel.keepingOutLeft(rows: List<ThreadRow>, listing: ListingKey, fresh: Boolean): List<ThreadRow> {
    val now = upkeep.now()
    left.removeAll { now - it.atMs >= LEFT_KEPT_MS }
    val gone = left.filter { it.listing == listing }.map { it.thread }.toSet()
    if (gone.isEmpty()) return rows
    fun key(row: ThreadRow) = ThreadKey(row.accountId ?: listing.accountId, row.id)
    if (fresh) {
        val listed = rows.map(::key).toSet()
        left.removeAll { it.listing == listing && it.thread !in listed }
    }
    return rows.filter { key(it) !in gone }
}
