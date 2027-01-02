package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.SplitCategory

/**
 * A category an inbox is divided in, in the order they are shown: People, Notifications and
 * Newsletters (Gmail's own three), or Important and Other,
 * as the account's style has it (`CategoryStyle`). [labelIds] are the labels whose unread
 * counts together are the category's, and [saved] names it where the place is kept.
 */
enum class InboxSplit(val mailbox: Mailbox, val saved: String, val labelIds: List<String>) {
    /** The engine's `Priority`: people and one-off system mail. Never Gmail's `Important`. */
    IMPORTANT(Mailbox.Priority, "priority", listOf("CATEGORY_PERSONAL", "CATEGORY_UPDATES")),
    PRIMARY(Mailbox.Split(SplitCategory.PRIMARY), "CATEGORY_PERSONAL", listOf("CATEGORY_PERSONAL")),
    /** Forums' and Social's mail too: the engine lists it here. */
    UPDATES(Mailbox.Split(SplitCategory.UPDATES), "CATEGORY_UPDATES", listOf("CATEGORY_UPDATES", "CATEGORY_FORUMS", "CATEGORY_SOCIAL")),
    PROMOTIONS(Mailbox.Split(SplitCategory.PROMOTIONS), "CATEGORY_PROMOTIONS", listOf("CATEGORY_PROMOTIONS")),
    OTHER(Mailbox.Other, "other", listOf("CATEGORY_FORUMS", "CATEGORY_PROMOTIONS", "CATEGORY_SOCIAL")),
    ;

    companion object {
        /** People, Notifications and Newsletters: Gmail's own categories, and any account's in that style. */
        val gmail = listOf(PRIMARY, UPDATES, PROMOTIONS)

        /** The category [mailbox] lists; null for any other mailbox. Social's mail is in Updates. */
        fun of(mailbox: Mailbox): InboxSplit? = when (mailbox) {
            Mailbox.Split(SplitCategory.SOCIAL) -> UPDATES
            else -> entries.firstOrNull { it.mailbox == mailbox }
        }

        /** The category a kept place names; null for one that is no longer one: the whole inbox. */
        fun saved(name: String): InboxSplit? = entries.firstOrNull { it.saved == name }
    }
}

/** The inbox, or one of its categories. */
fun inboxMailbox(split: InboxSplit?): Mailbox = split?.mailbox ?: Mailbox.Inbox

/** The categories an account's inbox is divided in, as the engine lists them. */
fun AppState.splits(accountId: String): List<InboxSplit> {
    val listed = mailboxes[accountId].orEmpty().filter { it.section == MailboxSection.SPLIT }.mapNotNull { InboxSplit.of(it.mailbox) }
    return InboxSplit.entries.filter { it in listed }
}

/** The categories the Inbox shown offers: the account's, or for every account's together, any of theirs. */
val AppState.inboxSplits: List<InboxSplit>
    get() {
        val shown = if (isInboxMerged) spaceAccounts.map { it.id } else listOfNotNull(accountId)
        val any = shown.flatMap(::splits).toSet()
        return InboxSplit.entries.filter { it in any }
    }

/** The category shown, while the inbox shown still has it; null: the whole inbox. */
val AppState.shownSplit: InboxSplit? get() = split?.takeIf { it in inboxSplits }

/** The box to read after the one shown: the first other category with unread mail. */
val AppState.nextUnreadSplit: InboxSplit? get() = inboxSplits.firstOrNull { it != shownSplit && unreadCount(it) > 0 }
