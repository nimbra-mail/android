package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.launch

// Empty Trash and Empty Spam, as on the Mac: everything in the bin deleted for good, every
// page of it, not only the rows listed; every account's under its every-account list.
// (iOS: AppModel+EmptyBin.swift.)

/** How emptying went. */
sealed interface EmptyBinOutcome {
    /** How many messages it deleted (0: it was empty already). */
    data class Emptied(val count: Int) : EmptyBinOutcome

    /**
     * This Gmail account needs its full mail access first ([grantFullAccessThenEmpty]); what
     * was not emptied is still there.
     */
    data class NeedsFullAccess(val accountId: String) : EmptyBinOutcome

    /** Refused or offline: said, and what is still there listed again. */
    data object Failed : EmptyBinOutcome
}

/** The bin a mailbox is: Trash or Spam, null for any other. */
fun binOf(mailbox: Mailbox): MessageBin? = when (mailbox) {
    Mailbox.Trash -> MessageBin.TRASH
    Mailbox.Spam -> MessageBin.SPAM
    else -> null
}

/**
 * The accounts a bin's list empties: its own, or every account's in the Space shown (the
 * every-account list lists only those; another Space's are never emptied from it).
 */
fun AppState.binAccounts(key: ListingKey): List<String> =
    if (key.isEveryAccount) spaceAccounts.map { it.id } else listOf(key.accountId)

/**
 * Empties the bin [key] lists, account after account: its rows go at once, and it is listed
 * again after (a failure too, which leaves the rest where it is). Says how it went in a
 * toast, as the Mac's notice does. Network, long for a big folder.
 */
suspend fun AppModel.emptyBin(key: ListingKey): EmptyBinOutcome {
    val host = host ?: return EmptyBinOutcome.Failed
    val bin = binOf(key.mailbox) ?: return EmptyBinOutcome.Failed
    val spam = bin == MessageBin.SPAM
    val emptying = _state.value.binAccounts(key)
    // Shown: out of the list now, as nothing in it stays.
    updateListing(key) { listing -> listing.copy(threads = listing.threads.filter { (it.accountId ?: key.accountId) !in emptying }) }
    val running = Toast(Toast.What.EmptyingBin(spam), durationMs = null)
    show(running)
    var deleted = 0
    var outcome: EmptyBinOutcome? = null
    for (account in emptying) {
        try {
            deleted += host.call { it.emptyBin(account, bin) }.toInt()
            reached(account)
        } catch (error: MailError) {
            if (error == MailError.NeedsFullAccess) {
                outcome = EmptyBinOutcome.NeedsFullAccess(account)
            } else {
                handle(error, account, report = error != MailError.Offline)
                outcome = EmptyBinOutcome.Failed
            }
            break
        }
    }
    // What the server has now (or, after a failure, what is still there).
    refreshListing(key)
    for (account in emptying) loadCachedCounts(account)
    when (outcome) {
        null -> show(Toast(if (deleted == 0) Toast.What.BinAlreadyEmpty(spam) else Toast.What.BinEmptied(deleted, spam), durationMs = Toast.TELLING_MS))
        EmptyBinOutcome.Failed -> show(Toast(Toast.What.BinNotEmptied(spam), durationMs = Toast.TELLING_MS))
        is EmptyBinOutcome.NeedsFullAccess -> if (_state.value.toast?.id == running.id) dismissToast()
        is EmptyBinOutcome.Emptied -> Unit
    }
    return outcome ?: EmptyBinOutcome.Emptied(deleted)
}

/**
 * Signs [accountId] in again on Google's page, asking for the full mail access that deleting
 * for good needs, then empties the bin once the sign-in is through. When Gmail still needs it
 * after the sign-in, [needsAccessAgain] asks once more, as Delete forever does.
 */
fun AppModel.grantFullAccessThenEmpty(key: ListingKey, accountId: String, needsAccessAgain: (String) -> Unit) {
    signIn(OAuthProvider.Google, again = accountId, fullAccess = true)
    work.launch {
        if (!signedInAgain()) return@launch
        val outcome = emptyBin(key)
        if (outcome is EmptyBinOutcome.NeedsFullAccess) needsAccessAgain(outcome.accountId)
    }
}
