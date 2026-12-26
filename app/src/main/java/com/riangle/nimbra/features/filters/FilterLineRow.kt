package com.riangle.nimbra.features.filters

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.model.FilterField
import com.riangle.nimbra.model.FilterForm
import com.riangle.nimbra.model.FilterFormLine
import kotlin.math.roundToInt

/**
 * A line of a filter's page (iOS: FilterLineRow): its field, its values as tags with "or"
 * between them, the field that adds one, and × that takes the line away; what the mail it is
 * made from offers, under it. "and" sits on the hairline over every line but the first.
 */
@Composable
internal fun FilterLineRow(form: FilterForm, line: FilterFormLine, isFirst: Boolean) {
    val colors = NimbraTheme.colors
    val label = stringResource(line.field.label)
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            if (!isFirst) RowDivider()
            if (line.field == FilterField.Attachment) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = NimbraTextStyle.Subhead.style, color = colors.textPrimary, modifier = Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp))
                    RemoveLine(form, line, label)
                }
            } else {
                LineLayout(isStacked = line.values.isNotEmpty()) {
                    Text(label, style = NimbraTextStyle.Subhead.style, color = colors.textSecondary, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                    Values(form, line, label)
                    RemoveLine(form, line, label)
                }
            }
            Suggestions(form, line)
        }
        if (!isFirst) {
            Text(
                stringResource(R.string.filters_and),
                style = NimbraTextStyle.Caption.style,
                color = colors.textSecondary,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-9).dp)
                    .background(colors.surfaceRaised, CircleShape)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 1.dp),
            )
        }
    }
}

/**
 * The field's name, its values and ×: side by side, or once it has values ([isStacked]) the
 * values under the name, as wide as the card. One layout for both, so the first value added
 * does not take the cursor out of the field.
 */
@Composable
private fun LineLayout(isStacked: Boolean, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { (name, values, remove), constraints ->
        val side = 16.dp.roundToPx()
        val loose = Constraints()
        val removed = remove.measure(loose)
        val width = constraints.maxWidth
        if (isStacked) {
            val named = name.measure(Constraints(maxWidth = (width - side - removed.width).coerceAtLeast(0)))
            val valued = values.measure(Constraints.fixedWidth((width - 2 * side).coerceAtLeast(0)))
            val top = maxOf(named.height, (removed.height * 0.85f).roundToInt())
            layout(width, top + valued.height + 10.dp.roundToPx()) {
                named.placeRelative(side, 0)
                removed.placeRelative(width - removed.width, 0)
                valued.placeRelative(side, top)
            }
        } else {
            // Room for the field beside it, at any text size.
            val named = name.measure(Constraints.fixedWidth((84.dp * fontScale.coerceIn(1f, 1.5f)).roundToPx()))
            val start = side + named.width + 8.dp.roundToPx()
            val valued = values.measure(Constraints.fixedWidth((width - start - removed.width).coerceAtLeast(0)))
            val top = 8.dp.roundToPx()
            layout(width, maxOf(removed.height, top + valued.height + top, named.height + top)) {
                named.placeRelative(side, 0)
                valued.placeRelative(start, top)
                removed.placeRelative(width - removed.width, 0)
            }
        }
    }
}

@Composable
private fun RemoveLine(form: FilterForm, line: FilterFormLine, label: String) {
    val remove = stringResource(R.string.remove_named, label)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) { form.remove(line) }
            .semantics { contentDescription = remove },
        contentAlignment = Alignment.Center,
    ) { Icon(NimbraIcon.X, size = 14.dp, tint = NimbraTheme.colors.textTertiary) }
}

