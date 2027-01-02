package com.riangle.nimbra.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.MailtoDraft
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.OutgoingFile
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.MailError
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Deferred

/**
 * A message being written: new, an answer, a saved draft or a `mailto:` link. Held by
 * `AppState.composer` while the composer is up, and by an [OutboxItem] while it is held for
 * Undo send, so Undo brings back exactly what was written. (iOS: Composer.swift.)
 *
 * Its fields are Compose state, so the screen follows them as they change; the model changes
 * them on the main thread. [functions] are the engine's (the HTML it is saved and sent as,
 * the address check); the tests pass their own, as the engine's library is not loaded on the JVM.
 */
class Composer(kind: Kind, from: String, internal val functions: EngineFunctions) {
    /** How it started, for the title. */
    enum class Kind { New, Reply, ReplyAll, Forward, Draft }

    /** The signature under what is written, kept apart from it as on the Mac. */
    data class Signature(
        /** The account's signature it is, when known (a reopened draft's may not be). */
        val id: String?,
        /**
         * Already cleaned by the engine: safe to show and send. Edited for this message alone,
         * it is what the editor's page kept of it (`ComposeEditor`).
         */
        val html: String,
        /**
         * The saved signature's HTML it started as, so an edit for this message can be told
         * and reset; null when unknown (a reopened draft's).
         */
        val saved: String? = null,
    ) {
        /** One of the account's signatures, as saved. */
        constructor(info: SignatureInfo) : this(info.id, info.html, info.html)

        /** Edited for this message: no longer the saved signature it came from (which stays as it is in Settings). */
        val isEdited: Boolean get() = saved != null && saved != html

        /** The saved signature again, in place of the one edited for this message. */
        val reset: Signature get() = Signature(id, saved ?: html, saved)
    }

    /** A file attached from this phone. Each is its own, even with the same name and bytes. */
    class File(
        val name: String,
        val mime: String,
        val bytes: ByteArray,
        /** The account's own public key (Attach my public key), not a file the person picked. */
        val isOwnKey: Boolean = false,
    ) {
        val id: Long = ids.incrementAndGet()
    }

    enum class Field { To, Cc, Bcc }

