package com.riangle.nimbra.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/**
 * The system's reorder handle as 06 · Mailboxes · Edit accounts shows it: three short lines.
 * Decorative: the row it moves is what TalkBack reads, with its own move actions.
 */
@Composable
fun ReorderHandle(modifier: Modifier = Modifier) {
    val color = NimbraTheme.colors.textTertiary
    Canvas(modifier.size(width = 18.dp, height = 12.dp)) {
        val stroke = 1.5.dp.toPx()
        for (line in 0..2) {
            val y = stroke / 2 + line * (size.height - stroke) / 2
            drawLine(color, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
        }
    }
}
