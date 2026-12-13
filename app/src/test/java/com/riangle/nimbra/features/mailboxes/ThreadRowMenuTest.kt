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

/** A row's long-press menu in each mailbox, as iOS's MailboxThreadLink has it. */
class ThreadRowMenuTest {
    private val state = AppState(accounts = listOf(gmail, imap))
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
        openInGmail = { ran += it },
    )

    private fun menu(mailbox: Mailbox, account: String = "g1", unread: Boolean = false, starred: Boolean = false) =
        rowMenuItems(state, row("t1", unread = unread).copy(starred = starred), ThreadKey(account, "t1"), mailbox, actions)

    @Test fun anInboxRowIsMarkedDoneAndReportedAsSpam() {
        val items = menu(Mailbox.Split(SplitCategory.PRIMARY), unread = true)
        assertEquals(
            listOf(
                R.string.mark_as_read, R.string.star, R.string.row_mark_done, R.string.row_label, R.string.row_move_to,
                R.string.move_to_trash, R.string.report_spam, R.string.open_in_gmail,
            ),
            items.map { it.text },
        )
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 1, 2), items.map { it.group })
        items.first { it.text == R.string.report_spam }.run()
        items.first { it.text == R.string.row_move_to }.run()
        assertEquals(listOf("spam t1", "label ${LabelRequest.Mode.Move}"), ran)
    }

    @Test fun trashDeletesForeverAndMovesBackToTheInbox() {
        val items = menu(Mailbox.Trash, starred = true).map { it.text }
        assertEquals(
            listOf(
                R.string.mark_as_unread, R.string.remove_star, R.string.row_move_to_inbox, R.string.row_label, R.string.row_move_to,
                R.string.delete_forever, R.string.open_in_gmail,
            ),
            items,
        )
    }

    @Test fun spamHasNoReportSpamAndFoldersHaveNoLabel() {
        val spam = menu(Mailbox.Spam, account = "i1").map { it.text }
        assertEquals(
            listOf(R.string.mark_as_unread, R.string.star, R.string.row_move_to_inbox, R.string.row_move_to, R.string.move_to_trash),
            spam,
        )
        // Sent: neither Mark done nor Move to inbox.
        val sent = menu(Mailbox.Sent, account = "i1").map { it.text }
        assertEquals(listOf(R.string.mark_as_unread, R.string.star, R.string.row_move_to, R.string.move_to_trash, R.string.report_spam), sent)
    }
}
