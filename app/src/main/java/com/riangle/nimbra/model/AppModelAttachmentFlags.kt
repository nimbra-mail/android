package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Paperclips on Gmail rows, as the Mac app asks for them (`attachment_flags.rs`) (iOS:
// AppModel+AttachmentFlags.swift). Whether a thread has files attached is not in Gmail's
// rows: it is asked apart from them (`attachmentFlags`, one `has:attachment` list of the same
// mailbox), in the background once they are listed, so a list never waits for it and the
// paperclips appear a moment after the rows. Rows of an account with its own servers say it
// as they are listed.

/**
 * A row asked about: its account, thread and date. A thread that changes (a new message)
 * comes back with a new date, and is asked about again.
 */
data class FilesAsked(val accountId: String, val threadId: String, val timestampMs: Long) {
    companion object {
        /** [row] as listed in [listing] (a merged list's rows carry their account). */
        fun of(row: ThreadRow, listing: ListingKey) = FilesAsked(row.accountId ?: listing.accountId, row.id, row.timestampMs)
    }
}

/** Rows asked about at once: a run of the list as shown, as Gmail's own list reads it. */
internal const val ATTACHMENT_RUN = 50

/**
 * Asks, in the background, whether [key]'s Gmail rows that do not say have files attached, a
 * run at a time, one call at a time for an account. Called after a page of rows lands, so it
 * costs nothing when all is asked.
 */
internal fun AppModel.askAttachmentFlags(key: ListingKey) {
    val threads = _state.value.listings[key]?.threads ?: return
    keepAttachmentFlags(key)
    val gmail = _state.value.accounts.filter { it.kind == AccountKind.GMAIL }.map { it.id }.toSet()
    for (account in threads.map { it.accountId ?: key.accountId }.toSet() intersect gmail) {
        filesWanted[account] = key
        if (filesAsking[account] != null) continue
        // Started once it is kept, so a run that ends at once still clears it.
        val job = work.launch(start = CoroutineStart.LAZY) { askFiles(account) }
        filesAsking[account] = job
        job.start()
    }
}

/**
 * The next run of [account]'s rows in [threads] (in the order shown, listed in [listing]) to
 * ask about: the first of [ATTACHMENT_RUN] with a row that does not say and was not asked
 * about at its date. The run keeps the rows around the ones that do not know, which Gmail's
 * list needs.
 */
internal fun nextFilesRun(threads: List<ThreadRow>, account: String, listing: ListingKey, asked: (FilesAsked) -> Boolean): List<ThreadRow>? =
    threads.filter { (it.accountId ?: listing.accountId) == account }
        .chunked(ATTACHMENT_RUN)
        .firstOrNull { run -> run.any { it.hasAttachments == null && !asked(FilesAsked.of(it, listing)) } }

/**
 * Asks an account's runs in turn, each once per thread and date, until the listing it last
 * wanted has none left. A failure (offline) leaves those rows without a paperclip until they
 * change. Network, at the background's pace.
 */
private suspend fun AppModel.askFiles(account: String) {
    try {
        while (true) {
            val key = filesWanted[account] ?: return
            val host = host ?: return
            val run = nextFilesRun(_state.value.listings[key]?.threads.orEmpty(), account, key) { it in filesAsked } ?: return
            val asked = run.map { FilesAsked.of(it, key) }
            for (row in asked) if (row !in filesAsked) filesAsked[row] = null
            val ids = asked.map { it.threadId }
            val newest = asked.maxOf { it.timestampMs }
            val flags = try {
                host.call { it.attachmentFlags(account, key.mailbox, ids, newest) }
            } catch (error: MailError) {
                return
            }
            for ((row, has) in asked.zip(flags)) if (has != null) filesAsked[row] = has
            for (listing in _state.value.listings.keys) keepAttachmentFlags(listing)
        }
    } finally {
        filesAsking.remove(account)
        filesWanted.remove(account)
    }
}

/** Sets what was found on a listing's rows that do not say. */
private fun AppModel.keepAttachmentFlags(key: ListingKey) {
    val threads = _state.value.listings[key]?.threads ?: return
    fun known(row: ThreadRow) = filesAsked[FilesAsked.of(row, key)]
    if (threads.none { it.hasAttachments == null && known(it) != null }) return
    updateListing(key) { listing ->
        listing.copy(threads = listing.threads.map { row -> if (row.hasAttachments == null) row.copy(hasAttachments = known(row)) else row })
    }
}
