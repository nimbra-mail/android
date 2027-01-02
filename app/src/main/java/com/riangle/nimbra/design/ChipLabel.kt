package com.riangle.nimbra.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * The kit's Chip (iOS: ChipLabel): a capsule with its title (and a glyph, a count, or a mark after it),
 * selected in the accent's tint. The split inbox's categories and Search's
 * filters. [modifier] goes inside the capsule, so a click's ripple keeps to its shape.
 */
@Composable
fun ChipLabel(title: String, isSelected: Boolean, modifier: Modifier = Modifier, icon: NimbraIcon? = null, count: Int = 0, trailing: NimbraIcon? = null) {
    val colors = NimbraTheme.colors
    val fill by animateColorAsState(if (isSelected) colors.surfaceSelected else colors.surfaceHover, label = "chip fill")
    val edge by animateColorAsState(if (isSelected) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle, label = "chip edge")
    val text by animateColorAsState(if (isSelected) colors.textPrimary else colors.textSecondary, label = "chip text")
    val accent by animateColorAsState(if (isSelected) colors.accent else colors.textTertiary, label = "chip accent")
    Row(
        Modifier
            .clip(CircleShape)
            .background(fill, CircleShape)
            .border(1.dp, edge, CircleShape)
            .then(modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, size = 14.dp, tint = accent)
        Text(title, style = NimbraTextStyle.SubheadMedium.style, color = text, maxLines = 1)
        if (count > 0) Text("$count", style = NimbraTextStyle.Caption.style, color = accent)
        if (trailing != null) Icon(trailing, size = 14.dp, tint = accent)
    }
}
