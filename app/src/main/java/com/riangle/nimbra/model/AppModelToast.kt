package com.riangle.nimbra.model

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The toast and its Undo (iOS: AppModel+Sending.swift's show and run).

/**
 * Shows [toast], replacing any other, with [undo] as its action when given; it goes after
 * its duration unless another took its place.
 */
fun AppModel.show(toast: Toast, undo: (suspend () -> Unit)? = null) {
    toastUndos.clear()
    val shown = if (undo != null) {
        val id = undoIds.incrementAndGet()
        toastUndos[id] = undo
        toast.copy(undo = id)
    } else {
        toast
    }
    _state.update { it.copy(toast = shown) }
    val duration = shown.durationMs ?: return
    work.launch {
        toastSleep(duration)
        if (_state.value.toast?.id == shown.id) dismissToast()
    }
}

/** Undo, from the toast: the toast goes, and what it offered runs. */
fun AppModel.undoToast() {
    val id = _state.value.toast?.undo ?: return
    val undo = toastUndos.remove(id) ?: return
    dismissToast()
    work.launch { undo() }
}

fun AppModel.dismissToast() {
    toastUndos.clear()
    _state.update { it.copy(toast = null) }
}

private val undoIds = AtomicLong()
