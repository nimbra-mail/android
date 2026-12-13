package com.riangle.nimbra.app.keyboard

import android.view.KeyEvent
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.FakeEngine
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.addAccount
import com.riangle.nimbra.model.beginSelecting
import com.riangle.nimbra.model.isAllSelected
import com.riangle.nimbra.model.refreshInbox
import com.riangle.nimbra.model.setInboxMergesAccounts
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hardware keyboard's shortcuts, as iOS's MailCommands and MailKeyAlternates have them. */
class MailCommandsTest {
    @Test fun keysAreTheMacs() {
        assertEquals(MailCommand.NewMessage, MailCommand.of(MailKey(KeyEvent.KEYCODE_N, command = true)))
        assertEquals(MailCommand.Reply, MailCommand.of(MailKey(KeyEvent.KEYCODE_R)))
        assertEquals(MailCommand.CheckMail, MailCommand.of(MailKey(KeyEvent.KEYCODE_R, command = true)))
        assertEquals(MailCommand.ReplyAll, MailCommand.of(MailKey(KeyEvent.KEYCODE_A)))
        assertEquals(MailCommand.Forward, MailCommand.of(MailKey(KeyEvent.KEYCODE_F)))
        assertEquals(MailCommand.ForwardAsAttachment, MailCommand.of(MailKey(KeyEvent.KEYCODE_F, shift = true)))
        assertEquals(MailCommand.Search, MailCommand.of(MailKey(KeyEvent.KEYCODE_F, command = true)))
        assertEquals(MailCommand.Done, MailCommand.of(MailKey(KeyEvent.KEYCODE_E)))
        assertEquals(MailCommand.Snooze, MailCommand.of(MailKey(KeyEvent.KEYCODE_H)))
        assertEquals(MailCommand.Star, MailCommand.of(MailKey(KeyEvent.KEYCODE_S)))
        // `!`: Shift+1.
        assertEquals(MailCommand.ReportSpam, MailCommand.of(MailKey(KeyEvent.KEYCODE_1, shift = true)))
        assertNull(MailCommand.of(MailKey(KeyEvent.KEYCODE_1)))
        assertEquals(MailCommand.ReadOrUnread, MailCommand.of(MailKey(KeyEvent.KEYCODE_U)))
        assertEquals(MailCommand.Undo, MailCommand.of(MailKey(KeyEvent.KEYCODE_Z)))
        assertEquals(MailCommand.NextThread, MailCommand.of(MailKey(KeyEvent.KEYCODE_J)))
        assertEquals(MailCommand.PreviousThread, MailCommand.of(MailKey(KeyEvent.KEYCODE_K)))
        // Ctrl+N is no single key, Shift+R nothing at all.
        assertNull(MailCommand.of(MailKey(KeyEvent.KEYCODE_N)))
        assertNull(MailCommand.of(MailKey(KeyEvent.KEYCODE_R, shift = true)))
    }

    @Test fun theSystemsKeysAreAlternates() {
        // Backspace, Delete and Ctrl+Backspace move to Trash; the arrows are J and K; Esc goes back.
        for (key in listOf(MailKey(KeyEvent.KEYCODE_DEL), MailKey(KeyEvent.KEYCODE_FORWARD_DEL), MailKey(KeyEvent.KEYCODE_DEL, command = true))) {
            assertEquals(MailCommand.Trash, MailCommand.of(key))
        }
        assertEquals(MailCommand.NextThread, MailCommand.of(MailKey(KeyEvent.KEYCODE_DPAD_DOWN)))
        assertEquals(MailCommand.PreviousThread, MailCommand.of(MailKey(KeyEvent.KEYCODE_DPAD_UP)))
        assertEquals(MailCommand.Back, MailCommand.of(MailKey(KeyEvent.KEYCODE_ESCAPE)))
        // Those the system would keep are asked for first.
        assertTrue(MailCommand.Trash.isPriority && MailCommand.NextThread.isPriority && MailCommand.Back.isPriority)
        assertFalse(MailCommand.Reply.isPriority)
    }

    @Test fun everyKeyIsOneCommandsAndTheHelperListsTheMenus() {
        // Esc is Back's, and Cancel's while selecting: the one key two commands share.
        val keys = MailCommand.entries.filter { it != MailCommand.CancelSelection }.flatMap { it.keys }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(listOf(MailCommand.Back, MailCommand.CancelSelection), MailCommand.matching(MailKey(KeyEvent.KEYCODE_ESCAPE)))
        assertEquals(listOf(MailCommand.NewMessage), MailCommand.entries.filter { it.menu == MailMenu.File })
        assertFalse(MailCommand.Back.isListed)
    }

