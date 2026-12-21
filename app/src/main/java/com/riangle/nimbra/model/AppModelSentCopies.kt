package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SentCopy
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.launch

// Copies in Sent (the Mac's `file_kept_copies`). When an IMAP server takes a message but its
// copy cannot be put in Sent right then, the engine keeps the copy (14 days at most) and files
// it later, never sending the message again: after a mail check, at most every few minutes,
// and whenever Sent is opened or pulled to refresh. Gmail, Microsoft and JMAP file their own.

/** How often a mail check files an IMAP account's kept copies in Sent, at most (ms). */
internal const val FILE_COPIES_EVERY_MS = 5 * 60_000L

/**
 * Files in Sent the copies [accountId] kept of messages it sent, off the main thread, and lists
 * its Sent again when there were some. [checked]: after a mail check, so at most every
 * [FILE_COPIES_EVERY_MS]; otherwise Sent was opened or refreshed, and it is now. One at a time
 * per account. Quiet: a failure is tried again next time and never shows. Network.
 */
internal fun AppModel.fileKeptCopies(accountId: String, checked: Boolean) {
    if (_state.value.account(accountId)?.kind != AccountKind.IMAP) return
    val host = host ?: return
    val at = now()
    val last = copiesTried[accountId]
    if (checked && last != null && at - last < FILE_COPIES_EVERY_MS) return
    if (!filingCopies.add(accountId)) return
    copiesTried[accountId] = at
    work.launch {
        val filed = try {
            host.call { it.fileSentCopies(accountId) }
        } catch (_: MailError) {
            null
        } finally {
            filingCopies.remove(accountId)
        }
        // Null: none was kept, so Sent is as it was.
        if (filed == null) return@launch
        refreshSentOf(accountId)
    }
}

/** Sent ([key]) opened or refreshed: the copies its accounts kept are filed in it now. */
internal fun AppModel.fileSentCopiesShown(key: ListingKey) {
    if (key.mailbox != Mailbox.Sent) return
    val accounts = if (key.isEveryAccount) _state.value.spaceAccounts.map { it.id } else listOf(key.accountId)
    for (account in accounts) fileKeptCopies(account, checked = false)
}

/** Lists [accountId]'s Sent again where it is listed: its own, and every account's. Network. */
private suspend fun AppModel.refreshSentOf(accountId: String) {
    val keys = _state.value.listings.keys.filter { key ->
        key.mailbox == Mailbox.Sent && (key.accountId == accountId || key.isEveryAccount)
    }
    for (key in keys) refreshListing(key)
}

/**
 * The copy in Sent worth a note after sending: kept to be filed later, or not confirmed. Null
 * when the provider files it or it is there.
 */
internal val SentCopy?.worthTelling: SentCopy?
    get() = when (this) {
        SentCopy.SAVED_LOCALLY, SentCopy.UNCONFIRMED -> this
        SentCopy.PROVIDER_MANAGED, SentCopy.CONFIRMED, null -> null
    }

/** Of several sent messages' copies, the one most worth telling: `UNCONFIRMED`, else `SAVED_LOCALLY`. */
internal fun mostWorthTelling(copies: List<SentCopy?>): SentCopy? = when {
    SentCopy.UNCONFIRMED in copies -> SentCopy.UNCONFIRMED
    SentCopy.SAVED_LOCALLY in copies -> SentCopy.SAVED_LOCALLY
    else -> null
}

/** A toast that says mail went ([what]): it stays longer when it carries a note about [copy]. */
internal fun sentToast(what: Toast.What, copy: SentCopy?): Toast =
    if (copy != null) Toast(what, durationMs = Toast.TELLING_MS) else Toast(what)
