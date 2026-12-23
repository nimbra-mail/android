package com.riangle.nimbra.model

import com.riangle.nimbra.core.LinkedMessage
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Links to an email (`nimbra://message/…`, desktop's `message_links.rs`). A link names an email
// by its Message-ID and nothing else. Whoever made it is not trusted: the engine reads it
// (`parseMessageLink`), and all it ever does is show the person their own mail.

/** Whether an address is one of Nimbra's own links, read by this version or not. */
fun isNimbraLink(url: String): Boolean = url.trim().substringBefore(':', "").equals("nimbra", ignoreCase = true)

/**
 * Opens the conversation of the email [link] names, from another app or a message: looked for
 * in every account that is on. Says so when none has it, and when the link is not one this
 * version reads (a newer Nimbra's). A second link takes over from one still being looked for.
 */
fun AppModel.openMessageLink(link: String) {
    openingLink?.cancel()
    openingLink = work.launch {
        val phase = state.first { it.phase != Phase.Starting }.phase
        if (phase != Phase.SignedIn) return@launch
        val messageId = functions.parseMessageLink(link)
        if (messageId == null) {
            show(Toast(Toast.What.LinkNotUnderstood, durationMs = Toast.TELLING_MS))
            return@launch
        }
        val host = host ?: return@launch
        val found: LinkedMessage? = try {
            host.call { it.findLinkedMessage(messageId) }
        } catch (error: MailError) {
            handle(error, null, report = true)
            sayIfOffline()
            return@launch
        }
        if (found == null || _state.value.accounts.none { it.id == found.accountId }) {
            // Offline, no account could be asked: that is not the same as not having it.
            if (!sayIfOffline()) show(Toast(Toast.What.LinkNotFound, durationMs = Toast.TELLING_MS))
            return@launch
        }
        openLinked(ThreadKey(found.accountId, found.threadId))
    }
}

/** The person asked for something here, so being offline is said, not only shown. Whether it is. */
private fun AppModel.sayIfOffline(): Boolean = _state.value.isOffline.also { if (it) showAlert(MailError.Offline) }

/** Shows a linked thread as a tapped notification's is shown, its row read first when it is not listed. */
private suspend fun AppModel.openLinked(key: ThreadKey) {
    if (_state.value.thread(key) == null) {
        val row = engine(key.accountId, report = true) { it.threadSummary(key.accountId, key.threadId) }
        if (row == null) {
            sayIfOffline()
            return
        }
        _state.update { it.copy(opened = it.opened + (key to OpenedThread(row.copy(accountId = key.accountId)))) }
    }
    // An account in another Space: that Space is shown first, so the thread opens among its own.
    showSpaceOf(key.accountId)
    updateNotifications { it.copy(notifiedThread = key) }
}

/**
 * The link to a thread's latest email, for Copy Nimbra link: from what is open or kept, else
 * read from the server. Null when it cannot be read (the alert says why) or has no Message-ID.
 */
suspend fun AppModel.messageLink(key: ThreadKey): String? {
    val messages = _state.value.opened[key]?.messages?.takeIf { it.isNotEmpty() }
        ?: engine(key.accountId, report = true) { engine ->
            (engine.cachedThread(key.accountId, key.threadId) ?: engine.readThread(key.accountId, key.threadId)).messages
        }
    return messages?.asReversed()?.firstNotNullOfOrNull { functions.messageLink(it.messageId) }
}
