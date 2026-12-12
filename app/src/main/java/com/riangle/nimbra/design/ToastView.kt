package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The kit's Toast, floating over the tab bar (iOS: ToastView): a glyph, a sentence in Subhead
 * Medium and at most one action ([action], Undo), a 44 dp target in the accent. TalkBack
 * reads it as it comes.
 */
@Composable
fun ToastView(icon: NimbraIcon, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val colors = NimbraTheme.colors
    Row(
        modifier
            .padding(horizontal = 20.dp)
            .heightIn(min = 56.dp)
            .glass(CircleShape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = 18.dp, end = if (action == null) 18.dp else 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, size = 18.dp, tint = colors.textSecondary)
        Text(
            text,
            style = NimbraTextStyle.SubheadMedium.style,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
        )
        if (action != null) {
            Text(
                action,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.accent,
                maxLines = 1,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceSelected, CircleShape)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}