/** The values, then the field that adds one: Return, a comma or + does; Backspace in it, empty, takes the last away. */
@Composable
private fun Values(form: FilterForm, line: FilterFormLine, label: String) {
    val colors = NimbraTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(form.focus) {
        if (form.focus != line.id) return@LaunchedEffect
        form.focus = null
        focus.requestFocus()
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        line.values.forEachIndexed { index, value ->
            if (index > 0) Text(stringResource(R.string.filters_or), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
            ValueTag(value) { form.remove(value, line) }
        }
        Row(Modifier.weight(1f).widthIn(min = 112.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 32.dp), contentAlignment = Alignment.CenterStart) {
                if (line.typed.isEmpty()) {
                    Text(
                        stringResource(placeholder(line)), style = NimbraTextStyle.Subhead.style, color = colors.textFaint,
                        // The field says its name; this only hints.
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                BasicTextField(
                    value = line.typed,
                    onValueChange = { form.type(line, it) },
                    textStyle = NimbraTextStyle.Subhead.style.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = if (line.field == FilterField.From || line.field == FilterField.To) KeyboardType.Email else KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    // Return adds what is typed; with nothing typed, the keyboard goes.
                    keyboardActions = KeyboardActions(onDone = { if (line.typed.isBlank()) defaultKeyboardAction(ImeAction.Done) else form.keep(line) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .onPreviewKeyEvent { it.key == Key.Backspace && it.type == KeyEventType.KeyDown && form.removeLast(line) }
                        .semantics { contentDescription = label },
                )
            }
            if (line.typed.isNotBlank()) {
                val add = stringResource(R.string.filters_another)
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(role = Role.Button) { form.keep(line) }
                        .semantics { contentDescription = add },
                    contentAlignment = Alignment.Center,
                ) { Icon(NimbraIcon.Plus, size = 16.dp, tint = colors.onAccent) }
            }
        }
    }
}

private fun placeholder(line: FilterFormLine): Int = when {
    line.values.isNotEmpty() -> R.string.filters_another
    line.field == FilterField.From -> R.string.filters_from_placeholder
    line.field == FilterField.Without -> R.string.filters_place_none
    else -> R.string.filters_any
}

/** A value of a line: a tap takes it away. */
@Composable
private fun ValueTag(value: String, onRemove: () -> Unit) {
    val colors = NimbraTheme.colors
    val remove = stringResource(R.string.remove_named, value)
    Row(
        Modifier
            .heightIn(min = 32.dp)
            .clip(TagShape)
            .background(colors.surfaceSelected)
            .clickable(onClick = onRemove)
            .clearAndSetSemantics {
                contentDescription = remove
                role = Role.Button
                onClick { onRemove(); true }
            }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value, style = NimbraTextStyle.SubheadMedium.style, color = colors.accent, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(NimbraIcon.X, size = 11.dp, tint = colors.accent)
    }
}

/** What the mail a filter is made from offers: anyone at the sender's domain, and its subject's words. */
@Composable
private fun ColumnScope.Suggestions(form: FilterForm, line: FilterFormLine) {
    val source = form.source ?: return
    if (!form.isSuggested(line)) return
    val room = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
    when (line.field) {
        FilterField.From -> Box(room) {
            SuggestionChip(stringResource(R.string.filters_anyone, source.domain), form.takesDomain(line)) { form.toggleDomain(line) }
        }
        FilterField.Subject -> Column(room, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val picked = form.picked(line)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                source.words.words.forEachIndexed { index, word -> SuggestionChip(word, picked != null && index in picked) { form.tap(index, line) } }
            }
            val values = line.all
            Text(
                if (values.isEmpty()) stringResource(R.string.filters_tap)
                else stringResource(R.string.filters_only, either(values.map { stringResource(R.string.quoted_subject, it) })),
                style = NimbraTextStyle.Footnote.style,
                color = NimbraTheme.colors.textTertiary,
            )
        }
        else -> Unit
    }
}

@Composable
private fun SuggestionChip(title: String, isOn: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    val fill by animateColorAsState(if (isOn) colors.surfaceSelected else colors.surfaceRaised, label = "chip fill")
    val edge by animateColorAsState(if (isOn) colors.accent else colors.borderSubtle, label = "chip edge")
    Text(
        title,
        style = if (isOn) NimbraTextStyle.SubheadMedium.style else NimbraTextStyle.Subhead.style,
        color = if (isOn) colors.accent else colors.textPrimary,
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(TagShape)
            .background(fill)
            .border(1.dp, edge, TagShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = isOn }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private val TagShape = RoundedCornerShape(9.dp)
