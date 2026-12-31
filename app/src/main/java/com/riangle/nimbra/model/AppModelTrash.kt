package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// What Trash adds to a thread, as on the Mac: Delete forever (asked first, no undo), and for
// a Gmail account's thread, Open in Gmail. (iOS: AppModel+Trash.swift.)

/** How Delete forever went. */
enum class DeleteOutcome {
    Deleted,
    /** Gmail needs its full mail access first; nothing was deleted. */
    NeedsFullAccess,
    /** Refused or offline; said in a notice, and the thread is listed again. */
    Failed,
}

/**
 * Deletes a thread for good, from the server too: it leaves every list at once and comes back
 * when the server refuses. Already gone counts as deleted. Network.
 */
suspend fun AppModel.deleteForever(key: ThreadKey): DeleteOutcome = countingDeletion { deleteNow(key) }

/** Runs [delete] as one of `deletingForever`: an open group it empties stays until it is answered. */
internal suspend fun AppModel.countingDeletion(delete: suspend () -> DeleteOutcome): DeleteOutcome {
    _state.update { it.copy(deletingForever = it.deletingForever + 1) }
    try {
        return delete()
    } finally {
        _state.update { it.copy(deletingForever = it.deletingForever - 1) }
    }
}

private suspend fun AppModel.deleteNow(key: ThreadKey): DeleteOutcome {
    val host = host ?: return DeleteOutcome.Failed
    val before = _state.value
    remove(key)
    val outcome = try {
        host.call { engine ->
            try {
                engine.deleteThread(key.accountId, key.threadId)
                DeleteOutcome.Deleted
            } catch (gone: NimbraException.NotFound) {
                // Gone from the server already: deleted all the same.
                DeleteOutcome.Deleted
            } catch (access: NimbraException.NeedsFullAccess) {
                DeleteOutcome.NeedsFullAccess
            }
        }
    } catch (error: MailError) {
        putBack(before, key)
        forgetLeft(key)
        loadWaiting()
        handle(error, key.accountId, report = true)
        return DeleteOutcome.Failed
    }
    if (outcome == DeleteOutcome.NeedsFullAccess) {
        putBack(before, key)
        forgetLeft(key)
        loadWaiting()
        return outcome
    }
    reached(key.accountId)
    withdrawNotifications(setOf(key))
    _state.update { state ->
        state.copy(snoozes = state.snoozes + (key.accountId to state.snoozes[key.accountId].orEmpty().filter { it.threadId != key.threadId }))
    }
    loadCachedCounts(key.accountId)
    show(Toast(Toast.What.DeletedForever))
    return DeleteOutcome.Deleted
}

/**
 * Signs the account in again on Google's page, asking for the full mail access that deleting
 * for good needs, then deletes the thread once the sign-in is through. Closed without it, the
 * engine still refuses and nothing is deleted. When Gmail still needs the access after the
 * sign-in (it was not granted on the page), [needsAccessAgain] asks for it once more, as iOS
 * does.
 */
fun AppModel.grantFullAccessThenDelete(key: ThreadKey, needsAccessAgain: () -> Unit) {
    signIn(OAuthProvider.Google, again = key.accountId, fullAccess = true)
    work.launch {
        if (deleteAfterSignIn(key) == DeleteOutcome.NeedsFullAccess) needsAccessAgain()
    }
}

/**
 * Waits for the sign-in [grantFullAccessThenDelete] started, then deletes the thread: how it
 * went, or null when the sign-in did not start or did not go through.
 */
internal suspend fun AppModel.deleteAfterSignIn(key: ThreadKey): DeleteOutcome? {
    if (!signedInAgain()) return null
    return deleteForever(key)
}

/**
 * Waits for a sign-in just started (for full mail access) to end: whether it went through.
 * False when it did not start, or ended with an alert.
 */
internal suspend fun AppModel.signedInAgain(): Boolean {
    withTimeoutOrNull(SIGN_IN_START_MS) { state.first { it.isSigningIn } } ?: return false
    return state.first { !it.isSigningIn }.alert == null
}

/** How long the sign-in may take to start before it is not waited for. */
private const val SIGN_IN_START_MS = 10_000L

/**
 * The thread in Gmail on the web, signed in as its own account (`authuser`), as the Mac opens
 * it. Null for another kind of account, or an id or address that is not plain: neither goes
 * into a link unchecked.
 */
fun AppState.gmailUrl(key: ThreadKey): String? {
    val account = account(key.accountId) ?: return null
    if (account.kind != AccountKind.GMAIL) return null
    if (key.threadId.isEmpty() || !key.threadId.all { it.isAsciiLetterOrDigit() }) return null
    val email = account.email
    val plain = email.all { it.isAsciiLetterOrDigit() || it in "@.-_+" }
    val user = if (plain) "?authuser=" + email.replace("@", "%40").replace("+", "%2B") else ""
    return "https://mail.google.com/mail/$user#all/${key.threadId}"
}

private fun Char.isAsciiLetterOrDigit() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
