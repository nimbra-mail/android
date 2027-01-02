package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person

/** The account's own addresses: its own and its aliases' (iOS: `Account.addresses`). */
val Account.addresses: List<String> get() = listOf(email) + aliases.map { it.address }

/** Whom Reply goes to, and whom Reply all does: their addresses, in lower case. */
data class AnswerReach(val reply: Set<String>, val all: Set<String>)

/** Whether Reply all reaches someone Reply does not ([answerReach]). */
fun MailMessage.canReplyAll(own: List<String>): Boolean = answerReach(own).let { (it.all - it.reply).isNotEmpty() }

/**
 * The addresses Reply goes to, and those Reply all does, by the engine's addressing (core's
 * `composing.rs`; iOS: `Message.answerReach`): never the account's own addresses ([own],
 * its own and its aliases), each address once, any case. On the account's own message Reply
 * already goes to every To, so only its Cc and Bcc can add anyone; on anyone else's it goes
 * to the Reply-To (else the sender), and Reply all adds To and Cc.
 */
fun MailMessage.answerReach(own: List<String>): AnswerReach {
    val mine = own.map(::normalized).toSet()
    fun others(people: List<Person>) = people.map { normalized(it.address) }.filter { it.isNotEmpty() }.toSet() - mine
    val sender = normalized(from.address)
    if (sender in mine) return AnswerReach(others(to), others(to + cc + bcc))
    val reply = replyTo?.let { normalized(it.address) }.orEmpty().ifEmpty { sender }
    if (reply.isEmpty()) return AnswerReach(emptySet(), emptySet())
    return AnswerReach(setOf(reply), others(to + cc) + reply)
}

private fun normalized(address: String) = address.trim().lowercase()

/**
 * The two answers to a message that went to several people (iOS: ReplyChoices): who Reply
 * writes to ([name], null when they are several), and how many people Reply all does.
 */
data class ReplyChoices(val name: String?, val count: Int)

/**
 * What the open thread's Reply asks, when Reply and Reply all go to different people. Null when
 * Reply all adds nobody, or its messages are not read yet.
 */
fun AppState.replyChoices(key: ThreadKey): ReplyChoices? {
    if (replyAllReachesOthers(key) != true) return null
    val latest = opened[key]?.latest ?: return null
    val reach = latest.answerReach(account(key.accountId)?.addresses ?: return null)
    // Its name only when there is one person to name.
    val person = if (reach.reply.size == 1) (listOfNotNull(latest.replyTo, latest.from) + latest.to).firstOrNull { normalized(it.address) in reach.reply } else null
    return ReplyChoices(person?.firstName, reach.all.size)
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
