package com.riangle.nimbra.model

import com.riangle.nimbra.core.AnswerKind
import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.DraftStart
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.OutgoingSend
import com.riangle.nimbra.core.PendingWork
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SavedDraft
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SendOutcome
import com.riangle.nimbra.core.SentCopy
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.core.UnsentReport
import com.riangle.nimbra.engine.MailEngine

/**
 * [FakeEngine] with writing and sending, as iOS's FakeEngine answers them: signatures, an answer's
 * start, drafts (the n-th save lands in thread `t<n>`, as Gmail moves a draft that is not a reply),
 * address suggestions, sends held for the undo time with the outcomes a test gives, waiting for
 * the connection, and Send later. What is asked goes to the base's `calls`.
 */
class ComposeEngine(val base: FakeEngine, private val now: () -> Long) : MailEngine by base {
    val signatureLists = mutableMapOf<String, List<SignatureInfo>>()
    var start: DraftStart? = null
    var draft: DraftMessage? = null
    val savedDrafts = mutableListOf<OutgoingMessage>()
    /** Runs once, while the next draft save is out. */
    var whileSaving: (() -> Unit)? = null
    /** The thread every save answers with, instead of `t<n>` ("" when not known). */
    var savedThread: String? = null
    var contacts = listOf<Person>()
    /** What `deliver` answers, one by one; `Sent` once they run out. */
    val outcomes = mutableListOf<SendOutcome>()
    val sends = mutableListOf<SampleSend>()
    /** What was handed to `queueSend` and `scheduleSend`, with the account it was to go from. */
    val queued = mutableListOf<Pair<String, OutgoingMessage>>()
    var unsent = UnsentReport(emptyList(), emptyList())
    var catchUp = CatchUpResult(0u, 0u, emptyList(), true)
    val waiting = mutableMapOf<String, Int>()
    val scheduled = mutableListOf<ScheduledSend>()
    /** What the next `sendDueWithReport` says left the list (once). */
    val dueReports = mutableListOf<ScheduledReport>()
    /** What each new send says became of its copy in Sent once sent. */
    var sentCopy: SentCopy? = null
    /** What `fileSentCopies` answers for an account, once; none kept after. */
    val keptCopies = mutableMapOf<String, SentCopy>()
    /** Runs once, while the next `sendDueWithReport` is out, before anything is sent. */
    var whileSendingDue: (() -> Unit)? = null
    /** Runs once, while the next `draft` is being read. */
    var whileReadingDraft: (() -> Unit)? = null
    /** `sendDueWithReport` sends what is listed and due, as the engine does once it can; the drafts that went. */
    var sendsDue = false
    val sentDue = mutableListOf<String>()
    /** Every save gives a draft another id, as on IMAP and JMAP. */
    var movesDrafts = false
    /** Runs once, while a message is being scheduled. */
    var whileScheduling: (() -> Unit)? = null
    /** A plain save makes another draft too, and the schedule moves to it, as core will do. */
    var movesSchedule = false
    private val failing = mutableMapOf<String, NimbraException>()
    /** Every draft save throws this while it is set. */
    var savesFail: NimbraException? = null

    /** The next call to [method] throws [error]. */
    fun fail(method: String, error: NimbraException) {
        failing[method] = error
    }

    private fun record(call: String, method: String) {
        base.calls += call
        failing.remove(method)?.let { throw it }
    }

    override fun signatures(accountId: String): List<SignatureInfo> = signatureLists[accountId].orEmpty()

    override fun signatureFor(accountId: String, from: String?): SignatureInfo? = signatures(accountId).firstOrNull { it.isDefault }

    override fun startAnswer(accountId: String, threadId: String, kind: AnswerKind, dateText: String): DraftStart {
        record("startAnswer $threadId $kind", "startAnswer")
        return start ?: throw NimbraException.NotFound()
    }

    override fun saveDraft(accountId: String, draftId: String?, message: OutgoingMessage): SavedDraft {
        record("saveDraft $accountId ${draftId ?: "new"}", "saveDraft")
        savesFail?.let { throw it }
        // As the engine: an account turned off is never opened.
        if (accounts().any { it.id == accountId && it.off }) throw NimbraException.Invalid("Turned off.")
        whileSaving?.let { whileSaving = null; it() }
        savedDrafts += message
        val id = if (movesSchedule && draftId != null) "d-saved${savedDrafts.size}" else draftId ?: "d${savedDrafts.size}"
        // As a later core: the schedule follows the draft to its new id.
        if (movesSchedule) scheduled.replaceAll { if (it.draftId == draftId) it.copy(draftId = id) else it }
        return SavedDraft(id, "m${savedDrafts.size}", savedThread ?: "t${savedDrafts.size}")
    }

