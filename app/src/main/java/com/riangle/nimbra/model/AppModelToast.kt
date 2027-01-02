package com.riangle.nimbra.model

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The toast and its Undo (iOS: AppModel+Sending.swift's show and run).

/**
 * Shows [toast], replacing any other, with [undo] as its action when given; it goes after
 * its duration unless another took its place. [cancel] adds Cancel before it, which leaves
 * the toast up (an action on many conversations stopping).
 */
fun AppModel.show(toast: Toast, cancel: (suspend () -> Unit)? = null, undo: (suspend () -> Unit)? = null) {
    // Away from the front: kept, without its Undo, for when the app is back (`enteredForeground`).
    if (inBackground) {
        heldToast = toast.copy(undo = null, undoSend = null, countdown = null, cancel = null, progress = null)
        return
    }
    toastUndos.clear()
    var shown = toast
    if (undo != null) {
        val id = undoIds.incrementAndGet()
        toastUndos[id] = undo
        shown = shown.copy(undo = id)
    }
    if (cancel != null) {
        val id = undoIds.incrementAndGet()
        toastUndos[id] = cancel
        shown = shown.copy(cancel = id)
    }
    _state.update { it.copy(toast = shown) }
    val duration = shown.durationMs ?: return
    work.launch {
        toastSleep(duration)
        if (_state.value.toast?.id == shown.id) dismissToast()
    }
}

/** Undo, from the toast: the toast goes, and what it offered runs (Undo send takes the message back). */
fun AppModel.undoToast() {
    _state.value.toast?.undoSend?.let { item ->
        work.launch { undoSend(item) }
        return
    }
    val id = _state.value.toast?.undo ?: return
    val undo = toastUndos.remove(id) ?: return
    dismissToast()
    work.launch {
        undo()
        // What Undo brought back is found again.
        if (_state.value.search.answered != null) searchAgain()
    }
}

/** Cancel, from the toast: what it stops runs, and the toast stays up without it. */
fun AppModel.cancelToast() {
    val id = _state.value.toast?.cancel ?: return
    val cancel = toastUndos.remove(id) ?: return
    _state.update { state -> state.copy(toast = state.toast?.let { if (it.cancel == id) it.copy(cancel = null) else it }) }
    work.launch { cancel() }
}

fun AppModel.dismissToast() {
    toastUndos.clear()
    _state.update { it.copy(toast = null) }
}

private val undoIds = AtomicLong()
