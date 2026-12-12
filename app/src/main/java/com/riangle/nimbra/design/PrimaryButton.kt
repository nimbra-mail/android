package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * The kit's Button (Kind=Primary): the brand gradient, its title in Headline on top, a soft
 * violet glow under it. Dimmed while it cannot be used.
 */
@Composable
fun PrimaryButton(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            // The glow outside the dimming layer, which would cut it at the button's edge.
            .dropShadow(shape, Shadow(radius = 12.dp, color = colors.accent.copy(alpha = if (enabled) 0.35f else 0.175f), offset = DpOffset(0.dp, 8.dp)))
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(Brand.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = NimbraTextStyle.Headline.style, color = colors.onAccent)
    }
}
