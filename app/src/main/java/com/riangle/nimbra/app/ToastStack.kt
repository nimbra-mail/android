package com.riangle.nimbra.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Toast
import com.riangle.nimbra.model.cancelToast
import com.riangle.nimbra.model.undoToast
import com.riangle.nimbra.model.windowToasts

/**
 * The window's toasts ([windowToasts]), newest on top: a message still in its undo time keeps
 * its own under whatever is said after it. [modifier] places the lowest one. (iOS: ToastStack.)
 */
@Composable
fun ToastStack(model: AppModel, state: AppState, modifier: Modifier = Modifier) {
    val toasts = state.windowToasts
    val shown = remember { mutableStateListOf<Shown>() }
    LaunchedEffect(toasts) {
        for (gone in shown) if (toasts.none { it.id == gone.id }) gone.visible.targetState = false
        for (toast in toasts.asReversed()) {
            val known = shown.firstOrNull { it.id == toast.id }
            if (known == null) {
                shown.add(0, Shown(toast))
            } else {
                known.toast = toast
                known.visible.targetState = true
            }
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        for (one in shown) {
            key(one.id) {
                AnimatedVisibility(
                    visibleState = one.visible,
                    enter = slideInVertically { it } + expandVertically(tween(250), clip = false) + fadeIn(tween(250)),
                    exit = slideOutVertically { it } + shrinkVertically(tween(200), clip = false) + fadeOut(tween(200)),
                ) {
                    val toast = one.toast
                    // The space to the one under it goes with it; the lowest sits on [modifier]'s foot.
                    Box(Modifier.padding(top = 8.dp)) {
                        ToastHost(toast, onUndo = { model.undoToast(toast) }, onCancel = { model.cancelToast() })
                    }
                }
                if (one.visible.isIdle && !one.visible.currentState) LaunchedEffect(Unit) { shown.remove(one) }
            }
        }
    }
}

/** A toast in the stack, until it has left. */
private class Shown(toast: Toast) {
    val id = toast.id
    var toast by mutableStateOf(toast)
    val visible = MutableTransitionState(false).apply { targetState = true }
}
