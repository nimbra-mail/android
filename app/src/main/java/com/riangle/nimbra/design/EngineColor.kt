package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.model.LabelTree
import com.riangle.nimbra.model.MailLabel

// The colours an account or a label is given: the engine's palette (`colorPalette()`, Gmail's
// own, as on the Mac), kept as `#rrggbb`. They are not Figma variables: the user picks them,
// so they are drawn as they are, in Light and Dark alike (the colour Gmail shows). Turned into
// a `Color` here and nowhere else (iOS: EngineColor.swift).

/** An engine colour (`#rrggbb`, any case). Null for none, and for anything else. */
fun engineColor(hex: String?): Color? {
    if (hex == null || hex.length != 7 || hex[0] != '#') return null
    if (!hex.drop(1).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val value = hex.drop(1).toInt(16)
    return Color(red = (value shr 16) and 0xFF, green = (value shr 8) and 0xFF, blue = value and 0xFF)
}

/** The account's colour, for what is selected while it is shown; null for the accent. */
val Account.tint: Color? get() = engineColor(color)

/**
 * What is selected, tinted with an account's colour as lightly as surface/selected is with the
 * accent (9% in Light, 13% in Dark); surface/selected without one.
 */
fun NimbraColors.selected(tint: Color?): Color = tint?.copy(alpha = if (isDark) 0.13f else 0.09f) ?: surfaceSelected

/**
 * An account's colour for what is selected while it is shown ([Account.tint]): the accent's
 * place in the rows inside it. Null keeps the accent.
 */
val LocalAccountTint = compositionLocalOf<Color?> { null }

/** The tint of a label's tag: its colour, else by its place. */
@Composable
fun labelTint(label: MailLabel): Color = engineColor(label.color) ?: labelTint(label.index)

/** The tint of a label's tag in the tree: its own colour, else the top label's, else by the top label's place. */
@Composable
fun labelTint(node: LabelTree.Node): Color = engineColor(node.label.color) ?: engineColor(node.topColor) ?: labelTint(node.tintIndex)

/** An account's colour as a small dot after its name in account rows; nothing without one. */
@Composable
fun AccountColorDot(account: Account, modifier: Modifier = Modifier) {
    val tint = account.tint ?: return
    Box(modifier.size(8.dp).background(tint, CircleShape).clearAndSetSemantics {})
}
