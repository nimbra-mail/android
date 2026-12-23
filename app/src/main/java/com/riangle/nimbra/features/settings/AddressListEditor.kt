package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.SwipeRole
import com.riangle.nimbra.design.text
import com.riangle.nimbra.model.AddressAdding
import com.riangle.nimbra.model.Words
import kotlinx.coroutines.launch

/**
 * A list of addresses kept with an account (Always Bcc, shared mailboxes; iOS:
 * AddressListEditor): a row for each, removed with a swipe (or TalkBack's action [removeName]),
 * a field to add one, what was refused or what the list does ([footnote]) under them, and the
 * button that adds it, [addingTitle] while it does.
 */
@Composable
internal fun AddressListEditor(
    addresses: List<String>,
    placeholder: String,
    footnote: String,
    removeName: String,
    addingTitle: String = stringResource(R.string.add),
    add: suspend (String) -> AddressAdding,
    remove: suspend (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    /** The row swiped open, by address. */
    val openRow = remember { mutableStateOf<String?>(null) }
    var typed by rememberSaveable { mutableStateOf("") }
    var refused by remember { mutableStateOf<Words?>(null) }
    var isAdding by remember { mutableStateOf(false) }
    val submit: () -> Unit = submit@{
        if (isAdding || typed.isBlank()) return@submit
        isAdding = true
        scope.launch {
            val done = add(typed)
            isAdding = false
            when (done) {
                AddressAdding.Added -> typed = ""
                is AddressAdding.Refused -> {
                    refused = done.why
                    field.requestFocus()
                }
                AddressAdding.Failed -> Unit
            }
        }
    }

    if (addresses.isNotEmpty()) {
        GroupCard {
            addresses.forEachIndexed { index, address ->
                key(address) {
                    val action = SwipeAction(
                        id = "remove", icon = NimbraIcon.Trash, title = stringResource(R.string.remove),
                        accessibilityName = removeName, role = SwipeRole.Destructive,
                    ) { scope.launch { remove(address) } }
                    SwipeActionsRow(id = address, openRow = openRow, trailing = listOf(action), fullSwipeTrailing = true) {
                        // Opaque over the button as it slides: the card's own fill on the sheet's.
                        Column(Modifier.background(NimbraTheme.colors.surfaceRaised).background(NimbraTheme.colors.surfaceHover)) {
                            ListRow(address, icon = NimbraIcon.Mail, divider = index > 0)
                        }
                    }
                }
            }
        }
    }
    GroupCard(Modifier.alpha(if (isAdding) 0.5f else 1f)) {
        FieldRow(
            label = stringResource(R.string.address_label),
            value = typed,
            onValueChange = {
                typed = it
                refused = null
            },
            divider = false,
            enabled = !isAdding,
            placeholder = placeholder,
            fieldModifier = Modifier.focusRequester(field).semantics { contentType = ContentType.EmailAddress },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
    }
    val why = refused
    if (why != null) {
        Text(
            why.text(),
            style = NimbraTextStyle.Footnote.style,
            color = NimbraTheme.colors.accentRose,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        GroupFootnote(footnote)
    }
    Spacer(Modifier.height(8.dp))
    PrimaryButton(if (isAdding) addingTitle else stringResource(R.string.add), onClick = submit, enabled = !isAdding && typed.isNotBlank())
}