    val id: Long = ids.incrementAndGet()
    var kind by mutableStateOf(kind)
    /** The account it is sent from: picked in From, never the account the inbox shows. */
    var from by mutableStateOf(from)
    /** The account's alias it is from (From shows its address); null for the account's own address. */
    var alias by mutableStateOf<Alias?>(null)
    var to by mutableStateOf(listOf<String>())
    var cc by mutableStateOf(listOf<String>())
    var bcc by mutableStateOf(listOf<String>())
    /** What is typed in To, Cc and Bcc and is not a chip yet. */
    var typingTo by mutableStateOf("")
    var typingCc by mutableStateOf("")
    var typingBcc by mutableStateOf("")
    var showsCcBcc by mutableStateOf(false)
    /**
     * The addresses Always Bcc put in Bcc for the account it is from ([applyAlwaysBcc]): they go
     * when From changes to another account. The person may take any of them out.
     */
    var alwaysBcc: List<String> = emptyList()
        private set
    /**
     * What it asks for: signed, encrypted or both; null for neither. It is saved and sent so or
     * not at all, never with less: only [AppModel.setProtection] (the person) takes anything away.
     */
    var protection by mutableStateOf<MessageProtection?>(null)
        internal set
    /** What the account it is from signs and encrypts with, once read; null while it is not known. */
    var security by mutableStateOf<AccountSecurity?>(null)
        internal set
    /**
     * The account whose new messages' protection is in [protection]. Any other than [from] means
     * it is still to be read: nothing is saved or sent until it is ([AppModel.ensureProtection]).
     */
    internal var defaultsOf: String? = null
    /** The account's public key as a file, to attach and to tell in a draft; null without one. */
    internal var ownKey by mutableStateOf<OutgoingFile?>(null)
    /** Attach my public key as asked before the key of the account in From is there; null to go by Settings. */
    internal var wantsKey: Boolean? = null
    /** Why it was not sent as it asks, until the person decides. */
    var block by mutableStateOf<ProtectionBlock?>(null)
        internal set
    /** Why its last save failed, or was not tried; null once saved. What it says is only here until then. */
    internal var saveRefused: MailError? = null
    var subject by mutableStateOf("")
    /** What was written, as the editor's HTML (a `<div>` per line, as on the Mac). */
    var written by mutableStateOf("")
    /** What was written, as text. */
    var text by mutableStateOf("")
    /** A template it starts with, still to go in the editor's page (`ComposeEditorModel.insertTemplate`). */
    var template: String? = null
    /** Whether something is written, a picture too; neither the signature nor the quote is. */
    val isWritten: Boolean get() = text.isNotBlank() || !TemplateText.isBlank(written)
    var signature by mutableStateOf<Signature?>(null)
    /** The signature as text, as the editor shows it (for the text part). */
    var signatureText by mutableStateOf("")
    /** The earlier message, as text, folded under what is written; added when sent. */
    var quoted by mutableStateOf<String?>(null)
    /**
     * A saved draft's own quote block, exactly as it was in its HTML (`draftParts`): saved and
     * sent as it is under what was written, so it is never rebuilt from [quoted], and goes out
     * once however many times the draft is saved. Null for a new message.
     */
    var quoteHtml by mutableStateOf<String?>(null)
    /** Files already on the message (a forward's, a draft's). */
    var kept by mutableStateOf(listOf<AttachmentInfo>())
    var files by mutableStateOf(listOf<File>())
    var reply by mutableStateOf<ReplyRef?>(null)
    /**
     * The conversation a reply or forward answers: marked done once it is sent when Preferences
     * say so (`doneAfterAnswer`).
     */
    var answers: ThreadKey? = null
    /**
     * A reply's own account and its thread there, once From changed: from another account it
     * goes without the thread (its reply headers still thread it for whoever gets it), and back
     * home it has it again, as on the Mac.
     */
    var replyHome: Pair<String, String>? = null
    /** Its draft in the account's Drafts, once saved. */
    var draftId: String? = null
    /** The Drafts thread it was opened from, and then the one its last save put it in. */
    var listedAs: ThreadKey? = null
    /**
     * When its draft is to go by itself (Send later): opened from Scheduled or Drafts, it keeps
     * that time as it is saved ([saveKeepingTime]). Null when it has none.
     */
    var scheduledAt: Long? = null
    /** Nimbra itself took it off the schedule ([scheduledAt] is then only asked for): as it is, it could not go. */
    internal var isOffSchedule = false
    /** On the engine's Send later list, as far as is known here. */
    internal val isScheduled: Boolean get() = scheduledAt != null && !isOffSchedule
    /** Who the version on the schedule goes to ([recipients]); empty when none is. */
    internal var listedRecipients = emptySet<String>()
    /** Its chips as last saved: another change of them on a scheduled one is saved at once. */
    internal var savedChips = emptyList<List<String>>()
    internal val chips: List<List<String>> get() = listOf(to, cc, bcc)
    /** Who it goes to now, each with its field: one moved to Bcc is out of To. */
    internal val recipients: Set<String>
        get() = Recipients.named(Recipients.field(to, typingTo), Recipients.field(cc, typingCc), Recipients.field(bcc, typingBcc))
    /** Someone the version on the schedule still goes to was taken out. */
    internal val hasLostRecipient: Boolean get() = isScheduled && !recipients.containsAll(listedRecipients)
    /** It had gone at its time when a save looked ([sentAtItsTime]): Send waiting for that save sends nothing. */
    internal var wentAtItsTime = false
    /**
     * The user chose to keep it as a draft: opened from Drafts, or saved with Save draft.
     * Closing it then saves it without asking again, as on the Mac.
     */
    var isKeptDraft by mutableStateOf(false)
    /**
     * When its draft was last known to be in Drafts (opened from there, or saved), and when
     * that was last asked (`checkDraft`), in ms since 1970.
     */
    var inDraftsAt: Long? = null
    var checkedAt: Long? = null
    /** Something to say under the fields: why it was not sent, a file too large. */
    var notice by mutableStateOf<Words?>(null)
    var isSending by mutableStateOf(false)
    /** A draft save is out; [resave] asks for another once it is back. */
    var isSaving = false
    var resave = false
    /** Closed, by the person or by another message opening: what cannot be saved is kept, or comes back. */
    internal var isClosed = false
    /** It came back once because it could not be saved: closed again, it is kept instead ([keepUnsaved]). */
    internal var hasComeBack = false
    /** Names it among the messages kept on disk until they are saved ([HeldDraftStore]). */
    internal var heldAs: String? = null
    /** The edits and the time of what was last written there, and that writing: one at a time, in order ([startKeeping]). */
    internal var keptEdits: Int? = null
    internal var keptAt: Long? = null
    internal var keeping: Deferred<Boolean>? = null
    /** A toast offers to open it ([offerKept]), until it is shown some other way. */
    internal var isOffered = false

