package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person

/** The account's own addresses: its own and its aliases' (iOS: `Account.addresses`). */
val Account.addresses: List<String> get() = listOf(email) + aliases.map { it.address }

/**
 * Whether Reply all reaches someone Reply does not, by the engine's addressing (core's
 * `composing.rs`; iOS: `Message.canReplyAll`): never the account's own addresses ([own],
 * its own and its aliases), each address once, any case. On the account's own message Reply
 * already goes to every To, so only its Cc and Bcc can add anyone; on anyone else's it goes
 * to the Reply-To (else the sender), and Reply all adds To and Cc.
 */
fun MailMessage.canReplyAll(own: List<String>): Boolean {
    fun normalized(address: String) = address.trim().lowercase()
    val mine = own.map(::normalized).toSet()
    fun others(people: List<Person>) = people.map { normalized(it.address) }.filter { it.isNotEmpty() }.toSet() - mine
    val sender = normalized(from.address)
    if (sender in mine) return (others(cc + bcc) - others(to)).isNotEmpty()
    val reply = replyTo?.let { normalized(it.address) }.orEmpty().ifEmpty { sender }
    if (reply.isEmpty()) return false
    return (others(to + cc) - reply).isNotEmpty()
}

/**
 * Whether Reply all reaches anyone Reply does not, from the thread's latest message and the
 * account answering it ([canReplyAll]). Null while its messages are not read yet: Reply all is
 * offered then, as before.
 */
fun AppState.replyAllReachesOthers(key: ThreadKey): Boolean? {
    val latest = opened[key]?.latest ?: return null
    val account = account(key.accountId) ?: return null
    return latest.canReplyAll(account.addresses)
}
