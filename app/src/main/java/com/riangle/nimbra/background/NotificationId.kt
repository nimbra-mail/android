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

    /** A Send later message that could not go ([MailNotification.heldSend]); no thread's, so nothing a thread's does touches it. */
    fun heldSend(account: String, draft: String) = "send:$account:$draft"

    /** The account a [heldSend] id is of; null for any other text. */
    fun heldSendAccount(id: String): String? =
        id.takeIf { it.startsWith("send:") }?.removePrefix("send:")?.split(':', limit = 2)
            ?.takeIf { it.size == 2 && it.all(String::isNotEmpty) }?.first()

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
