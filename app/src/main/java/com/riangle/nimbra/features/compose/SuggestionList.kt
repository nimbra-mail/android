package com.riangle.nimbra.features.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PersonRow
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.matching

/**
 * Who to send to, for what is typed (13 · Compose · Suggestions): the best first, highlighted,
 * the typed part of each name in Medium, each with their picture as far as their mail on this
 * phone was vouched for ([vouched]). (iOS: SuggestionList.)
 */
@Composable
fun SuggestionList(
    people: List<Person>,
    typed: String,
    vouched: (String) -> Authenticity,
    pick: (Person) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NimbraTheme.colors
    val label = stringResource(R.string.suggestions)
    Column(modifier.fillMaxWidth().semantics { contentDescription = label }) {
        people.forEachIndexed { index, person ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(if (index == 0) colors.surfaceSelected else Color.Transparent)
                    .clickable(role = Role.Button) { pick(person) },
            ) {
                PersonRow(
                    name = person.name,
                    address = person.address,
                    title = matching(person.name.ifEmpty { person.address }, typed),
                    authenticity = vouched(person.address),
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                // Edge to edge, as the field lines above and below.
                RowDivider(Modifier.align(Alignment.TopStart))
            }
        }
    }
}
