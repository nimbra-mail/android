package com.riangle.nimbra.model

import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow

/**
 * The demo's mail one message a row (Group messages into conversations off): each message of
 * the sample conversations with an id of its own, and what was done to it alone.
 */
class SampleMessages {
    private data class Change(val unread: Boolean? = null, val starred: Boolean? = null, val movedTo: Mailbox? = null, val labels: List<String>? = null)

    private val changes = mutableMapOf<String, Change>()

    /** One message's row and its thread of one. */
    data class One(val item: SampleData.Item, val row: ThreadRow, val thread: MailThread)

    /** Every message of [items], newest first. */
    fun of(items: List<SampleData.Item>): List<One> = items.flatMap { item ->
        item.thread.messages.mapIndexed { index, message ->
            val id = "m:${item.row.id}:$index"
            val change = changes[id]
            val row = item.row.copy(
                id = id, sender = message.from.name, senderAddress = message.from.address, snippet = message.snippet,
                timestampMs = message.timestampMs, messageCount = 1u, participants = message.from.name,
                // A conversation is unread for its latest message.
                unread = change?.unread ?: (item.row.unread && index == item.thread.messages.lastIndex),
                starred = change?.starred ?: (item.row.starred && index == item.thread.messages.lastIndex),
                labels = change?.labels ?: item.row.labels, hasAttachments = message.attachments.isNotEmpty(), messageKey = message.messageId,
            )
            One(item, row, MailThread(id, listOf(message)))
        }
    }.sortedByDescending { it.row.timestampMs }

    /** [listed] in [mailbox], the messages moved out left out, and of [all] those moved into it added. */
    fun page(mailbox: Mailbox, listed: List<SampleData.Item>, all: List<SampleData.Item>): List<ThreadRow> {
        val here = of(listed).filter { changes[it.row.id]?.movedTo.let { moved -> moved == null || moved == mailbox || mailbox == Mailbox.AllMail } }
        val moved = of(all).filter { changes[it.row.id]?.movedTo == mailbox }
        return (here + moved).distinctBy { it.row.id }.map { it.row }.sortedByDescending { it.timestampMs }
    }

    fun one(id: String, items: List<SampleData.Item>): One = of(items).firstOrNull { it.row.id == id } ?: throw NimbraException.NotFound()

    fun apply(id: String, action: ThreadAction) {
        val now = changes[id] ?: Change()
        changes[id] = when (action) {
            ThreadAction.MARK_READ -> now.copy(unread = false)
            ThreadAction.MARK_UNREAD -> now.copy(unread = true)
            ThreadAction.STAR -> now.copy(starred = true)
            ThreadAction.UNSTAR -> now.copy(starred = false)
            ThreadAction.DONE -> now.copy(movedTo = Mailbox.Done)
            ThreadAction.TRASH -> now.copy(movedTo = Mailbox.Trash)
            ThreadAction.SPAM -> now.copy(movedTo = Mailbox.Spam)
            ThreadAction.MOVE_TO_INBOX, ThreadAction.UNTRASH, ThreadAction.NOT_SPAM -> now.copy(movedTo = Mailbox.Inbox)
        }
    }

    fun relabel(one: One, add: List<String>, remove: List<String>, movedTo: Mailbox? = null) {
        val now = changes[one.row.id] ?: Change()
        changes[one.row.id] = now.copy(labels = (one.row.labels + add).distinct() - remove.toSet(), movedTo = movedTo ?: now.movedTo)
    }

    fun delete(id: String) {
        // Nowhere the lists ask for.
        changes[id] = (changes[id] ?: Change()).copy(movedTo = Mailbox.Label(""))
    }
}
