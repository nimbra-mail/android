package com.riangle.nimbra.model

import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.core.NimbraException

/**
 * What [SampleEngine] keeps of labels and blocking (iOS: the labels, blocked senders and
 * relabelling in `SampleEngine.swift`): each account's labels by name, each thread's labels,
 * the threads moved out of their inbox, and each account's blocked senders. In memory, behind
 * one lock; the engine's rows wear the labels kept here.
 */
internal class SampleLabelling(
    threads: List<SampleData.Item>,
    labels: Map<String, List<String>>,
    blocked: Map<String, List<String>>,
) {
    private val lock = Any()
    private val names: MutableMap<String, MutableList<String>> = mutableMapOf()
    private val on: MutableMap<ThreadKey, List<String>> = mutableMapOf()
    private val outOfInbox = mutableSetOf<ThreadKey>()
    private val blocked: MutableMap<String, MutableList<String>> = blocked.mapValues { it.value.toMutableList() }.toMutableMap()

    init {
        for ((account, list) in labels) names[account] = list.toMutableList()
        for (item in threads) {
            val list = names.getOrPut(item.account.id) { mutableListOf() }
            for (name in item.labels) if (name !in list) list += name
            on[ThreadKey(item.account.id, item.row.id)] = item.labels
        }
    }

    /** The account's labels by name, in order. */
    fun names(accountId: String): List<String> = synchronized(lock) { names[accountId].orEmpty().toList() }

    /** A thread's labels by name. */
    fun labelsOf(accountId: String, threadId: String): List<String> = synchronized(lock) { on[ThreadKey(accountId, threadId)].orEmpty() }

    /** Whether a thread was moved out of its inbox (Move to, Block sender). */
    fun isOutOfInbox(accountId: String, threadId: String): Boolean = synchronized(lock) { ThreadKey(accountId, threadId) in outOfInbox }

    /** A row of [accountId] with the labels kept here, by id. */
    fun row(accountId: String, row: ThreadRow): ThreadRow {
        val out = isOutOfInbox(accountId, row.id)
        val own = row.labels.filterNot { it.startsWith(SampleData.labelId("")) || (out && it == "INBOX") }
        return row.copy(labels = own + labelsOf(accountId, row.id).map(SampleData::labelId))
    }

    fun create(accountId: String, name: String): String = synchronized(lock) {
        val list = names.getOrPut(accountId) { mutableListOf() }
        list.firstOrNull { it.equals(name, ignoreCase = true) } ?: name.also { list += it }
    }

    /** Renames a label; the labels inside it move along, as the engine moves them. */
    fun rename(accountId: String, labelId: String, name: String) = synchronized(lock) {
        val old = find(accountId, labelId)
        names[accountId] = names[accountId].orEmpty().map { LabelTree.renamed(it, old, name) ?: it }.toMutableList()
        relabelAll(accountId) { LabelTree.renamed(it, old, name) ?: it }
    }

    fun delete(accountId: String, labelId: String) = synchronized(lock) {
        val old = find(accountId, labelId)
        names[accountId]?.remove(old)
        relabelAll(accountId) { if (it == old) null else it }
    }

    fun relabel(accountId: String, threadId: String, add: List<String>, remove: List<String>) = synchronized(lock) {
        val key = ThreadKey(accountId, threadId)
        val current = on[key] ?: throw NimbraException.NotFound()
        val list = names[accountId].orEmpty()
        val name = { id: String -> list.firstOrNull { SampleData.labelId(it) == id } }
        val removed = remove.mapNotNull(name).toSet()
        on[key] = current.filterNot { it in removed } + add.mapNotNull(name).filter { it !in current }.distinct()
    }

    /** The label added and, from an inbox, the thread out of it. */
    fun move(accountId: String, threadId: String, labelId: String, fromInbox: Boolean) {
        relabel(accountId, threadId, listOf(labelId), emptyList())
        if (fromInbox) synchronized(lock) { outOfInbox += ThreadKey(accountId, threadId) }
    }

    /** A thread moved out of its inbox back in it (Move to Inbox). */
    fun backToInbox(accountId: String, threadId: String) = synchronized(lock) { outOfInbox -= ThreadKey(accountId, threadId) }

    /** The address on the account's list, and its thread, when there is one, to Blocked (made when there is none). */
    fun block(accountId: String, address: String, threadId: String?, fromInbox: Boolean) {
        synchronized(lock) {
            val list = names.getOrPut(accountId) { mutableListOf() }
            if (BLOCKED_LABEL !in list) list += BLOCKED_LABEL
            val addresses = blocked.getOrPut(accountId) { mutableListOf() }
            if (addresses.none { it.equals(address, ignoreCase = true) }) addresses += address
        }
        if (threadId != null) move(accountId, threadId, SampleData.labelId(BLOCKED_LABEL), fromInbox)
    }

    /** The address off the account's list, and its thread, when there is one, out of Blocked and back in the inbox. */
    fun unblock(accountId: String, address: String, threadId: String?) {
        synchronized(lock) { blocked[accountId]?.removeAll { it.equals(address, ignoreCase = true) } }
        if (threadId != null) {
            relabel(accountId, threadId, emptyList(), listOf(SampleData.labelId(BLOCKED_LABEL)))
            synchronized(lock) { outOfInbox -= ThreadKey(accountId, threadId) }
        }
    }

    fun blocked(accountId: String): List<String> = synchronized(lock) { blocked[accountId].orEmpty().toList() }

    private fun find(accountId: String, labelId: String): String =
        names[accountId]?.firstOrNull { SampleData.labelId(it) == labelId } ?: throw NimbraException.NotFound()

    /** Renames (or with null, takes off) a label on every thread of the account. */
    private fun relabelAll(accountId: String, rename: (String) -> String?) {
        for (key in on.keys.filter { it.accountId == accountId }) on[key] = on[key].orEmpty().mapNotNull(rename)
    }

    companion object {
        /**
         * Every word ([words]) in the sender, subject or text; a `with:` word, the address among
         * who the mail is from, to or copied to (the user, [me], is on all of it); `from:` the
         * sender's address or name; `subject:` a word of the subject; `is:unread`,
         * `has:attachment` and `newer_than:7d` as Search's chips ask.
         */
        fun matches(thread: MailThread, row: ThreadRow, words: List<String>, me: String): Boolean {
            if (words.isEmpty()) return false
            val people = words.mapNotNull { value(it, "with") }
            val senders = words.mapNotNull { value(it, "from") }
            val subjects = words.mapNotNull { value(it, "subject") }.map { it.lowercase() }
            val flags = words.mapNotNull { flag(it, row) }
            val others = words.filter { word -> listOf("with", "from", "subject").all { value(word, it) == null } && flag(word, row) == null }
                .map { it.trim('"').lowercase() }
            val exchanged = (thread.messages.flatMap { listOf(it.from) + it.to + it.cc }.map { it.address.lowercase() } + me.lowercase()).toSet()
            val from = thread.messages.map { "${it.from.name} ${it.from.address}".lowercase() }
            val text = (listOf(row.subject, row.snippet, row.sender, row.senderAddress.orEmpty()) +
                thread.messages.flatMap { listOf(it.from.name, it.from.address, it.text) })
                .joinToString(" ").lowercase()
            val subject = row.subject.lowercase()
            return people.all { it in exchanged } && senders.all { sender -> from.any { sender in it } } && flags.all { it } &&
                subjects.all { it in subject } && others.all { it in text }
        }

        /** The words of a search; one with a quote goes on to the next quote (`from:"Ana Lima"`). */
        fun words(query: String): List<String> = Regex("(?:[^\\s\"]|\"[^\"]*\"?)+").findAll(query).map { it.value }.toList()

        /** What a word about the row itself says of it; null for any other word. */
        private fun flag(word: String, row: ThreadRow): Boolean? = when {
            word.equals("is:unread", ignoreCase = true) -> row.unread
            word.equals("has:attachment", ignoreCase = true) -> row.hasAttachments == true
            word.startsWith("newer_than:", ignoreCase = true) ->
                word.substringAfter(':').removeSuffix("d").toLongOrNull()?.let { row.timestampMs > System.currentTimeMillis() - it * 86_400_000L }
            else -> null
        }

        /**
         * The value of a `name:` word (`with:`, `from:`, `subject:`), as the engine reads one:
         * any case, quoted or not; an address in lower case.
         */
        private fun value(word: String, name: String): String? {
            val colon = word.indexOf(':')
            if (colon < 0 || !word.substring(0, colon).equals(name, ignoreCase = true)) return null
            val value = word.substring(colon + 1).trim('"')
            return if (name == "subject") value else value.lowercase()
        }

        /** The people the sample mail writes with, found by a word of their name or their address; each address once. */
        fun people(query: String, limit: UInt): List<FoundPerson> {
            val typed = query.trim().lowercase()
            if (typed.isEmpty()) return emptyList()
            return listOf(SampleData.mira, SampleData.jonah, SampleData.ana, SampleData.elena)
                .filter { person -> person.address.lowercase().startsWith(typed) || person.name.split(' ').any { it.lowercase().startsWith(typed) } }
                .distinctBy { it.address.lowercase() }
                .take(minOf(limit, 50u).toInt())
                .map { FoundPerson(it.name, it.address, "", false) }
        }
    }
}
