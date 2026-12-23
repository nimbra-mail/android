package com.riangle.nimbra.features.mailboxes

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.ThreadKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** A row's long-press menu in the Inbox and each mailbox, as iOS's ThreadRowMenu has it. */
class ThreadRowMenuTest {
    private val state = AppState(allAccounts = listOf(gmail, imap))
    private val ran = mutableListOf<String>()
    private val actions = ThreadRowActions(
        markRead = { ran += "read ${it.threadId}" },
        markUnread = { ran += "unread ${it.threadId}" },
        toggleStar = { ran += "star ${it.threadId}" },
        markDone = { ran += "done ${it.threadId}" },
        moveToInbox = { ran += "inbox ${it.threadId}" },
        label = { ran += "label ${it.mode}" },
        trash = { ran += "trash ${it.threadId}" },
        deleteForever = { ran += "delete ${it.threadId}" },
        reportSpam = { ran += "spam ${it.threadId}" },
        findRelated = { related, key, person -> ran += "related $related ${key.threadId} $person" },
        sortSender = { ran += "sort ${it.threadId}" },
        copyLink = { ran += "link ${it.threadId}" },
        openInGmail = { ran += it },
    )

    private fun menu(mailbox: Mailbox, account: String = "g1", unread: Boolean = false, starred: Boolean = false) =
        rowMenuItems(state, row("t1", unread = unread).copy(starred = starred), ThreadKey(account, "t1"), mailbox, actions)

    @Test fun anInboxRowIsMarkedDoneAndReportedAsSpam() {
        val items = menu(Mailbox.Split(SplitCategory.PRIMARY), unread = true)
        assertEquals(
            listOf(
                R.string.mark_as_read, R.string.star, R.string.row_mark_done, R.string.row_label, R.string.row_move_to,
                R.string.move_to_trash, R.string.report_spam, R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject,
                R.string.copy_nimbra_link, R.string.open_in_gmail,
            ),
            items.map { it.text },
        )
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 1, 2, 2, 2, 3, 3), items.map { it.group })
        items.first { it.text == R.string.report_spam }.run()
        items.first { it.text == R.string.row_move_to }.run()
        assertEquals(listOf("spam t1", "label ${LabelRequest.Mode.Move}"), ran)
    }

    @Test fun findRelatedIsAboutTheSenderAndTheSubject() {
        val items = menu(Mailbox.Inbox)
        // The person's address goes in the words; the subject's has none.
        assertEquals("mira@example.com", items.first { it.text == R.string.related_mail_from }.arg)
        assertEquals(null, items.first { it.text == R.string.related_subject }.arg)
        items.filter { it.group == 2 }.forEach { it.run() }
        assertEquals(
            listOf("related From t1 mira@example.com", "related With t1 mira@example.com", "related Subject t1 mira@example.com"),
            ran,
        )
        // The user's own mail with no one else on it: the subject alone.
        val own = rowMenuItems(
            AppState(allAccounts = listOf(gmail.copy(email = "mira@example.com"))),
            row("t1"), ThreadKey("g1", "t1"), Mailbox.Sent, actions,
        )
        assertEquals(listOf(R.string.related_subject), own.filter { it.group == 2 }.map { it.text })
    }

    @Test fun trashDeletesForeverAndMovesBackToTheInbox() {
        val items = menu(Mailbox.Trash, starred = true).map { it.text }
        assertEquals(
            listOf(
                R.string.mark_as_unread, R.string.remove_star, R.string.row_move_to_inbox, R.string.row_label, R.string.row_move_to,
                R.string.delete_forever, R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject,
                R.string.copy_nimbra_link, R.string.open_in_gmail,
            ),
            items,
        )
    }

    @Test fun spamHasNoReportSpamAndFoldersHaveNoLabel() {
        val spam = menu(Mailbox.Spam, account = "i1").map { it.text }
        assertEquals(
            listOf(R.string.mark_as_unread, R.string.star, R.string.row_move_to_inbox, R.string.row_move_to, R.string.move_to_trash, R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject, R.string.copy_nimbra_link),
            spam,
        )
        // Sent: neither Mark done nor Move to inbox.
        val sent = menu(Mailbox.Sent, account = "i1").map { it.text }
        assertEquals(listOf(R.string.mark_as_unread, R.string.star, R.string.row_move_to, R.string.move_to_trash, R.string.report_spam, R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject, R.string.copy_nimbra_link), sent)
    }
}
