package com.riangle.nimbra.features.compose

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.Composer
import com.riangle.nimbra.model.Recipients

/**
 * To, Cc or Bcc: the addresses as chips, then what is being typed. A comma or a semicolon
 * finishes an address, as do Next and leaving the field. [showCcBcc] shows Cc and Bcc (To only,
 * while they are hidden). What is left there and is no address turns red and says so once the
 * cursor is elsewhere. (iOS: RecipientField.)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipientField(
    composer: Composer,
    field: Composer.Field,
    focus: FocusRequester,
    onFocused: (Boolean) -> Unit,
    changed: () -> Unit,
    submit: () -> Unit,
    modifier: Modifier = Modifier,
    showCcBcc: (() -> Unit)? = null,
) {
    val colors = NimbraTheme.colors
    val label = stringResource(field.label)
    var isFocused by remember { mutableStateOf(false) }
    val chips = composer.chips(field)
    // What was left in the field that is not an address, once the cursor is elsewhere.
    val mistake = if (isFocused) null else Recipients.mistake(composer.typing(field), composer.functions::isEmailAddress)
    val said = mistake?.let { stringResource(R.string.typed_is_not_an_email_address, it) }
    ComposeField(label, modifier, spacing = 8.dp, tap = { focus.requestFocus() }) {
        Column(Modifier.weight(1f)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                for (address in chips) {
                    RecipientChip(address, remove = {
                        composer.setChips(composer.chips(field).filter { it != address }, field)
                        changed()
                    })
                }
                Row(
                    Modifier
                        .weight(1f)
                        // Room to type beside the chips; less while another field is being typed in.
                        .widthIn(min = if (isFocused || chips.isEmpty()) 24.dp else 8.dp)
                        // As tall as a chip, so a field with chips is as tall as one without.
                        .heightIn(min = ComposeFieldMeasures.line),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (mistake != null) Icon(NimbraIcon.Alert, size = 16.dp, tint = colors.accentRose)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        // Never the field's own name again: the row already says To, Cc or Bcc.
                        if (chips.isEmpty() && field == Composer.Field.To && composer.typing(field).isEmpty()) {
                            Text("name@example.com", style = NimbraTextStyle.Subhead.style, color = colors.textFaint)
                        }
                        BasicTextField(
                            value = composer.typing(field),
                            onValueChange = { typed ->
                                composer.setTyping(typed, field)
                                composer.chipify(field, all = false)
                                changed()
                            },
                            textStyle = NimbraTextStyle.Subhead.style.copy(color = if (mistake == null) colors.textPrimary else colors.accentRose),
                            cursorBrush = SolidColor(colors.accent),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(onNext = { submit() }),
                            modifier = Modifier
                                .focusRequester(focus)
                                .onFocusChanged { state ->
                                    if (isFocused && !state.isFocused) composer.chipify(field, all = true)
                                    isFocused = state.isFocused
                                    onFocused(state.isFocused)
                                }
                                .semantics {
                                    contentDescription = label
                                    said?.let { error(it) }
                                },
                        )
                    }
                }
            }
            // There all the time, so TalkBack reads what comes up in it.
            Box(Modifier.fillMaxWidth().animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }) {
                if (said != null) {
                    Text(said, style = NimbraTextStyle.Footnote.style, color = colors.accentRose, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
                }
            }
        }
        if (showCcBcc != null) {
            val showLabel = stringResource(R.string.show_cc_and_bcc)
            Row(
                Modifier
                    .heightIn(min = ComposeFieldMeasures.line)
                    .clickable(onClick = showCcBcc)
                    .clearAndSetSemantics {
                        contentDescription = showLabel
                        role = Role.Button
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.compose_cc_bcc), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
            }
        }
    }
}

/** The field's name. */
val Composer.Field.label: Int
    get() = when (this) {
        Composer.Field.To -> R.string.compose_to
        Composer.Field.Cc -> R.string.compose_cc
        Composer.Field.Bcc -> R.string.compose_bcc
    }
