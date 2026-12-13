package com.riangle.nimbra.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.core.Authenticity

/**
 * The kit's Account Row for a person: their picture (Avatar, 28, once found), a name in Body and
 * an address in Footnote. People in Search. [authenticity]: what the person's own mail on this
 * phone earned for their picture (`vouched`). One element for TalkBack.
 */
@Composable
fun PersonRow(
    name: String,
    address: String,
    title: AnnotatedString,
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    authenticity: Authenticity = Authenticity.UNKNOWN,
) {
    val colors = NimbraTheme.colors
    Box(modifier.semantics(mergeDescendants = true) {}) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SenderAvatar(name = name, address = address, authenticity = authenticity, size = 28.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(address, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (divider) RowDivider()
    }
}

/**
 * A name with the part that matches what was typed in Medium (13 · Suggestions): the start of
 * the name, else the start of one of its words.
 */
fun matching(name: String, typed: String): AnnotatedString {
    val text = typed.trim()
    if (text.isEmpty()) return AnnotatedString(name)
    val start = when {
        name.startsWith(text, ignoreCase = true) -> 0
        else -> name.indexOf(" $text", ignoreCase = true).takeIf { it >= 0 }?.plus(1)
    } ?: return AnnotatedString(name)
    return buildAnnotatedString {
        append(name.substring(0, start))
        withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(name.substring(start, start + text.length)) }
        append(name.substring(start + text.length))
    }
}
