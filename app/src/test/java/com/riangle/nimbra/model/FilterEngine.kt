package com.riangle.nimbra.model

import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.FilterProblem
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SyncResult
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.engine.MailEngine

/**
 * [FakeEngine] with mail filters, as the engine's `filters.rs` answers: kept by account in
 * order, refused for the reasons it has, counted and applied as a test says. Reading the list
 * and asking for a problem are not in [calls].
 */
class FilterEngine(val base: FakeEngine) : MailEngine by base {
    val calls = mutableListOf<String>()
    val lists = mutableMapOf<String, List<MailFilter>>()
    var most = 200

    /** What the engine says of a search, by its text; else whether there is one. */
    val problems = mutableMapOf<String, FilterProblem>()
    val matching = mutableMapOf<String, UInt>()
    var applied = 0u
    val swept = mutableMapOf<String, UInt>()
    var found = ThreadPage(emptyList(), null)
    var sync = SyncResult("c", emptyList(), emptyList(), emptyList(), 0u, notify = true, expired = false)

    /** Called once as a count, a search or an apply is asked: a test acting meanwhile. */
    var onNetwork: (() -> Unit)? = null
    private val failing = mutableMapOf<String, NimbraException>()
    private var made = 0

    fun fail(method: String, error: NimbraException = NimbraException.Offline()) {
        failing[method] = error
    }

    private fun called(method: String, vararg args: Any?) {
        calls += (listOf(method) + args).joinToString(" ")
        failing.remove(method)?.let { throw it }
    }

    override fun filters(accountId: String): List<MailFilter> = lists[accountId].orEmpty()

    override fun filterProblem(accountId: String, filter: MailFilter): FilterProblem? {
        failing.remove("filterProblem")?.let { throw it }
        val acts = filter.archive || filter.markRead || filter.star || filter.trash || filter.moveTo != null || filter.labelIds.isNotEmpty()
        return problems[filter.query]
            ?: FilterProblem.NOT_A_SEARCH.takeIf { filter.query.isEmpty() }
            ?: FilterProblem.NO_ACTION.takeIf { !acts }
            ?: FilterProblem.TOO_MANY.takeIf { filters(accountId).size >= most && filters(accountId).none { it.id == filter.id } }
    }

    override fun saveFilter(accountId: String, filter: MailFilter): MailFilter {
        called("save", accountId, filter.id.ifEmpty { "new" }, filter.query)
        val saved = if (filter.id.isEmpty()) filter.copy(id = "n${++made}") else filter
        val list = filters(accountId)
        lists[accountId] = if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved
        return saved
    }

    override fun deleteFilter(accountId: String, filterId: String) {
        called("delete", accountId, filterId)
        lists[accountId] = filters(accountId).filter { it.id != filterId }
    }

    override fun moveFilter(accountId: String, filterId: String, to: UInt) {
        called("move", accountId, filterId, to)
        val list = filters(accountId).toMutableList()
        val filter = list.removeAt(list.indexOfFirst { it.id == filterId })
        list.add(minOf(to.toInt(), list.size), filter)
        lists[accountId] = list
    }

    override fun countFilterMatches(accountId: String, query: String): UInt {
        called("count", accountId, query)
        onNetwork?.also { onNetwork = null }?.invoke()
        return matching[query] ?: 0u
    }

    override fun applyFilter(accountId: String, filter: MailFilter): UInt {
        called("apply", accountId, filter.id)
        onNetwork?.also { onNetwork = null }?.invoke()
        return applied
    }

    override fun sweepFilters(accountId: String): UInt {
        called("sweep", accountId)
        return swept[accountId] ?: 0u
    }

    override fun searchMessages(accountId: String, query: String, page: String?, limit: UInt): ThreadPage {
        called("search", accountId, query)
        onNetwork?.also { onNetwork = null }?.invoke()
        return found
    }

    override fun checkForChanges(accountId: String, cursor: String?): SyncResult = sync

    override fun importSettingsBackup(bytes: ByteArray): BackupReview {
        lists["i1"] = filters("i1") + filter("from:backup", id = "b1")
        return BackupReview(emptyList(), emptyList(), emptyList(), filters = 1u)
    }

    companion object {
        fun filter(
            query: String, id: String = "", archive: Boolean = false, star: Boolean = true,
            labelIds: List<String> = emptyList(), moveTo: String? = null, trash: Boolean = false,
        ) = MailFilter(id, query, archive = archive, markRead = false, star = star, labelIds = labelIds, moveTo = moveTo, trash = trash, madeMs = 5)
    }
}
