package com.riangle.nimbra.model

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The toast and its Undo (iOS: AppModel+Sending.swift's show and run).

/**
 * The toasts the window shows, from the top, two at most: the one up, over the latest message
 * still in its undo time.
 */
val AppState.windowToasts: List<Toast> get() = listOfNotNull(toast, heldSendToasts.lastOrNull())

/** The toast the Undo key acts on: the newest, or the held message's under it. */
val AppState.newestUndoToast: Toast? get() = windowToasts.firstOrNull { it.hasUndo }

/**
 * Shows [toast], replacing the one up, or over it while that one can still take a message back
 * (`heldSendToasts`), with [undo] as its action when given; it goes after
 * its duration unless another took its place. [cancel] adds Cancel before it, which leaves
 * the toast up (an action on many conversations stopping). With [open], its action is Open
 * instead of Undo.
 */
fun AppModel.show(toast: Toast, cancel: (suspend () -> Unit)? = null, open: (suspend () -> Unit)? = null, undo: (suspend () -> Unit)? = null) {
    // Away from the front: kept, without its Undo, for when the app is back (`enteredForeground`).
    if (inBackground) {
        heldToast = toast.copy(undo = null, open = null, undoSend = null, countdown = null, cancel = null, progress = null)
        return
    }
    toastUndos.clear()
    var shown = toast
    if (undo != null) {
        val id = undoIds.incrementAndGet()
        toastUndos[id] = undo
        shown = shown.copy(undo = id)
    }
    if (open != null) {
        val id = undoIds.incrementAndGet()
        toastUndos[id] = open
        shown = shown.copy(open = id)
    }
    if (cancel != null) {
        val id = undoIds.incrementAndGet()
        toastUndos[id] = cancel
        shown = shown.copy(cancel = id)
    }
    _state.update { state ->
        val up = state.toast?.takeIf { toast -> state.outbox.any { it.id == toast.undoSend && it.stage == OutboxItem.Stage.Held } }
        state.copy(toast = shown, heldSendToasts = if (up == null) state.heldSendToasts else state.heldSendToasts + up)
    }
    val duration = shown.durationMs ?: return
    work.launch {
        toastSleep(duration)
        if (_state.value.toast?.id == shown.id) dismissToast()
    }
}

/**
 * Undo or Open, from [toast] (the Undo key: the newest that has Undo): the toast goes, and what it
 * offered runs (Undo send takes the message back).
 */
fun AppModel.undoToast(toast: Toast? = _state.value.newestUndoToast) {
    toast?.undoSend?.let { item ->
        work.launch { undoSend(item) }
        return
    }
    val id = toast?.undo ?: toast?.open ?: return
    val undo = toastUndos.remove(id) ?: return
    dismissToast()
    work.launch { undo() }
}

/** Cancel, from the toast: what it stops runs, and the toast stays up without it. */
fun AppModel.cancelToast() {
    val id = _state.value.toast?.cancel ?: return
    val cancel = toastUndos.remove(id) ?: return
    _state.update { state -> state.copy(toast = state.toast?.let { if (it.cancel == id) it.copy(cancel = null) else it }) }
    work.launch { cancel() }
}

/** Takes the toast down; a held message's under it takes its place. */
fun AppModel.dismissToast() {
    toastUndos.clear()
    _state.update { it.copy(toast = it.heldSendToasts.lastOrNull(), heldSendToasts = it.heldSendToasts.dropLast(1)) }
}

/** The message was taken back or is leaving: its toast is no longer under another. */
internal fun AppModel.dropHeldSendToast(id: Long) =
    _state.update { state -> state.copy(heldSendToasts = state.heldSendToasts.filter { it.undoSend != id }) }

private val undoIds = AtomicLong()
