package com.riangle.nimbra.app.keyboard

import android.content.Context
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState

/**
 * Takes the hardware keyboard's mail shortcuts ([MailCommand]) for everything under it. The
 * keys the system would keep for itself (Delete, the arrows, Esc: iOS's PriorityKeys) are
 * asked first ([onPreviewKeyEvent]); the rest only once nothing under it took them
 * ([onKeyEvent]), so a field being typed in keeps its letters. It holds the focus while the
 * mail is in front, for the keys to reach it.
 */
@Composable
fun Modifier.mailKeys(model: AppModel, keys: MailKeys, isInFront: Boolean): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(isInFront) {
        if (isInFront) runCatching { focus.requestFocus() }
    }
    return this
        .focusRequester(focus)
        .focusable()
        .onPreviewKeyEvent { take(it, model, keys, priority = true) }
        .onKeyEvent { take(it, model, keys, priority = false) }
}

private fun take(event: KeyEvent, model: AppModel, keys: MailKeys, priority: Boolean): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val native = event.nativeKeyEvent
    if (native.isAltPressed) return false
    val key = MailKey(native.keyCode, command = native.isCtrlPressed || native.isMetaPressed, shift = native.isShiftPressed)
    // The first that can run now takes it (Esc: Back, or Cancel while selecting).
    return MailCommand.matching(key).filter { it.isPriority == priority }.any { MailCommands.run(it, model, keys) }
}

/**
 * The shortcuts as the Keyboard Shortcuts Helper lists them (Meta + /), in iOS's menus:
 * File, Message and Mailbox, each command by its first key.
 */
fun mailShortcutGroups(context: Context, state: AppState, keys: MailKeys?): List<KeyboardShortcutGroup> {
    val thread = keys?.thread?.let { state.thread(it.key) }
    return MailMenu.entries.map { menu ->
        val items = MailCommand.entries.filter { it.menu == menu && it.isListed }.map { command ->
            val key = command.keys.first()
            var modifiers = 0
            if (key.command) modifiers = modifiers or android.view.KeyEvent.META_CTRL_ON
            if (key.shift) modifiers = modifiers or android.view.KeyEvent.META_SHIFT_ON
            KeyboardShortcutInfo(context.getString(command.title(thread)), key.keyCode, modifiers)
        }
        KeyboardShortcutGroup(context.getString(menu.title), items)
    }
}
