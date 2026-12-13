package com.riangle.nimbra.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.design.PersonRow
import com.riangle.nimbra.design.matching

/**
 * The People a search offers for what is typed (at most three, as on the Mac), the typed part
 * of the name in Medium (iOS: SearchPeople). Picking one searches all the mail exchanged with
 * them.
 */
@Composable
fun SearchPeople(people: List<FoundPerson>, typed: String, vouched: (String) -> Authenticity, pick: (FoundPerson) -> Unit) {
    val hint = stringResource(R.string.search_person_hint)
    // The PEOPLE overline above names the group.
    Column {
        people.forEachIndexed { index, found ->
            PersonRow(
                name = found.name,
                address = found.address,
                title = matching(found.name.ifEmpty { found.address }, typed),
                divider = index > 0,
                authenticity = vouched(found.address),
                modifier = Modifier
                    .clickable { pick(found) }
                    .semantics { onClick(label = hint) { pick(found); true } }
                    .padding(horizontal = 20.dp),
            )
        }
    }
}
