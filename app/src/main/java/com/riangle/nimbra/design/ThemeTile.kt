package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Kit · iOS/Theme Tile: a theme's colors ([ThemeColors]) as a small picture of its light and
 * dark sides, its name under it, the accent ring around the one picked. Settings › Appearance ›
 * Colors lays six of them out, three to a row. [sides]: light then dark, both while Theme follows
 * the phone, else the one it keeps (as the Mac's tiles).
 */
@Composable
fun ThemeTile(theme: ThemeColors, sides: List<Boolean>, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PictureTile(theme.title, isSelected, onClick, modifier) {
        for (dark in sides) Side(theme, dark, Modifier.weight(1f))
    }
}

/**
 * A choice in Settings › Appearance shown as a small [picture] in a rounded frame, its [title]
 * under it, the accent ring around the one picked ([ThemeTile], Inbox Zero's looks). Selection
 * is a state for TalkBack.
 */
@Composable
fun PictureTile(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable RowScope.() -> Unit,
) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(70.dp)
                .then(
                    if (isSelected) {
                        Modifier.clip(shape).border(2.dp, colors.accent, shape)
                    } else {
                        Modifier.border(1.dp, colors.borderStrong, shape).clip(shape)
                    },
                ),
            content = picture,
        )
        Text(title, style = NimbraTextStyle.Footnote.style, color = if (isSelected) colors.textPrimary else colors.textSecondary, maxLines = 1)
    }
}

/** One side: the list's color, the accent, secondary text and two hairlines. */
@Composable
private fun Side(theme: ThemeColors, dark: Boolean, modifier: Modifier) {
    val values = theme.values(dark)
    val line = (if (dark) NimbraColors.Dark else NimbraColors.Light).borderStrong
    fun color(rgb: Int) = Color(0xFF000000.toInt() or rgb)
    Box(modifier.fillMaxHeight().background(color(values.list))) {
        Column(Modifier.padding(top = 10.dp, start = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(22.dp, 6.dp).background(color(values.accents.violet), CircleShape))
            Box(Modifier.size(34.dp, 4.dp).background(color(values.text.secondary), CircleShape))
            Box(Modifier.size(40.dp, 3.dp).background(line, CircleShape))
            Box(Modifier.size(28.dp, 3.dp).background(line, CircleShape))
        }
    }
}
