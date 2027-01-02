package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The floating chrome's measures (iOS: FloatingChrome): the glass buttons at the top of a
 * screen and the gaps between them and the title.
 */
object FloatingChrome {
    /** The kit's Glass Button, which the account avatar matches. */
    val itemSize = 44.dp
    val glyphSize = 20.dp
    /** From the screen's edges (Figma: the Inbox's account at 20, More ending 20 from the side). */
    val margin = 20.dp
    /** Between two glass buttons side by side (Search and More). */
    val itemGap = 12.dp
    /** Between the title and the buttons beside it. */
    val titleGap = 12.dp
}

/**
 * The app's stand-in for Liquid Glass: a translucent raised surface with the kit's hairline,
 * over what scrolls under it. Floating bars and round buttons wear it.
 */
@Composable
fun Modifier.glass(shape: Shape = CircleShape): Modifier {
    val colors = NimbraTheme.colors
    return this
        .clip(shape)
        .background(colors.surfaceRaised.copy(alpha = GlassOpacity), shape)
        .background(colors.surfaceGlass, shape)
        .border(1.dp, colors.borderSubtle, shape)
}

/** How much of what is under the glass is hidden. */
private const val GlassOpacity = 0.97f

/**
 * A kit glyph on a 44 dp glass circle: the top bar's buttons (Search, More, Appearance, a
 * thread's Star). [label] is what TalkBack reads; [tint] colours the glyph (Star's amber),
 * and [selected], when given, is its state.
 */
@Composable
fun GlassIconButton(
    icon: NimbraIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = NimbraTheme.colors.textPrimary,
    selected: Boolean? = null,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .size(FloatingChrome.itemSize)
            .glass()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                if (selected != null) this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = FloatingChrome.glyphSize, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}