    @Test fun starAndReadSayWhatTheyWillDo() {
        val thread = row("a", unread = true)
        assertEquals(R.string.star, MailCommand.Star.title(thread))
        assertEquals(R.string.unstar, MailCommand.Star.title(thread.copy(starred = true)))
        assertEquals(R.string.mark_as_read, MailCommand.ReadOrUnread.title(thread))
        assertEquals(R.string.mark_as_unread, MailCommand.ReadOrUnread.title(thread.copy(unread = false)))
    }

    @Test fun theThreadsKeysActOnTheThreadShownWhileNothingCoversIt() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("a", unread = true), row("b"))
        val model = model(engine, this).also { it.start() }
        model.setInboxMergesAccounts(false)
        model.refreshInbox()
        val ran = mutableListOf<String>()
        val keys = MailKeys()
        val shown = ThreadKey("g1", "a")

        // No thread beside the list (the phone): the thread's keys do nothing.
        assertFalse(MailCommands.run(MailCommand.Done, model, keys))
        assertTrue(MailCommands.isEnabled(MailCommand.CheckMail, model.state.value, keys))

        keys.thread = ThreadKeys(
            key = shown,
            previous = null,
            next = { ran += "next" },
            done = { ran += "done" },
            snooze = { ran += "snooze" },
            trash = null,
            back = null,
        )
        assertTrue(MailCommands.run(MailCommand.Done, model, keys))
        assertTrue(MailCommands.run(MailCommand.NextThread, model, keys))
        // At the list's top, in Trash, beside the list: nothing to do, the key stays the system's.
        assertFalse(MailCommands.run(MailCommand.PreviousThread, model, keys))
        assertFalse(MailCommands.run(MailCommand.Trash, model, keys))
        assertFalse(MailCommands.run(MailCommand.Back, model, keys))
        assertEquals(listOf("done", "next"), ran)

        // Star and Mark as read go to the engine.
        assertTrue(MailCommands.run(MailCommand.ReadOrUnread, model, keys))
        assertFalse(model.state.value.thread(shown)!!.unread)
        assertTrue(MailCommands.run(MailCommand.Star, model, keys))
        assertTrue(model.state.value.thread(shown)!!.starred)

        // A sheet over the mail (adding an account) keeps the keys its own.
        model.addAccount(AddAccountStart.Providers)
        assertFalse(MailCommands.run(MailCommand.Done, model, keys))
        assertFalse(MailCommands.run(MailCommand.Reply, model, keys))
        assertEquals(listOf("done", "next"), ran)
    }

    @Test fun searchIsUpOrASheetCoversTheMail() = runTest {
        val model = model(FakeEngine(listOf(gmail)), this).also { it.start() }
        val keys = MailKeys()
        var searched = 0
        keys.search = { searched++ }
        assertTrue(MailCommands.run(MailCommand.Search, model, keys))
        keys.isSearching = true
        assertFalse(MailCommands.run(MailCommand.Search, model, keys))
        assertFalse(MailCommands.run(MailCommand.CheckMail, model, keys))
        keys.isSearching = false
        model.addAccount(AddAccountStart.Providers)
        assertFalse(MailCommands.run(MailCommand.NewMessage, model, keys))
        assertEquals(1, searched)
    }

    @Test fun whileSelectingEscCancelsAndCtrlASelectsAll() = runTest {
        val engine = FakeEngine(listOf(gmail))
        val inbox = ListingKey("g1", Mailbox.Inbox)
        engine.cached[inbox] = listOf(row("a"), row("b"))
        val model = model(engine, this).also { it.start() }
        model.setInboxMergesAccounts(false)
        model.refreshInbox()
        val keys = MailKeys()
        val selectAll = MailCommand.of(MailKey(KeyEvent.KEYCODE_A, command = true))
        assertEquals(MailCommand.SelectAll, selectAll)
        assertFalse(MailCommand.SelectAll.isListed || MailCommand.CancelSelection.isListed)
        // Not selecting: the keys stay the system's.
        assertFalse(MailCommands.run(MailCommand.SelectAll, model, keys))
        assertFalse(MailCommands.run(MailCommand.CancelSelection, model, keys))

        model.beginSelecting(inbox)
        assertTrue(MailCommands.run(MailCommand.SelectAll, model, keys))
        assertTrue(model.state.value.isAllSelected)
        assertTrue(MailCommands.run(MailCommand.CancelSelection, model, keys))
        assertNull(model.state.value.selection)
    }
}
