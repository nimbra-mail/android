package com.riangle.nimbra.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.PaletteColor

/**
 * The colours an account or a label can be given, as the Mac's swatches (iOS: ColorSwatches):
 * none first (a dashed ring), then the engine's [palette], each a dot in a round target; the
 * one picked ([selection], `#rrggbb`, null for none) has a ring around it. Wraps to the width
 * it has, in even columns. Each is a button TalkBack names, selected as its state.
 */
@Composable
fun ColorSwatches(palette: List<PaletteColor>, selection: String?, onPick: (String?) -> Unit, modifier: Modifier = Modifier) {
    val target = (TARGET * LocalDensity.current.fontScale).dp
    val swatches: List<Pair<String?, String>> = listOf(null to stringResource(R.string.color_none)) +
        palette.map { it.hex to it.label() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = maxOf(1, ((maxWidth + SPACING.dp) / (target + SPACING.dp)).toInt())
        Column(verticalArrangement = Arrangement.spacedBy(SPACING.dp)) {
            for (row in swatches.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(SPACING.dp)) {
                    for (column in 0 until columns) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            row.getOrNull(column)?.let { (hex, name) ->
                                Swatch(hex, name, isPicked = selection?.lowercase() == hex, target) { onPick(hex) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatch(hex: String?, name: String, isPicked: Boolean, target: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    val color = engineColor(hex)
    Box(
        Modifier
            .size(target)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = name
                selected = isPicked
            },
        contentAlignment = Alignment.Center,
    ) {
        if (color != null) {
            Canvas(Modifier.fillMaxSize().padding(target * 0.15f)) { drawCircle(color) }
        } else {
            val dashed = colors.textTertiary
            Canvas(Modifier.fillMaxSize().padding(target * 0.15f)) {
                val width = 1.5.dp.toPx()
                drawCircle(
                    dashed,
                    radius = size.minDimension / 2 - width / 2,
                    style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                )
            }
        }
        if (isPicked) {
            Box(Modifier.fillMaxSize().padding(target * 0.04f).border(2.dp, colors.textPrimary, CircleShape))
        }
    }
}

/** A palette colour's name, for TalkBack: the engine's English name, in the app's language. */
@Composable
fun PaletteColor.label(): String = when (name) {
    "Red" -> stringResource(R.string.color_red)
    "Orange" -> stringResource(R.string.color_orange)
    "Yellow" -> stringResource(R.string.color_yellow)
    "Green" -> stringResource(R.string.color_green)
    "Mint" -> stringResource(R.string.color_mint)
    "Teal" -> stringResource(R.string.color_teal)
    "Blue" -> stringResource(R.string.color_blue)
    "Purple" -> stringResource(R.string.color_purple)
    "Pink" -> stringResource(R.string.color_pink)
    "Gray" -> stringResource(R.string.color_gray)
    else -> name
}

/** A swatch's round target before the font size scales it, and the space between targets. */
private const val TARGET = 40
private const val SPACING = 4
