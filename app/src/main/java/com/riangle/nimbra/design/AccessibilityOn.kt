package com.riangle.nimbra.design

import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Whether anything reads the screen or acts on it for the user (TalkBack, Switch Access, Voice
 * Access…): what a long list prepares for them alone is left out while there is none.
 */
val LocalAccessibilityOn = staticCompositionLocalOf { true }

/** [LocalAccessibilityOn]'s value, as it is turned on and off. */
@Composable
fun rememberAccessibilityOn(): State<Boolean> {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    val on = remember(manager) { mutableStateOf(manager?.isEnabled != false) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.AccessibilityStateChangeListener { on.value = it }
        manager?.addAccessibilityStateChangeListener(listener)
        on.value = manager?.isEnabled != false
        onDispose { manager?.removeAccessibilityStateChangeListener(listener) }
    }
    return on
}
