package com.riangle.nimbra.design

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * The kit's Nav Title: a screen's title in Headline in the top bar, with an optional
 * Overline under it (the date, the account, "If nobody replies"), read as one heading.
 * [subtitleColor] is tertiary, or amber while offline.
 */
@Composable
fun NavTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null, subtitleColor: Color = NimbraTheme.colors.textTertiary) {
    val colors = NimbraTheme.colors
    Column(modifier.semantics(mergeDescendants = true) { heading() }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = NimbraTextStyle.Headline.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle.uppercase(), style = NimbraTextStyle.Overline.style, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
