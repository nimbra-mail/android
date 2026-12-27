package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine

/**
 * [FakeEngine] with Gatekeeper, as the engine's `screener.rs` answers: who waits by account, let
 * in to the account's inbox, blocked, or put back by Undo. Reading who waits is not in [calls].
 */
class GatekeeperEngine(val base: FakeEngine) : MailEngine by base {
    val calls = mutableListOf<String>()
    var waiting = listOf<ThreadRow>()
    val on = mutableMapOf<String, Boolean>()
    /** The accounts whose inbox was filtered, in order. */
    val swept = mutableListOf<String>()
    /** Someone else a look through the inboxes finds. */
    var found = listOf<ThreadRow>()
    private val failing = mutableMapOf<String, NimbraException>()
    private val answered = mutableMapOf<String, List<ThreadRow>>()
    /** Called once as who waits is read, after it was (a test acting meanwhile), and as an answer goes out. */
    var onRead: (() -> Unit)? = null
    var onAnswer: (() -> Unit)? = null

    fun fail(method: String, error: NimbraException) {
        failing[method] = error
    }

    private fun called(method: String, vararg args: Any) {
        calls += (listOf(method) + args).joinToString(" ")
        failing.remove(method)?.let { throw it }
    }

    private fun answer(accountId: String, address: String): List<ThreadRow> {
        onAnswer?.also { onAnswer = null }?.invoke()
        val theirs = waiting.filter { it.accountId == accountId && it.senderAddress.equals(address, ignoreCase = true) }
        answered["$accountId $address"] = theirs
        waiting = waiting - theirs.toSet()
        return theirs
    }

    override fun screenerOn(accountId: String): Boolean = on[accountId] == true

    override fun setScreener(accountId: String, on: Boolean) {
        called("setScreener", accountId, on)
        this.on[accountId] = on
        if (!on) letIn(accountId, waiting.filter { it.accountId == accountId }.also { waiting = waiting - it.toSet() })
    }

    override fun screenerWaiting(accountId: String?): List<ThreadRow> {
        val read = waiting.filter { accountId == null || it.accountId == accountId }.sortedByDescending { it.timestampMs }
        onRead?.also { onRead = null }?.invoke()
        return read
    }

    override fun checkScreener(accountId: String?): List<ThreadRow> {
        called("checkScreener", accountId ?: "all")
        waiting = waiting + found
        found = emptyList()
        return screenerWaiting(accountId)
    }

    override fun letSenderIn(accountId: String, address: String) {
        called("letSenderIn", accountId, address)
        letIn(accountId, answer(accountId, address))
    }

    override fun blockWaitingSender(accountId: String, address: String) {
        called("blockWaitingSender", accountId, address)
        answer(accountId, address)
    }

    override fun sweepFilters(accountId: String): UInt {
        swept += accountId
        return 0u
    }

    override fun undoSenderAnswer(accountId: String, address: String) {
        called("undoSenderAnswer", accountId, address)
        val theirs = answered.remove("$accountId $address").orEmpty()
        waiting = waiting + theirs
        val ids = theirs.map { it.id }.toSet()
        val inbox = ListingKey(accountId, Mailbox.Inbox)
        base.cached[inbox] = base.cached[inbox].orEmpty().filter { it.id !in ids }
    }

    /** Out of the inbox, and of who waits, from an inbox only. */
    override fun moveToLabel(accountId: String, threadId: String, labelId: String, from: Mailbox) {
        called("moveToLabel", threadId, labelId, from.routeId)
        if (from.isInboxLike) waiting = waiting.filterNot { it.accountId == accountId && it.id == threadId }
    }

    private fun letIn(accountId: String, rows: List<ThreadRow>) {
        val inbox = ListingKey(accountId, Mailbox.Inbox)
        base.cached[inbox] = (rows + base.cached[inbox].orEmpty()).sortedByDescending { it.timestampMs }
    }
}
