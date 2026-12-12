package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow

/**
 * What the inbox lists (02 · Inbox, More's Show): every thread, or only the unread ones.
 */
enum class InboxFilter {
    All, Unread;

    /** The threads this filter lets through, in their order. */
    fun apply(threads: List<ThreadRow>): List<ThreadRow> = when (this) {
        All -> threads
        Unread -> threads.filter { it.unread }
    }
}
