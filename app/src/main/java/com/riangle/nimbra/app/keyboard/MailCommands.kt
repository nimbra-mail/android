package com.riangle.nimbra.app.keyboard

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.runtime.staticCompositionLocalOf
import com.riangle.nimbra.R
import com.riangle.nimbra.model.Answer
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.checkMailNow
import com.riangle.nimbra.model.defaultFrom
import com.riangle.nimbra.model.endSelecting
import com.riangle.nimbra.model.selectAll
import com.riangle.nimbra.model.mailIsInFront
import com.riangle.nimbra.model.newestUndoToast
import com.riangle.nimbra.model.markRead
import com.riangle.nimbra.model.markUnread
import com.riangle.nimbra.model.replyAllReachesOthers
import com.riangle.nimbra.model.startAnswer
import com.riangle.nimbra.model.startCompose
import com.riangle.nimbra.model.toggleStar
import com.riangle.nimbra.model.undoToast
import kotlinx.coroutines.launch

/**
 * What the keyboard can do to the thread shown beside the list (iOS: ThreadKeys): set by the
 * tablet's thread column ([com.riangle.nimbra.app.regular.ThreadColumn]), run by [MailCommands].
 */
class ThreadKeys(
    val key: ThreadKey,
    /** The thread above and below in the list; null at its ends. */
    val previous: (() -> Unit)?,
    val next: (() -> Unit)?,
    val done: () -> Unit,
    val snooze: () -> Unit,
    /** Null in Trash, where it would be for good: that asks first, from the thread's menu. */
    val trash: (() -> Unit)?,
    /** Back to the list from the thread shown on its own (03 · Thread); null beside it. */
    val back: (() -> Unit)?,
    /** Report spam (the Mac's `!`); null in Spam and Trash. */
    val spam: (() -> Unit)? = null,
)

/**
 * What the layout on screen offers the keyboard: the thread shown beside the list, Search,
 * and whether Search is up. The root puts one in [LocalMailKeys]; the activity lists its
 * shortcuts from it (Keyboard Shortcuts Helper). Read only when a key is pressed, so the
 * layouts set it as they draw, without drawing again.
 */
class MailKeys {
    var thread: ThreadKeys? = null
    /** Opens Search in the layout on screen. */
    var search: (() -> Unit)? = null
    var isSearching: Boolean = false
}

/** The layout's [MailKeys]; null outside the signed-in app. */
val LocalMailKeys = staticCompositionLocalOf<MailKeys?> { null }

/** The menus iOS puts the shortcuts in, as the Keyboard Shortcuts Helper's groups. */
enum class MailMenu(@StringRes val title: Int) {
    File(R.string.keyboard_file),
    Message(R.string.keyboard_message),
    Mailbox(R.string.keyboard_mailbox),
}

/**
 * A key and its modifiers: [command] is Ctrl (or Meta, the Mac keyboard's ⌘), what iOS's ⌘
 * shortcuts are on Android.
 */
data class MailKey(val keyCode: Int, val command: Boolean = false, val shift: Boolean = false)

/**
 * The hardware keyboard's shortcuts, as on the Mac (desktop's `shortcuts.rs`) and the iPad
 * (iOS: MailCommands, MailKeyAlternates). The first key of each is the one the Keyboard
 * Shortcuts Helper lists; the others are the alternates iOS adds (Delete and Ctrl+Backspace
 * for Trash, the arrows for J and K, Esc for Back; while selecting, Esc to cancel and Ctrl+A to
 * select all).
 */
enum class MailCommand(val menu: MailMenu, val keys: List<MailKey>, val isPriority: Boolean = false) {
    NewMessage(MailMenu.File, listOf(MailKey(KeyEvent.KEYCODE_N, command = true))),
    Reply(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_R))),
    ReplyAll(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_A))),
    Forward(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_F))),
    ForwardAsAttachment(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_F, shift = true))),
    Done(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_E))),
    Snooze(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_H))),
    // Backspace (DEL on Android), Delete (FORWARD_DEL) and Ctrl+Backspace, which the system
    // would keep for itself otherwise (iOS: PriorityKeys).
    Trash(
        MailMenu.Message,
        listOf(MailKey(KeyEvent.KEYCODE_DEL), MailKey(KeyEvent.KEYCODE_FORWARD_DEL), MailKey(KeyEvent.KEYCODE_DEL, command = true)),
        isPriority = true,
    ),
    // `!`, Shift+1 on Android's keyboards, as on the Mac.
    ReportSpam(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_1, shift = true))),
    Star(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_S))),
    ReadOrUnread(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_U))),
    Undo(MailMenu.Message, listOf(MailKey(KeyEvent.KEYCODE_Z))),
    NextThread(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_J), MailKey(KeyEvent.KEYCODE_DPAD_DOWN)), isPriority = true),
    PreviousThread(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_K), MailKey(KeyEvent.KEYCODE_DPAD_UP)), isPriority = true),
    Search(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_F, command = true))),
    CheckMail(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_R, command = true))),
    // Esc: back to the list from the thread on its own. Not in iOS's menus, so not listed.
    Back(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_ESCAPE)), isPriority = true),
    // While selecting: Esc cancels, Ctrl+A picks every row (taken only then, so a field's
    // Select all keeps its keys otherwise). Not listed, as on iOS.
    CancelSelection(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_ESCAPE)), isPriority = true),
    SelectAll(MailMenu.Mailbox, listOf(MailKey(KeyEvent.KEYCODE_A, command = true)), isPriority = true);

    /**
     * Its name in the Keyboard Shortcuts Helper, as iOS's menu has it: Star or Unstar, and
     * Mark as read or unread, by the thread shown.
     */
    @StringRes
    fun title(thread: com.riangle.nimbra.core.ThreadRow?): Int = when (this) {
        NewMessage -> R.string.compose_new_message
        Reply -> R.string.reply
        ReplyAll -> R.string.reply_all
        Forward -> R.string.forward
        ForwardAsAttachment -> R.string.forward_as_attachment
        Done -> R.string.done
        Snooze -> R.string.snooze
        Trash -> R.string.move_to_trash
        ReportSpam -> R.string.report_spam
        Star -> if (thread?.starred == true) R.string.unstar else R.string.star
        ReadOrUnread -> if (thread?.unread == true) R.string.mark_as_read else R.string.mark_as_unread
        Undo -> R.string.undo
        NextThread -> R.string.next_thread
        PreviousThread -> R.string.previous_thread
        Search -> R.string.search
        CheckMail -> R.string.check_for_new_mail
        Back -> R.string.back_to_inbox
        CancelSelection -> R.string.cancel
        SelectAll -> R.string.select_all
    }

    /** Listed in the Keyboard Shortcuts Helper (Esc and the selection's keys, iOS's alternates, are not). */
    val isListed: Boolean get() = this != Back && this != CancelSelection && this != SelectAll

    companion object {
        /** The command a key press is, if any: Ctrl or Meta, Shift, and no Alt, as each says. */
        fun of(key: MailKey): MailCommand? = entries.firstOrNull { key in it.keys }

        /** Every command a key press can be, in order: Esc goes back, or cancels a selection. */
        fun matching(key: MailKey): List<MailCommand> = entries.filter { key in it.keys }
    }
}