    override fun deleteDraft(accountId: String, draftId: String) = record("deleteDraft $accountId $draftId", "deleteDraft")

    override fun draftForThread(accountId: String, threadId: String): DraftMessage {
        record("draft $threadId", "draftForThread")
        return draft ?: throw NimbraException.NotFound()
    }

    override fun draft(accountId: String, draftId: String): DraftMessage {
        record("draftByID $draftId", "draft")
        whileReadingDraft?.let { whileReadingDraft = null; it() }
        return draft ?: throw NimbraException.NotFound()
    }

    override fun suggestContacts(accountId: String, query: String, present: List<String>): List<Person> {
        record("suggest $query", "suggestContacts")
        return contacts.filter { it.address !in present }
    }

    override fun queueSend(accountId: String, message: OutgoingMessage, draftId: String?): OutgoingSend {
        record("queueSend $accountId ${draftId ?: "none"}", "queueSend")
        if (message.to.isEmpty() && message.cc.isEmpty() && message.bcc.isEmpty()) {
            throw NimbraException.Invalid("Add someone to send it to.")
        }
        val at = now() + base.prefs.undoSendSeconds.toLong() * 1000
        val send = SampleSend(accountId, message, at) { if (outcomes.isEmpty()) SendOutcome.Sent else outcomes.removeAt(0) }
        send.copy = sentCopy
        sends += send
        queued += accountId to message
        return send
    }

    override fun unsent(accountId: String): UnsentReport {
        record("unsent $accountId", "unsent")
        return unsent.also { unsent = UnsentReport(emptyList(), emptyList()) }
    }

    override fun waitForConnection(send: OutgoingSend) {
        base.calls += "wait ${send.subject()}"
        waiting[send.accountId()] = (waiting[send.accountId()] ?: 0) + 1
    }

    override fun catchUp(accountId: String): CatchUpResult {
        record("catchUp $accountId", "catchUp")
        waiting[accountId] = 0
        return catchUp
    }

    override fun pendingWork(accountId: String): PendingWork {
        val count = waiting[accountId] ?: 0
        val next = if (count > 0) now() + 15_000 else scheduled.minOfOrNull { it.atMs }
        return PendingWork(0u, count.toUInt(), next)
    }

    override fun scheduleSend(accountId: String, message: OutgoingMessage, draftId: String?, atMs: Long): ScheduledSend {
        record("schedule $atMs", "scheduleSend")
        savesFail?.let { throw it }
        if (message.to.isEmpty() && message.cc.isEmpty() && message.bcc.isEmpty()) throw NimbraException.Invalid("Add someone to send it to.")
        whileScheduling?.let { whileScheduling = null; it() }
        queued += accountId to message
        val id = if (movesDrafts || draftId == null) "d-later${queued.size}" else draftId
        return ScheduledSend(id, atMs, message.subject).also { made ->
            // As the engine: once for each draft.
            scheduled.removeAll { it.draftId == id }
            scheduled += made
        }
    }

    override fun scheduledSends(accountId: String): List<ScheduledSend> = scheduled.toList()

    override fun cancelScheduled(accountId: String, draftId: String) {
        record("cancelScheduled $draftId", "cancelScheduled")
        scheduled.removeAll { it.draftId == draftId }
    }

    override fun sendDueWithReport(accountId: String): List<ScheduledReport> {
        record("sendDue $accountId", "sendDue")
        val listed = scheduled.filter { it.atMs <= now() }
        whileSendingDue?.let { whileSendingDue = null; it() }
        if (sendsDue) {
            sentDue += listed.map { it.draftId }
            scheduled -= listed.toSet()
        }
        return dueReports.toList().also { dueReports.clear() }
    }

    override fun fileSentCopies(accountId: String): SentCopy? {
        record("fileSentCopies $accountId", "fileSentCopies")
        return keptCopies.remove(accountId)
    }
}
