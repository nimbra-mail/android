package com.riangle.nimbra.model

import com.riangle.nimbra.core.FilterProblem
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.core.NimbraException

/**
 * The demo's mail filters, kept in memory as the engine's `filters.rs` keeps them, and a small
 * reading of their search on the sample mail. No new mail comes in the demo: a filter acts on
 * what is there when it is asked to.
 */
internal class SampleFilters(accounts: Collection<String>) {
    private val kept = mutableMapOf<String, List<MailFilter>>()
    private var made = 0

    init {
        val work = SampleData.work.id
        val personal = SampleData.personal.id
        if (work in accounts) {
            save(work, filter("from:${SampleData.linear.address}").copy(archive = true, markRead = true))
            save(work, filter("subject:invoice has:attachment").copy(star = true, labelIds = listOf(SampleData.labelId("Finance"))))
        }
        if (personal in accounts) save(personal, filter("from:flytap.com").copy(moveTo = SampleData.labelId("Travel")))
    }

    private fun filter(query: String) = MailFilter("", query, archive = false, markRead = false, star = false, labelIds = emptyList(), moveTo = null, trash = false, madeMs = 0)

    fun list(accountId: String): List<MailFilter> = kept[accountId].orEmpty()

    fun problem(accountId: String, filter: MailFilter): FilterProblem? {
        val lines = FilterSearch.read(filter.query)
        val words = lines.filter { it.field == FilterField.Words }
        val acts = filter.archive || filter.markRead || filter.star || filter.trash || filter.moveTo != null || filter.labelIds.isNotEmpty()
        return when {
            lines.isEmpty() || FilterSearch.isTooLong(filter.query) -> FilterProblem.NOT_A_SEARCH
            words.any { line -> line.values.any { it.removePrefix("-").substringBefore(':').lowercase() in gmailOnly } } -> FilterProblem.ONLY_GMAIL_KNOWS
            // Words left out, dates and flags alone tell no new mail from the rest.
            lines.all { line -> line.field == FilterField.Without || (line.field == FilterField.Words && line.values.any(::isWeak)) } ->
                FilterProblem.MATCHES_EVERYTHING
            !acts -> FilterProblem.NO_ACTION
            list(accountId).size >= MOST && list(accountId).none { it.id == filter.id } -> FilterProblem.TOO_MANY
            else -> null
        }
    }

    fun save(accountId: String, filter: MailFilter): MailFilter {
        if (problem(accountId, filter) != null) throw NimbraException.Invalid("Choose something for the filter to do.")
        val list = list(accountId)
        val folder = filter.moveTo.takeUnless { filter.trash }
        val saved = filter.copy(
            id = filter.id.ifEmpty { "sample-filter-${++made}" },
            query = filter.query.trim().split(Regex("\\s+")).joinToString(" "),
            archive = filter.archive && !filter.trash && folder == null, moveTo = folder,
        )
        kept[accountId] = if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved
        return saved
    }

    fun delete(accountId: String, id: String) {
        kept[accountId] = list(accountId).filter { it.id != id }
    }

    fun move(accountId: String, id: String, to: Int) {
        val list = list(accountId).toMutableList()
        val at = list.indexOfFirst { it.id == id }
        if (at < 0) return
        val filter = list.removeAt(at)
        list.add(minOf(to, list.size), filter)
        kept[accountId] = list
    }

    companion object {
        private const val MOST = 200
        private val gmailOnly = setOf("category", "larger", "smaller", "size", "deliveredto", "list", "rfc822msgid", "around")
        private val weak = setOf("is", "before", "after", "since", "older_than", "newer_than", "older", "newer")

        private fun isWeak(value: String) = value.startsWith("-") || value.substringBefore(':', "").lowercase() in weak

        /** Whether [query] finds one message; of the search words in Has the words, only those with a field here are looked at. */
        fun matches(one: SampleMessages.One, query: String): Boolean {
            val message = one.thread.messages.first()
            val from = "${message.from.name} ${message.from.address}"
            val to = (message.to + message.cc).joinToString(" ") { "${it.name} ${it.address}" }
            // Where a word starts; `@linear.app` comes after a name.
            fun has(text: String, value: String) =
                Regex((if (value.startsWith("@")) "" else "(?<![\\p{L}\\p{N}])") + Regex.escape(value), RegexOption.IGNORE_CASE).containsMatchIn(text)
            fun anywhere(value: String) = has("$from $to ${one.row.subject} ${message.text}", value)
            return FilterSearch.read(query).all { line ->
                when (line.field) {
                    FilterField.From -> line.values.any { has(from, it) }
                    FilterField.To -> line.values.any { has(to, it) }
                    FilterField.Subject -> line.values.any { has(one.row.subject, it) }
                    FilterField.Attachment -> message.attachments.isNotEmpty()
                    FilterField.Without -> line.values.none(::anywhere)
                    FilterField.Words -> line.values.any { value ->
                        val key = value.substringBefore(':', "").lowercase()
                        val asked = value.substringAfter(':').replace("\"", "")
                        when (key) {
                            "" -> anywhere(asked)
                            "from" -> has(from, asked)
                            "to" -> has(to, asked)
                            "subject" -> has(one.row.subject, asked)
                            else -> true
                        }
                    }
                }
            }
        }
    }
}
