package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind

/**
 * One of an account's own labels (IMAP: a folder), in the engine's order. [index], its place
 * in the list, picks its tint (`labelTint`) when it has no [color]: its colour (`#rrggbb`),
 * picked here or kept by the server (Gmail's); null for none.
 */
data class MailLabel(val id: String, val name: String, val index: Int, val color: String? = null)

/** Gmail and JMAP have labels; an IMAP or Microsoft account folders, as the Mac calls them. */
val AccountKind.hasLabels: Boolean
    get() = this == AccountKind.GMAIL || this == AccountKind.JMAP

/**
 * The Labels sheet for a thread, or for many picked together (15 · Labels): pick its labels,
 * or move it to one. [threads] is one thread, or a selection's (all of one account): never
 * empty.
 */
data class LabelRequest(val threads: List<ThreadKey>, val mode: Mode) {
    constructor(thread: ThreadKey, mode: Mode) : this(listOf(thread), mode)

    /** The thread, or the selection's first (its account is all of theirs). */
    val thread: ThreadKey get() = threads[0]

    /** A selection: a label goes on every one of them as one job. */
    val isMany: Boolean get() = threads.size > 1

    enum class Mode {
        /** Labels added and taken off, each with a tap. */
        Label,

        /** Move to: the label added and, from an inbox, out of it. */
        Move,
    }
}

/**
 * A change to an account's labels waiting on the person: a name and a place (the Edit label
 * and New label sheet), or a delete to confirm.
 */
sealed interface LabelEdit {
    val accountId: String

    /** A new label, put on [thread] when there is one, inside the label named [inside] when there is one. */
    data class New(override val accountId: String, val thread: ThreadKey? = null, val inside: String? = null) : LabelEdit

    /** Its name and the label it is inside. */
    data class Rename(val label: MailLabel, override val accountId: String) : LabelEdit

    data class Delete(val label: MailLabel, override val accountId: String) : LabelEdit
}
