package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.Person

// The words shown where mail has none, as the Mac shows them (iOS: MailThread+Shown.swift):
// "Untitled" for no subject; "Draft" for a draft to no one yet and "Unknown sender"
// elsewhere; "Me" for one of the user's own addresses sent without a name. The screen gives
// the words (they are resources).

/**
 * The subject to show: [untitled] when it has none (a draft just begun, say), also in place
 * of the "(no subject)" a listing may have put there.
 */
fun shownSubject(subject: String, untitled: String): String = when (subject.trim()) {
    "", "(no subject)" -> untitled
    else -> subject
}

/** The words a message's sender may be shown as, from resources. */
data class SenderWords(val me: String, val draft: String, val unknownSender: String)

/**
 * Who a message is from, as the reader names them: their name; "Me" for one of [own] (the
 * accounts' addresses) without a name; else the address; else as a row names no one.
 */
fun shownFrom(person: Person, own: List<String>, drafts: Boolean, words: SenderWords): String {
    val name = person.name.trim()
    if (isName(name, words)) return name
    val address = person.address.trim()
    if (address.isNotEmpty() && own.any { it.equals(address, ignoreCase = true) }) return words.me
    if (address.isNotEmpty()) return address
    return if (drafts) words.draft else words.unknownSender
}

/** A name, not the stand-in a listing may have put for none. */
private fun isName(name: String, words: SenderWords) = name.isNotEmpty() && name != "Unknown sender" && name != words.unknownSender

/** The addresses the user sends from: every account's. */
val AppState.ownAddresses: List<String> get() = accounts.map { it.email } + accounts.flatMap { account -> account.aliases.map { it.address } }

/** Whether the address is one the user sends from (any case). */
fun AppState.isOwnAddress(address: String): Boolean = ownAddresses.any { it.equals(address, ignoreCase = true) }

/** Whether Drafts lists the thread. */
fun AppState.isInDrafts(key: ThreadKey): Boolean =
    listings[ListingKey(key.accountId, Mailbox.Drafts)]?.threads?.any { it.id == key.threadId } == true
