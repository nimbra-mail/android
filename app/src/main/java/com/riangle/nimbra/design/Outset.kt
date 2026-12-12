package com.riangle.nimbra.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Takes [reach] less on every side in the layout than it draws and takes touches in: a 44 dp
 * target around a small glyph, reaching over the padding around it.
 */
fun Modifier.outset(reach: Dp): Modifier = layout { measurable, constraints ->
    val px = reach.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + px * 2 else Constraints.Infinity,
            maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + px * 2 else Constraints.Infinity,
        ),
    )
    layout(maxOf(placeable.width - px * 2, 0), maxOf(placeable.height - px * 2, 0)) { placeable.place(-px, -px) }
}
