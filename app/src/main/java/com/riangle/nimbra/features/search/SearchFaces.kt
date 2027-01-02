package com.riangle.nimbra.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SenderAvatar
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.firstName
import com.riangle.nimbra.model.vouched

/**
 * People as pictures over their first names, in a row that scrolls (iOS: SearchFaces): those
 * written to last, or those a search found mail from, with how many ([counts], by address; none
 * while not all are known). [hint]: what picking one does, for TalkBack.
 */
@Composable
internal fun SearchFaces(
    state: AppState,
    people: List<FoundPerson>,
    hint: (FoundPerson) -> String,
    counts: Map<String, Int> = emptyMap(),
    size: Dp = 56.dp,
    pick: (FoundPerson) -> Unit,
) {
    val colors = NimbraTheme.colors
    // Grows with the text, so a name keeps some of its letters at the largest sizes.
    val width = 72.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(people, key = { it.address.lowercase() }) { found ->
            val count = counts[found.address.lowercase()]
            val name = found.name.ifEmpty { found.address }
            val does = hint(found)
            Column(
                Modifier
                    .width(width)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { pick(found) }
                    .clearAndSetSemantics {
                        contentDescription = name
                        role = Role.Button
                        if (count != null) stateDescription = "$count"
                        onClick(label = does) { pick(found); true }
                    }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SenderAvatar(found.name, found.address, authenticity = state.vouched(found.address), size = size)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        Person(found.name, found.address).firstName,
                        style = NimbraTextStyle.Footnote.style,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (count != null) Text("$count", style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1)
                }
            }
        }
    }
}
