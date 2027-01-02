package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection

// What the phone bar's folder button lists and shows (iOS: AppModel+BarFolders.swift): the
// mailboxes of the account the round button is on, or of all of them together.

/** A place the folder button opens, and how much is in it. */
data class BarFolder(val list: ListChoice, val count: Int = 0)

private val AppState.showsAllTogether: Boolean get() = showsEveryAccount && spaceAccounts.size > 1

/** The Space shown has no account yet: nothing to list but the templates. */
val AppState.isInEmptySpace: Boolean get() = spaces.isNotEmpty() && spaceAccounts.isEmpty()

/**
 * The mailboxes but the inbox, in the engine's order, Scheduled after Snoozed while something
 * waits, and the templates last.
 */
val AppState.barFolders: List<BarFolder>
    get() = buildList {
        val every = showsAllTogether
        val id = accountId
        if (!isInEmptySpace && (every || id != null)) {
            val mailboxes = if (every) everyAccountMailboxes else mailboxes(id, MailboxSection.MAILBOXES).map { it.mailbox }
            val scheduledAccount = if (every) null else id
            val waiting = scheduled(scheduledAccount).size
            for (mailbox in mailboxes) {
                if (mailbox == Mailbox.Inbox) continue
                if (every) {
                    add(BarFolder(ListChoice.Listing(ListingKey.every(mailbox)), everyCount(mailbox)))
                } else if (id != null) {
                    add(BarFolder(ListChoice.Listing(ListingKey(id, mailbox)), count(mailbox, id)))
                }
                if (mailbox == Mailbox.Snoozed && waiting > 0) add(BarFolder(ListChoice.Scheduled(scheduledAccount), waiting))
            }
        }
        add(BarFolder(ListChoice.Templates))
    }

/** The one account whose labels can be listed; null with every account shown. */
val AppState.barLabelsAccount: Account? get() = if (showsAllTogether || isInEmptySpace) null else account

/**
 * The same place once another account or Space shows: its own mailbox of that name, or the
 * inbox when it has none (a label is one account's).
 */
fun AppState.followed(list: ListChoice): ListChoice = when (list) {
    ListChoice.Inbox, ListChoice.Templates, is ListChoice.Gatekeeper -> list
    is ListChoice.Scheduled -> if (isInEmptySpace) ListChoice.Inbox else ListChoice.Scheduled(if (showsAllTogether) null else accountId)
    is ListChoice.Listing -> {
        val mailbox = list.key.mailbox
        val id = accountId
        when {
            isInEmptySpace || id == null -> ListChoice.Inbox
            showsAllTogether -> if (mailbox in everyAccountMailboxes) ListChoice.Listing(ListingKey.every(mailbox)) else ListChoice.Inbox
            list.key.accountId == id -> list
            mailbox is Mailbox.Label -> ListChoice.Inbox
            mailboxes(id, MailboxSection.MAILBOXES).any { it.mailbox == mailbox } -> ListChoice.Listing(ListingKey(id, mailbox))
            else -> ListChoice.Inbox
        }
    }
}

/** The label shown was deleted. */
fun AppState.isGone(list: ListChoice): Boolean {
    val key = (list as? ListChoice.Listing)?.key ?: return false
    val label = key.mailbox as? Mailbox.Label ?: return false
    if (mailboxes[key.accountId].isNullOrEmpty()) return false
    return labels(key.accountId).none { it.id == label.id } && sharedFolder(key.accountId, key.mailbox) == null
}
