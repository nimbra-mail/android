package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A card in amber for something to decide on: a key that changed, a message that cannot be encrypted. */
@Composable
fun WarningCard(modifier: Modifier = Modifier, spacing: Dp = 12.dp, padding: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) {
    val amber = NimbraTheme.colors.accentAmber
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(amber.copy(alpha = 0.10f), shape)
            .border(1.dp, amber.copy(alpha = 0.25f), shape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** A small button on a card: in the accent's tint for what it is for ([accent]), plain otherwise. */
@Composable
fun PillButton(title: String, accent: Boolean, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(16.dp)
    // 48 dp to the finger, whatever the pill's own height.
    Box(modifier.heightIn(min = 48.dp).clip(shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            title,
            style = NimbraTextStyle.SubheadMedium.style,
            color = if (accent) colors.accent else colors.textPrimary,
            modifier = Modifier
                .alpha(if (enabled) 1f else 0.5f)
                .background(if (accent) colors.accent.copy(alpha = 0.16f) else colors.surfaceHover, shape)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}
