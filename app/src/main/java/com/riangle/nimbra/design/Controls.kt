package com.riangle.nimbra.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The kit's Button (Kind=Secondary) with a provider's logo: Continue with Google. */
@Composable
fun ProviderButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    logo: @Composable () -> Unit,
) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(colors.surfaceRaised)
            .border(1.dp, colors.borderStrong, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clearAndSetSemantics {}) { logo() }
        Text(title, style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
    }
}

/** The kit's Button (Kind=Secondary) without a logo: Later, beside or in place of a [PrimaryButton]. */
@Composable
fun SecondaryButton(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(colors.surfaceRaised)
            .border(1.dp, colors.borderStrong, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
    }
}

/**
 * The kit's Pill: a label's name after a small dot, or after a mailbox's glyph ([icon], where
 * a search result is, as the Mac's search shows it).
 */
@Composable
fun LabelPill(name: String, modifier: Modifier = Modifier, dot: Color = NimbraTheme.colors.accent, icon: NimbraIcon? = null) {
    val colors = NimbraTheme.colors
    Row(
        modifier = modifier
            .background(colors.surfaceHover, CircleShape)
            .border(1.dp, colors.borderSubtle, CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(if (icon == null) 6.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, size = 11.dp, tint = colors.textTertiary) else Box(Modifier.size(6.dp).background(dot, CircleShape))
        Text(name, style = NimbraTextStyle.Caption.style, color = colors.textSecondary, maxLines = 1)
    }
}

/** An overline over a list's section ("TODAY"), read as a heading. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, color: Color = NimbraTheme.colors.textFaint) {
    Text(
        text = title.uppercase(),
        style = NimbraTextStyle.Overline.style,
        color = color,
        modifier = modifier.semantics { heading() },
    )
}

/** Microsoft's four squares, drawn. */
@Composable
fun MicrosoftLogo(size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val square = this.size.width * 0.425f
        val gap = this.size.width * 0.05f
        val inset = (this.size.width - square * 2 - gap) / 2
        Brand.microsoft.forEachIndexed { index, color ->
            val x = inset + (index % 2) * (square + gap)
            val y = inset + (index / 2) * (square + gap)
            drawRect(color, Offset(x, y), Size(square, square))
        }
    }
}
