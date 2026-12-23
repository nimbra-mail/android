package com.riangle.nimbra.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import java.util.WeakHashMap

/**
 * Keeps the window this is in out of screenshots, screen recordings and Recents while it is
 * shown: a passphrase is typed here, or a secret key is taken in or handed out. A sheet or a
 * dialog is a window of its own over the activity's, so both are kept.
 */
@Composable
fun SecureWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val windows = listOfNotNull(view.dialogWindow(), view.context.activity()?.window).distinct()
        windows.forEach(SecuredWindows::add)
        onDispose { windows.forEach(SecuredWindows::remove) }
    }
}

/** The windows kept secure, and by how many screens: one page leaving as the next arrives does not open the window between them. */
private object SecuredWindows {
    private val held = WeakHashMap<Window, Int>()

    fun add(window: Window) {
        held[window] = (held[window] ?: 0) + 1
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun remove(window: Window) {
        val left = (held[window] ?: return) - 1
        if (left > 0) {
            held[window] = left
        } else {
            held.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private fun View.dialogWindow(): Window? {
    var at: Any? = this
    while (at is View) {
        if (at is DialogWindowProvider) return at.window
        at = at.parent
    }
    return null
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
