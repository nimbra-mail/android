package com.riangle.nimbra.model

import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * [FakeEngine] with labels, blocking, search and People, as iOS's FakeEngine answers them:
 * each account starts with the label Travel (L1); what is asked goes to the base's `calls`.
 */
class AreaEngine(val base: FakeEngine) : MailEngine by base {
    val labelLists = mutableMapOf<String, MutableList<Label>>()
    val blocked = mutableMapOf<String, MutableList<String>>()
    var people = listOf<FoundPerson>()
    /** Only those whose address is asked for, as the engine finds an address. */
    var peopleByAddress = false
    /** The server's search pages, by the page asked for (null: the first). */
    val found = mutableMapOf<String?, ThreadPage>()
    /** An account's own pages, in place of [found]. */
    val foundIn = mutableMapOf<String, MutableMap<String?, ThreadPage>>()
    /** Accounts whose server cannot be searched. */
    val unsearchable = mutableSetOf<String>()
    /** Calls that throw once, by name. */
    private val failing = mutableMapOf<String, NimbraException>()
    /** Called as a call throws what [fail] set (a test acting meanwhile). */
    var onFail: (() -> Unit)? = null

    fun fail(method: String, error: NimbraException) {
        failing[method] = error
    }

    private fun record(call: String, method: String) {
        base.calls += call
        failing.remove(method)?.let { onFail?.invoke(); throw it }
    }

    private fun list(accountId: String) = labelLists.getOrPut(accountId) { mutableListOf(Label("L1", "Travel")) }

    override fun mailboxes(accountId: String): List<MailboxEntry> =
        base.mailboxes(accountId).filter { it.section != MailboxSection.LABELS } +
            list(accountId).map { MailboxEntry(Mailbox.Label(it.id), MailboxSection.LABELS, it.name) }

    override fun labels(accountId: String): List<Label> {
        record("labels $accountId", "labels")
        return list(accountId)
    }

    override fun createLabel(accountId: String, name: String): Label {
        record("createLabel $name", "createLabel")
        return Label("new-$name", name).also { list(accountId) += it }
    }

    override fun renameLabel(accountId: String, labelId: String, name: String) {
        record("renameLabel $labelId $name", "renameLabel")
        labelLists[accountId] = list(accountId).map { if (it.id == labelId) Label(labelId, name) else it }.toMutableList()
    }

    override fun deleteLabel(accountId: String, labelId: String) {
        record("deleteLabel $labelId", "deleteLabel")
        list(accountId).removeAll { it.id == labelId }
    }

    override fun relabel(accountId: String, threadId: String, add: List<String>, remove: List<String>) =
        record("relabel $threadId +$add -$remove", "relabel")

    override fun moveToLabel(accountId: String, threadId: String, labelId: String, from: Mailbox) =
        record("moveToLabel $threadId $labelId ${from.routeId}", "moveToLabel")

    override fun blockSender(accountId: String, address: String, threadId: String?, from: Mailbox) {
        record("block $address ${threadId ?: "-"} ${from.routeId}", "blockSender")
        blocked.getOrPut(accountId) { mutableListOf() } += address
    }

    override fun unblockSender(accountId: String, address: String, threadId: String?) {
        record("unblock $address ${threadId ?: "-"}", "unblockSender")
        blocked[accountId]?.remove(address)
    }

    override fun blockedSenders(accountId: String): List<String> = blocked[accountId].orEmpty()

    override fun search(accountId: String, query: String, page: String?, limit: UInt): ThreadPage {
        record("search $query", "search")
        if (accountId in unsearchable) throw NimbraException.Failed("No.")
        return (foundIn[accountId] ?: found)[page] ?: ThreadPage(emptyList(), null)
    }

    override fun searchPeople(query: String, limit: UInt): List<FoundPerson> {
        base.calls += "searchPeople $query $limit"
        return (if (peopleByAddress) people.filter { it.address == query } else people).take(limit.toInt())
    }

    companion object {
        /** The engine's free functions, roughly, as its library is not loaded on the JVM ([FakeFunctions]). */
        val functions: EngineFunctions = FakeFunctions()

        /** A model over [engine], its work run at once on the test's scheduler, with [functions]. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun model(engine: MailEngine, scope: TestScope, searchLists: SearchLists? = null) = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = functions) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            searchLists = searchLists,
        ).also { it.start() }
    }
}