/**
 * Runs the keyboard's commands on the model (iOS: MailCommands): the thread's only while
 * nothing covers the mail ([mailIsInFront]); text being typed keeps its keys (fields take them
 * before the layout sees them).
 */
object MailCommands {
    /** Whether [command] can run now: what iOS's menu items are enabled for. */
    fun isEnabled(command: MailCommand, state: AppState, keys: MailKeys): Boolean {
        val inFront = state.mailIsInFront(keys.isSearching)
        val shown = if (inFront) keys.thread else null
        return when (command) {
            MailCommand.NewMessage -> inFront && state.defaultFrom != null
            MailCommand.Reply, MailCommand.Forward, MailCommand.ForwardAsAttachment,
            MailCommand.Done, MailCommand.Snooze -> shown != null
            // Not once the latest message shows it would reach no one Reply does not.
            MailCommand.ReplyAll -> shown != null && state.replyAllReachesOthers(shown.key) != false
            MailCommand.Trash -> shown?.trash != null
            MailCommand.ReportSpam -> shown?.spam != null
            MailCommand.Star, MailCommand.ReadOrUnread -> shown?.let { state.thread(it.key) } != null
            MailCommand.Undo -> inFront && state.newestUndoToast != null
            MailCommand.NextThread -> shown?.next != null
            MailCommand.PreviousThread -> shown?.previous != null
            MailCommand.Search -> inFront && keys.search != null
            MailCommand.CheckMail -> inFront
            MailCommand.Back -> shown?.back != null
            MailCommand.CancelSelection, MailCommand.SelectAll -> inFront && state.selection != null
        }
    }

    /** Runs [command] if it can run now; whether it did (the key is then taken). */
    fun run(command: MailCommand, model: AppModel, keys: MailKeys): Boolean {
        val state = model.state.value
        if (!isEnabled(command, state, keys)) return false
        val shown = keys.thread
        when (command) {
            MailCommand.NewMessage -> model.startCompose()
            MailCommand.Reply -> shown?.let { model.startAnswer(Answer.Reply, it.key) }
            MailCommand.ReplyAll -> shown?.let { model.startAnswer(Answer.ReplyAll, it.key) }
            MailCommand.Forward -> shown?.let { model.startAnswer(Answer.Forward, it.key) }
            MailCommand.ForwardAsAttachment -> shown?.let { model.startAnswer(Answer.ForwardAsAttachment, it.key) }
            MailCommand.Done -> shown?.done?.invoke()
            MailCommand.Snooze -> shown?.snooze?.invoke()
            MailCommand.Trash -> shown?.trash?.invoke()
            MailCommand.ReportSpam -> shown?.spam?.invoke()
            MailCommand.Star -> shown?.let { model.work.launch { model.toggleStar(it.key) } }
            MailCommand.ReadOrUnread -> shown?.let { thread ->
                model.work.launch {
                    if (model.state.value.thread(thread.key)?.unread == true) model.markRead(thread.key) else model.markUnread(thread.key)
                }
            }
            MailCommand.Undo -> model.undoToast()
            MailCommand.NextThread -> shown?.next?.invoke()
            MailCommand.PreviousThread -> shown?.previous?.invoke()
            MailCommand.Search -> keys.search?.invoke()
            MailCommand.CheckMail -> model.checkMailNow()
            MailCommand.Back -> shown?.back?.invoke()
            MailCommand.CancelSelection -> model.endSelecting()
            MailCommand.SelectAll -> model.work.launch { model.selectAll() }
        }
        return true
    }
}
