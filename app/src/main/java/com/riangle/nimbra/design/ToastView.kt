package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import com.riangle.nimbra.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The kit's Toast, floating over the tab bar (iOS: ToastView): a glyph ([iconTint]: amber for
 * offline), a sentence in Subhead Medium and at most one action ([action], Undo), a 44 dp target
 * in the accent. While its action has a time ([countdown], Undo send's window in ms since 1970),
 * a bar along its foot runs out with it. TalkBack reads it as it comes.
 *
 * While an action on many conversations goes out, a [ProgressRing] takes the glyph's place
 * ([progress], 0 to 1), and [cancel] (Cancel) stands before Undo, quieter than it (Figma:
 * Action queue · Toast). [isWorking]: a turning ring there, while something whose end is not known goes on.
 */
@Composable
fun ToastView(
    icon: NimbraIcon,
    text: String,
    modifier: Modifier = Modifier,
    iconTint: Color = NimbraTheme.colors.textSecondary,
    action: String? = null,
    onAction: () -> Unit = {},
    countdown: LongRange? = null,
    cancel: String? = null,
    onCancel: () -> Unit = {},
    progress: Float? = null,
    isWorking: Boolean = false,
) {
    Box(
        modifier
            .padding(horizontal = 20.dp)
            .glass(CircleShape)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        ToastRow(icon, text, iconTint, action, onAction, cancel, onCancel, progress, isWorking)
        // As wide as the toast, never widening it.
        if (countdown != null) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomStart) { CountdownBar(countdown) }
        }
    }
}

@Composable
private fun ToastRow(
    icon: NimbraIcon,
    text: String,
    iconTint: Color,
    action: String?,
    onAction: () -> Unit,
    cancel: String?,
    onCancel: () -> Unit,
    progress: Float?,
    isWorking: Boolean,
) {
    val colors = NimbraTheme.colors
    Row(
        Modifier
            .heightIn(min = 56.dp)
            .padding(start = 18.dp, end = if (action == null && cancel == null) 18.dp else 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (progress != null) {
            // An action on many conversations, going out: how much has.
            ProgressRing(progress, size = 18.dp)
        } else if (isWorking) {
            CircularProgressIndicator(Modifier.size(18.dp), color = colors.accent, strokeWidth = 2.dp)
        } else {
            Icon(icon, size = 18.dp, tint = iconTint)
        }
        Text(
            text,
            style = NimbraTextStyle.SubheadMedium.style,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
        )
        if (cancel != null) {
            // Cancel, quieter than Undo beside it.
            Text(
                cancel,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textSecondary,
                maxLines = 1,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onCancel)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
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

/**
 * The time left, as a bar in [NimbraColors.progress] (the accent, the text color in Mono)
 * along the toast's foot that shortens to nothing when the time is up. TalkBack reads the seconds left.
 */
@Composable
private fun CountdownBar(window: LongRange, modifier: Modifier = Modifier) {
    val total = (window.last - window.first).coerceAtLeast(1)
    var left by remember(window) { mutableLongStateOf((window.last - System.currentTimeMillis()).coerceIn(0, total)) }
    LaunchedEffect(window) {
        while (left > 0) {
            withFrameMillis { left = (window.last - System.currentTimeMillis()).coerceIn(0, total) }
        }
    }
    val label = stringResource(R.string.time_to_undo)
    val seconds = ((left + 999) / 1000).toInt()
    val value = pluralStringResource(R.plurals.seconds_left, seconds, seconds)
    Box(
        modifier
            .fillMaxWidth(left.toFloat() / total)
            .height(3.dp)
            .background(NimbraTheme.colors.progress)
            .semantics {
                contentDescription = label
                stateDescription = value
            },
    )
}
