package com.riangle.nimbra.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp

/**
 * A link under a notice: its short title ("How?"), what it opens in full for TalkBack, and
 * where it goes (in the browser).
 */
data class NoticeLink(val title: String, val label: String, val url: String)

/**
 * The kit's List Row, for a notice in a grouped card: a 20 dp icon and Subhead text that
 * wraps, and a link under it when there is more to read (or [links], side by side). A
 * [title] over the text makes it a callout (the Gmail form's). A hairline above every row but
 * the first. [spins] turns the icon (the loader).
 */
@Composable
fun NoticeRow(
    icon: NimbraIcon,
    iconColor: Color,
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = NimbraTheme.colors.textPrimary,
    divider: Boolean = false,
    spins: Boolean = false,
    link: NoticeLink? = null,
    title: String? = null,
    links: List<NoticeLink> = listOfNotNull(link),
) {
    val colors = NimbraTheme.colors
    Column(modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            Modifier.heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (spins) Alignment.CenterVertically else Alignment.Top,
        ) {
            val angle = if (spins) {
                val turning by rememberInfiniteTransition(label = "loader").animateFloat(
                    0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "angle",
                )
                turning
            } else {
                0f
            }
            Icon(icon, modifier = Modifier.rotate(angle), tint = iconColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title != null) {
                    Text(title, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary, modifier = Modifier.fillMaxWidth())
                }
                // The text is one element; the links stay their own, so TalkBack can open them.
                Text(
                    text,
                    style = NimbraTextStyle.Subhead.style,
                    color = textColor,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (links.isNotEmpty()) {
                    val uris = LocalUriHandler.current
                    // Side by side, or one under the other where they are too long for that.
                    FlowRow(
                        Modifier.padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        links.forEach { link ->
                            Text(
                                link.title,
                                style = NimbraTextStyle.SubheadMedium.style,
                                color = colors.accent,
                                modifier = Modifier
                                    .tallTarget()
                                    .clickable { uris.openUri(link.url) }
                                    .wrapContentHeight()
                                    .clearAndSetSemantics {
                                        contentDescription = link.label
                                        role = Role.Button
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A 44 dp tall target around a line of text that takes only the line's height in the layout
 * (10 dp reaches over the padding above and below).
 */
private fun Modifier.tallTarget(): Modifier = layout { measurable, constraints ->
    val reach = 10.dp.roundToPx()
    val target = 44.dp.roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = target, maxHeight = maxOf(target, constraints.maxHeight)))
    val height = maxOf(placeable.height - reach * 2, 0)
    layout(placeable.width, height) { placeable.place(0, -reach) }
}
