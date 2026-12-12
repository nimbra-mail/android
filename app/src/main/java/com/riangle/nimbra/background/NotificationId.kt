package com.riangle.nimbra.background

/**
 * Notification ids as the Mac writes them (`notify.rs`), and iOS (`NotificationID.swift`):
 * `acct:<account>:<thread>`, and `acct:<account>:more` for the summary of the rest. A
 * notification is posted under its id as its tag, so the same thread never shows twice.
 */
object NotificationId {
    const val SUMMARY_THREAD = "more"

    fun thread(account: String, thread: String) = "acct:$account:$thread"

    fun summary(account: String) = "acct:$account:$SUMMARY_THREAD"

    /** An account's notifications are grouped under this. */
    fun group(account: String) = "acct:$account"

    /** What an id is about: the account, and the thread (null for the summary). */
    data class About(val account: String, val thread: String?)

    /** The account and thread an id is about; null for any other text. */
    fun parse(id: String): About? {
        if (!id.startsWith("acct:")) return null
        val rest = id.removePrefix("acct:")
        val colon = rest.indexOf(':')
        if (colon < 0) return null
        val account = rest.substring(0, colon)
        val thread = rest.substring(colon + 1)
        if (account.isEmpty() || thread.isEmpty()) return null
        return About(account, if (thread == SUMMARY_THREAD) null else thread)
    }
}
