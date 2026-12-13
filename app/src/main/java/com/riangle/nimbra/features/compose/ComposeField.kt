package com.riangle.nimbra.features.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider

/**
 * A composer row: its label in Subhead, then what is in it, with a line above. Every row is the
 * same height (46): its content gets a line as tall as an address chip, so From, To, Cc, Bcc and
 * Subject line up whether or not chips are in them. A tap anywhere on the row, its label
 * included, does what a tap in it would ([tap]: focus its field, or open its menu). (iOS: ComposeField.)
 */
@Composable
fun ComposeField(
    label: String,
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    tap: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = NimbraTheme.colors
    Box(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (tap != null) {
                        Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = tap)
                    } else {
                        Modifier
                    },
                )
                .heightIn(min = ComposeFieldMeasures.height)
                .padding(horizontal = 20.dp, vertical = (ComposeFieldMeasures.height - ComposeFieldMeasures.line) / 2),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.width(labelWidth()).heightIn(min = ComposeFieldMeasures.line), contentAlignment = Alignment.CenterStart) {
                Text(label, style = NimbraTextStyle.Subhead.style, color = colors.textTertiary, maxLines = 1)
            }
            Row(
                Modifier.weight(1f).heightIn(min = ComposeFieldMeasures.line),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
        RowDivider(Modifier.align(Alignment.TopStart))
    }
}

/**
 * The labels' column: 62 as in the design, or as wide as the longest of From, To, Cc, Bcc and
 * Subject where a language says them at length (Finnish "Vastaanottaja"), so no label breaks
 * inside a word and every row's field still starts at the same place.
 */
@Composable
private fun labelWidth(): Dp {
    val labels = listOf(R.string.compose_from, R.string.compose_to, R.string.compose_cc, R.string.compose_bcc, R.string.compose_subject)
        .map { stringResource(it) }
    val style = NimbraTextStyle.Subhead.style
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, style, density) {
        val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
        maxOf(ComposeFieldMeasures.labelWidth, with(density) { widest.toDp() })
    }
}

/** A row's height, and the line its content is set on (an address chip's height). */
object ComposeFieldMeasures {
    val height = 46.dp
    val line = 28.dp
    /** The labels' column (iOS: 62), wider only where a label needs it. */
    val labelWidth = 62.dp
}