    /** Edits since it opened, and the last that was saved. */
    var edits by mutableIntStateOf(0)
        private set
    var savedEdits by mutableIntStateOf(0)

    /** Something changed: it is saved once typing pauses. */
    fun changed() {
        edits += 1
    }

    val isDirty: Boolean get() = edits != savedEdits

    /** Anything typed or attached. */
    val hasContent: Boolean
        get() = text.isNotBlank() || written.contains("<img") ||
            // Always Bcc's own addresses are nothing written.
            (to + cc + bcc.filterNot { it.isIn(alwaysBcc) }).isNotEmpty() ||
            listOf(typingTo, typingCc, typingBcc).any { it.isNotBlank() } ||
            subject.isNotBlank() ||
            files.any { !it.isOwnKey } || kept.isNotEmpty()

    /**
     * It opens with the cursor in the message: a reply that has who it goes to and nothing
     * written yet. One that comes back with its words (Undo send) is there to be read first.
     */
    val startsInMessage: Boolean
        get() = (kind == Kind.Reply || kind == Kind.ReplyAll) && to.isNotEmpty() && written.isEmpty()

    /** The account's public key goes with it. */
    val attachesKey: Boolean get() = files.any { it.isOwnKey } || kept.any(::isOwnKey)

    /** Whether a file kept in a reopened draft is the account's public key, by its name (it has the key's id in it). */
    private fun isOwnKey(file: AttachmentInfo): Boolean = ownKey?.let { file.name == it.name && file.mime.equals(it.mime, ignoreCase = true) } == true

    /** Puts the account's public key on it. False when the account has none, or it cannot be read. */
    internal fun attachKey(): Boolean {
        if (attachesKey) return true
        val key = ownKey ?: return false
        files += File(key.name, key.mime, key.bytes, isOwnKey = true)
        return true
    }

    internal fun detachKey() {
        files = files.filterNot { it.isOwnKey }
        kept = kept.filterNot(::isOwnKey)
    }

    /** What decides whether it can be protected as it asks, as it is now. */
    val about: ProtectionAbout
        get() = ProtectionAbout(
            from, alias?.address?.lowercase(),
            listOf(Recipients.field(to, typingTo), Recipients.field(cc, typingCc), Recipients.field(bcc, typingBcc)),
            protection,
        )

    fun chips(field: Field): List<String> = when (field) {
        Field.To -> to
        Field.Cc -> cc
        Field.Bcc -> bcc
    }

    fun setChips(chips: List<String>, field: Field) {
        when (field) {
            Field.To -> to = chips
            Field.Cc -> cc = chips
            Field.Bcc -> bcc = chips
        }
    }

    /** What is typed in a field and is not a chip yet. */
    fun typing(field: Field): String = when (field) {
        Field.To -> typingTo
        Field.Cc -> typingCc
        Field.Bcc -> typingBcc
    }

