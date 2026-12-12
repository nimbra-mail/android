package com.riangle.nimbra.features.thread

import android.icu.text.ListFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.design.Avatar
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.firstName
import java.util.Locale

/**
 * Overlapping faces and "Mira, Jonah and you · 3 messages" (iOS: Participants). [mine] are the
 * user's own addresses, in lower case: the person is "you".
 */
@Composable
fun Participants(people: List<Person>, messageCount: Int, mine: Set<String>) {
    val colors = NimbraTheme.colors
    val you = stringResource(R.string.you)
    val others = people.filter { it.address.lowercase() !in mine }.map { it.firstName }
    val all = if (people.any { it.address.lowercase() in mine }) others + you else others
    val names = ListFormatter.getInstance(Locale.getDefault()).format(all)
    val count = pluralStringResource(R.plurals.message_count, messageCount, messageCount)
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.offset(x = (-2).dp), horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
            for (person in people.take(3)) {
                Box(Modifier.background(colors.bgList, CircleShape).padding(2.dp)) {
                    Avatar(name = person.name, address = person.address, size = 24.dp)
                }
            }
        }
        Text(
            stringResource(R.string.names_and_count, names, count),
            style = NimbraTextStyle.Footnote.style,
            color = colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
