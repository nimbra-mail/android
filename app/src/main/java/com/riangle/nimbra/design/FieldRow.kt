package com.riangle.nimbra.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * The kit's Field Row: a labelled text field in a grouped card. The label is 96 wide (growing
 * with the font size, and up to 150 when a label in the same [GroupCard] needs it, so it stays
 * on one line and every row's field starts at the same place) in Subhead; the value is Body, its placeholder faint; an optional
 * accessory (the eye that shows a password) at the end. A hairline above every row but the
 * first.
 *
 * The label is drawn inside the field, so a tap on it types in the field and TalkBack reads
 * it with the field, as one element.
 */
@Composable
fun FieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    divider: Boolean,
    modifier: Modifier = Modifier,
    /** For the field itself: its focus, its autofill type. */
    fieldModifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    accessory: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = NimbraTheme.colors
    val density = LocalDensity.current
    val labelStyle = NimbraTextStyle.Subhead.style
    // The label's width on one line, for the card to line its rows up by.
    val measurer = rememberTextMeasurer()
    val oneLine = remember(label, labelStyle, density) {
        with(density) { measurer.measure(label, labelStyle, maxLines = 1, softWrap = false).size.width.toDp() }
    }
    val card = LocalFieldLabels.current
    SideEffect { card?.report(label, oneLine.value + LABEL_GAP) }
    val labelWidth = (LABEL_WIDTH * density.fontScale).coerceAtLeast(card?.widest ?: 0f)
        .coerceAtMost(WIDEST_LABEL * density.fontScale).dp
    Column(modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = NimbraTextStyle.Body.style.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                modifier = Modifier.weight(1f).then(fieldModifier),
                decorationBox = { field ->
                    Row(Modifier.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            label,
                            style = labelStyle,
                            color = colors.textTertiary,
                            modifier = Modifier.width(labelWidth).padding(end = LABEL_GAP.dp),
                        )
                        Box(Modifier.weight(1f)) {
                            if (value.isEmpty()) {
                                Text(placeholder, style = NimbraTextStyle.Body.style, color = colors.textFaint, maxLines = 1)
                            }
                            field()
                        }
                    }
                },
            )
            accessory?.invoke(this)
        }
    }
}

/** The label's width before the font size scales it: Figma's 96 with the 12 to the value. */
private const val LABEL_WIDTH = 108f

/** The widest a label column grows to fit a longer label, before it wraps: 150 and the 12. */
private const val WIDEST_LABEL = 162f

/** The space between the label and the value. */
private const val LABEL_GAP = 12f

/** The labels of a [GroupCard]'s field rows, by their one-line widths (with the gap after). */
@Stable
class FieldLabels {
    private val widths = mutableStateMapOf<String, Float>()

    /** The widest label in the card, in dp. */
    val widest: Float get() = widths.values.maxOrNull() ?: 0f

    fun report(label: String, width: Float) {
        if (widths[label] != width) widths[label] = width
    }
}

/** The labels of the [GroupCard] around, so its field rows line up. */
val LocalFieldLabels = compositionLocalOf<FieldLabels?> { null }
