package com.riangle.nimbra.model

import com.riangle.nimbra.core.LinkedMessage
import com.riangle.nimbra.engine.MailError
import java.net.URLEncoder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Links to an email (`nimbra://message/…`, desktop's `message_links.rs`). A link names an email
// by its Message-ID and nothing else. Whoever made it is not trusted: the engine reads it
// (`parseMessageLink`), and all it ever does is show the person their own mail.

/** Whether an address is one of Nimbra's own links, read by this version or not. */
fun isNimbraLink(url: String): Boolean = url.trim().substringBefore(':', "").equals("nimbra", ignoreCase = true)

/**
 * Opens a `mailto:` link another app handed over. One that started the app waits for its
 * accounts to be listed; Settings, which would keep the new message from showing, closes.
 */
fun AppModel.openMailtoFromOutside(link: String) {
    openingLink?.cancel()
    openingLink = work.launch {
        state.first { it.phase != Phase.Starting }
        if (openMailto(link)) closeSettings()
    }
}

/**
 * [link] with what an app gave beside it: many put the addresses, the subject and the text in
 * the intent's extras and hand over a bare `mailto:`. Addresses add up; the link's own subject
 * and text come first. The engine still reads the whole and keeps what is valid.
 */
fun mailtoWith(
    link: String,
    to: List<String> = emptyList(),
    cc: List<String> = emptyList(),
    bcc: List<String> = emptyList(),
    subject: String? = null,
    text: String? = null,
): String {
    val base = link.substringBefore('#')
    val query = base.substringAfter('?', "")
    val named = query.split('&').filter { it.substringAfter('=', "").isNotEmpty() }.map { it.substringBefore('=').lowercase() }
    fun encoded(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    val more = buildList {
        for ((name, addresses) in listOf("to" to to, "cc" to cc, "bcc" to bcc)) {
            addresses.filter { it.isNotBlank() }.forEach { add("$name=${encoded(it)}") }
        }
        if (!subject.isNullOrBlank() && "subject" !in named) add("subject=${encoded(subject)}")
        if (!text.isNullOrBlank() && "body" !in named) add("body=${encoded(text).takeIf { it.length <= MAX_ENCODED } ?: encoded(text.take(MAX_TEXT))}")
    }
    if (more.isEmpty()) return link
    val joint = if ('?' !in base) "?" else if (query.isEmpty() || query.endsWith('&')) "" else "&"
    return base + joint + more.joinToString("&")
}

/** The longest the engine reads is 256 KB: room is left for the rest of the link. */
private const val MAX_ENCODED = 220_000

/** What is kept of a longer text: each character is up to nine once encoded. */
private const val MAX_TEXT = 24_000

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
        ?: engine(key.accountId, report = true) { it.threadOf(key).messages }
    return messages?.asReversed()?.firstNotNullOfOrNull { functions.messageLink(it.messageId) }
}
