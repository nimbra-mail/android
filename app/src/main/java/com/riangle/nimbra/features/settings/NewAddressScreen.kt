package com.riangle.nimbra.features.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AliasAdding
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.addAlias
import kotlinx.coroutines.launch

/**
 * 08 · Settings · New address (iOS: NewAddressView): an address the account sends from, typed
 * in, with the name it goes with. The engine checks it (an address, not the account's own, not
 * there yet); what it refuses shows under the fields, read out by TalkBack.
 */
@Composable
fun NewAddressScreen(model: AppModel, accountId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val addressField = remember { FocusRequester() }
    val nameField = remember { FocusRequester() }
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var refusal by rememberSaveable { mutableStateOf<String?>(null) }
    var isAdding by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { addressField.requestFocus() }

    val add: () -> Unit = add@{
        if (isAdding || address.isBlank()) return@add
        isAdding = true
        scope.launch {
            val result = model.addAlias(address, name, accountId)
            isAdding = false
            when (result) {
                AliasAdding.Added -> onBack()
                is AliasAdding.Refused -> {
                    refusal = result.reason
                    addressField.requestFocus()
                }
                AliasAdding.Failed -> Unit
            }
        }
    }

    SettingsScreen(stringResource(R.string.new_address), SheetLeading.Back, onBack) {
        GroupCard(Modifier.alpha(if (isAdding) 0.5f else 1f)) {
            FieldRow(
                label = stringResource(R.string.address_label),
                value = address,
                onValueChange = {
                    address = it
                    refusal = null
                },
                divider = false,
                enabled = !isAdding,
                placeholder = "name@example.com",
                fieldModifier = Modifier.focusRequester(addressField).semantics { contentType = ContentType.EmailAddress },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onNext = { nameField.requestFocus() }),
            )
            FieldRow(
                label = stringResource(R.string.signature_name),
                value = name,
                onValueChange = { name = it },
                divider = true,
                enabled = !isAdding,
                placeholder = stringResource(R.string.optional),
                fieldModifier = Modifier.focusRequester(nameField).semantics { contentType = ContentType.PersonFullName },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
        }
        val refused = refusal
        if (refused != null) {
            Text(
                refused,
                style = NimbraTextStyle.Footnote.style,
                color = NimbraTheme.colors.accentRose,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            GroupFootnote(stringResource(R.string.new_address_footnote))
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton(stringResource(R.string.add_address), onClick = add, enabled = !isAdding && address.isNotBlank())
    }
}
