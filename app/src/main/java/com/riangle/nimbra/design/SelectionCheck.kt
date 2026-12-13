package com.riangle.nimbra.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The circle before a thread's row while threads are being selected (iOS: SelectionCheck):
 * empty, or filled in the accent with the kit's check. Drawn only; the row says whether it is
 * selected (a state, not this).
 */
@Composable
fun SelectionCheck(isOn: Boolean, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    AnimatedContent(
        targetState = isOn,
        modifier = modifier.size(SelectionCheckSize),
        transitionSpec = { (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.8f)) togetherWith fadeOut(tween(150)) },
        label = "check",
    ) { on ->
        if (on) {
            Box(Modifier.size(SelectionCheckSize).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(NimbraIcon.Check, size = 14.dp, tint = colors.onAccent)
            }
        } else {
            Box(Modifier.size(SelectionCheckSize).border(1.5.dp, colors.borderStrong, CircleShape))
        }
    }
}

/** The check's diameter. */
val SelectionCheckSize = 24.dp
