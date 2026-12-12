package com.riangle.nimbra.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A search tip in its card: the words to type in Mono, and what they find. One element for TalkBack. */
@Composable
fun SearchTipRow(words: String, meaning: String, onClick: () -> Unit, divider: Boolean) {
    val colors = NimbraTheme.colors
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(words, style = NimbraTextStyle.Mono.style, color = colors.textPrimary)
            Spacer(Modifier.weight(1f).width(8.dp))
            Text(meaning, style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
        }
        if (divider) RowDivider()
    }
}