    fun setTyping(text: String, field: Field) {
        when (field) {
            Field.To -> typingTo = text
            Field.Cc -> typingCc = text
            Field.Bcc -> typingBcc = text
        }
    }

    /** Cc and Bcc have nothing in them, typed or as chips: hiding them again hides no one. */
    val ccAndBccAreEmpty: Boolean
        get() = listOf(Field.Cc, Field.Bcc).all { chips(it).isEmpty() && typing(it).isBlank() }

    /** Makes chips of the finished addresses typed in a field ([all]: the last one too). */
    fun chipify(field: Field, all: Boolean) {
        val typed = typing(field)
        val found = Recipients.chipify(typed, chips(field), all, functions::isEmailAddress)
        if (found.chips != chips(field)) setChips(found.chips, field)
        if (found.rest != typed) setTyping(found.rest, field)
    }

    /** Adds an address picked from the suggestions, in place of what was typed. */
    fun add(address: String, field: Field) {
        if (chips(field).none { it.equals(address, ignoreCase = true) }) setChips(chips(field) + address, field)
        setTyping("", field)
    }

    /**
     * Always Bcc (Settings, the account's Addresses): puts its [addresses] in Bcc, in place of
     * those put there for another account (the ones still there), leaving out any already in To,
     * Cc or Bcc. Cc and Bcc show when it adds one, so what goes out is seen.
     */
    fun applyAlwaysBcc(addresses: List<String>) {
        val before = alwaysBcc
        val kept = bcc.filterNot { it.isIn(before) }
        val typed = listOf(typingTo, typingCc, typingBcc).flatMap { it.split(',', ';') }.map(Recipients::address)
        val added = mutableListOf<String>()
        for (address in addresses) if (!address.isIn(to + cc + kept + typed + added)) added += address
        if (kept.size != bcc.size || added.isNotEmpty()) bcc = kept + added
        alwaysBcc = added
        if (added.isNotEmpty()) showsCcBcc = true
    }

    /** A saved draft reopened: its Bcc stays as it was saved, and those of [addresses] in it go if From changes account. */
    fun recognizeAlwaysBcc(addresses: List<String>) {
        alwaysBcc = addresses.filter { it.isIn(bcc) }
    }

    /**
     * From changed from [old] to [from]: a reply keeps its thread only from its own account
     * (the engine sends one with an empty thread id as a new thread there).
     */
    fun followReplyHome(old: String) {
        val reply = reply ?: return
        if (replyHome == null && reply.threadId.isNotEmpty()) replyHome = old to reply.threadId
        val home = replyHome ?: return
        this.reply = reply.copy(threadId = if (home.first == from) home.second else "")
    }

    /** Every address in the fields, for suggestions to leave out. */
    val present: List<String> get() = to + cc + bcc

    /** Total size of what is attached, in bytes. */
    val attachmentBytes: Long get() = files.sumOf { it.bytes.size.toLong() } + kept.sumOf { it.size.toLong() }

    /**
     * The message as it is saved or sent: the text part (what was written, the signature after
     * "-- ", the quote) and the HTML part the engine builds.
     */
    val outgoing: OutgoingMessage
        get() {
            var body = text.trim()
            val signatureText = signatureText.trim()
            if (signature != null && signatureText.isNotEmpty()) body += "\n\n-- \n$signatureText"
            quoted?.let { body += "\n\n$it" }
            val quote = quoteHtml
            return OutgoingMessage(
                to = Recipients.field(to, typingTo),
                cc = Recipients.field(cc, typingCc),
                bcc = Recipients.field(bcc, typingBcc),
                subject = subject,
                body = body,
                html = if (quote != null) {
                    functions.messageHtmlQuoting(written, signature?.html, quote)
                } else {
                    functions.messageHtml(written, signature?.html, quoted)
                },
                files = files.map { OutgoingFile(it.name, it.mime, it.bytes) },
                kept = kept,
                reply = reply,
                from = alias?.let { Person(it.name, it.address) },
                protection = protection,
            )
        }

