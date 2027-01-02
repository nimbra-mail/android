package com.riangle.nimbra.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.design.PersonRow
import com.riangle.nimbra.design.matching
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.vouched

/**
 * One of the People a shelf lists (iOS: SearchPeople), with their picture when their mail earned
 * one, the typed part of the name in Medium. Picking one searches all the mail exchanged with
 * them, or only from them for the From filter ([hint], for TalkBack).
 */
@Composable
internal fun SearchPerson(state: AppState, found: FoundPerson, typed: String, hint: String, pick: () -> Unit) {
    PersonRow(
        name = found.name,
        address = found.address,
        title = matching(found.name.ifEmpty { found.address }, typed),
        authenticity = state.vouched(found.address),
        modifier = Modifier.clickable(onClickLabel = hint, onClick = pick).padding(horizontal = 20.dp),
    )
}
