package com.riangle.nimbra.features.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme

/**
 * Search's field at the top, as Material's search bar: the back arrow in it, what to look for,
 * everywhere or in the one shelf that is open ([place]), and a button that empties it and keeps
 * the keyboard up, to type again. (iOS: SearchField, at the bottom there.)
 */
@Composable
internal fun SearchBar(
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String,
    place: String?,
    isBusy: Boolean,
    focus: FocusRequester,
    onFocus: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NimbraTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val edge by animateColorAsState(if (isFocused) colors.accent.copy(alpha = 0.5f) else colors.borderSubtle, label = "search edge")
    // What is typed, and the cursor at the end of what a person or a recent search put there.
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(colors.surfaceHover, CircleShape)
            .border(1.dp, edge, CircleShape)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(NimbraIcon.Back, stringResource(R.string.back), onBack)
        if (place != null) {
            Text(
                place,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .widthIn(max = 180.dp)
                    .background(colors.surfaceSelected, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Box(Modifier.weight(1f).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) {
                // The field says it to TalkBack.
                Text(
                    prompt,
                    style = NimbraTextStyle.Body.style,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            BasicTextField(
                value = field,
                onValueChange = {
                    field = it
                    if (it.text != text) onTextChange(it.text)
                },
                singleLine = true,
                textStyle = NimbraTextStyle.Body.style.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged {
                        isFocused = it.isFocused
                        onFocus(it.isFocused)
                    }
                    .semantics { contentDescription = prompt },
                // The whole height of the bar takes the tap.
                decorationBox = { inner -> Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { inner() } },
            )
        }
        if (isBusy) CircularProgressIndicator(Modifier.padding(horizontal = 8.dp).size(18.dp), color = colors.textTertiary, strokeWidth = 2.dp)
        if (text.isNotEmpty()) {
            BarButton(NimbraIcon.X, stringResource(R.string.search_clear)) {
                onTextChange("")
                focus.requestFocus()
            }
        }
    }
}

@Composable
private fun BarButton(icon: NimbraIcon, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = 20.dp, tint = NimbraTheme.colors.textSecondary)
    }
}