    companion object {
        private val ids = AtomicLong()

        /**
         * A draft's parts back in a composer: its fields, what was written without the quote,
         * and the signature it was saved with, kept apart. A draft with a quote keeps that
         * quote's HTML as it was (`draftParts`), as the Mac does.
         */
        fun draft(draft: DraftMessage, from: String, functions: EngineFunctions): Composer {
            val composer = Composer(Kind.Draft, from, functions)
            val isAddress = functions::isEmailAddress
            composer.to = Recipients.chips(draft.to, isAddress)
            composer.cc = Recipients.chips(draft.cc, isAddress)
            composer.bcc = Recipients.chips(draft.bcc, isAddress)
            composer.showsCcBcc = composer.cc.isNotEmpty() || composer.bcc.isNotEmpty()
            composer.subject = draft.subject
            val html = draft.html ?: functions.textToHtml(draft.body)
            val quote = if (draft.quoted != null) functions.draftParts(html) else null
            val parts = if (quote != null) {
                // `written` comes without the wrapper and line breaks around it.
                composer.quoteHtml = quote.quote
                functions.splitDraftHtml(quote.written).also { composer.written = it.written }
            } else {
                functions.splitDraftHtml(html).also { composer.written = unwrapped(it.written) }
            }
            composer.signature = parts.signature?.let { Signature(null, it) }
            composer.quoted = draft.quoted
            composer.kept = draft.attachments
            composer.reply = draft.reply
            composer.protection = draft.protection?.orNone()
            // As it was saved: the account's defaults are for new messages.
            composer.defaultsOf = from
            composer.draftId = draft.id
            return composer
        }

        /** A `mailto:` link's message. */
        fun mailto(mailto: MailtoDraft, from: String, functions: EngineFunctions): Composer {
            val composer = Composer(Kind.New, from, functions)
            composer.to = mailto.to
            composer.cc = mailto.cc
            composer.bcc = mailto.bcc
            composer.showsCcBcc = mailto.cc.isNotEmpty() || mailto.bcc.isNotEmpty()
            composer.subject = mailto.subject
            composer.written = if (mailto.body.isEmpty()) "" else functions.textToHtml(mailto.body)
            composer.text = mailto.body
            // What it came with is in no draft yet: closed or left untouched, it is still to be saved.
            if (composer.hasContent) composer.changed()
            return composer
        }

        /**
         * What was written without what `message_html` put around it: its `<div dir="ltr">` and
         * a trailing line break. For a draft with no quote, where `draftParts` has nothing to
         * split: `split_draft_html` leaves the wrapper, so each save would nest another.
         */
        fun unwrapped(html: String): String {
            var trimmed = html
            if (trimmed.endsWith("</div><br>")) trimmed = trimmed.dropLast("<br>".length)
            val open = "<div dir=\"ltr\">"
            val close = "</div>"
            if (!trimmed.startsWith(open) || !trimmed.endsWith(close)) return trimmed
            val inner = trimmed.substring(open.length, trimmed.length - close.length)
            // Only when that outer div is one element: its own close is the last one.
            var depth = 0
            for (tag in divTag.findAll(inner)) {
                depth += if (tag.value.startsWith("</")) -1 else 1
                if (depth < 0) return trimmed
            }
            return if (depth == 0) inner else trimmed
        }

        private val divTag = Regex("""</?div\b""")
    }
}

/** Whether the address is among [addresses], in any case. */
private fun String.isIn(addresses: List<String>) = addresses.any { it.equals(this, ignoreCase = true) }

/** How an answer is composed: a forward of either kind only differs in what it starts with. */
val Answer.composerKind: Composer.Kind
    get() = when (this) {
        Answer.Reply -> Composer.Kind.Reply
        Answer.ReplyAll -> Composer.Kind.ReplyAll
        Answer.Forward, Answer.ForwardAsAttachment -> Composer.Kind.Forward
    }
