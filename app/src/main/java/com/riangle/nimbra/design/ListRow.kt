package com.riangle.nimbra.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The kit's List Row: a grouped list row (Settings, pickers). An optional 20 dp icon in the
 * accent, the title in Body, then what is on the right ([trailing]: a value, a switch, a check
 * or a chevron). A hairline above every row but the first of its group ([divider]). With
 * [onClick] it is a button; one element for TalkBack either way. [iconSlot]: the icon's slot
 * among account rows (Add account), the avatars' width, so the glyph shares their centre line.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: NimbraIcon? = null,
    titleColor: Color = NimbraTheme.colors.textPrimary,
    iconColor: Color = NimbraTheme.colors.accent,
    divider: Boolean = true,
    iconSlot: Dp? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    /** A switch's state: the row toggles, and TalkBack reads it on or off. */
    checked: Boolean? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val action = when {
        onClick == null -> Modifier
        checked != null -> Modifier.toggleable(value = checked, enabled = enabled, role = role) { onClick() }
        else -> Modifier.clickable(enabled = enabled, role = role, onClick = onClick)
    }
    Column(modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .then(action)
                .semantics(mergeDescendants = true) {}
                .heightIn(min = 50.dp)
                .padding(horizontal = 16.dp, vertical = 13.dp)
                .alpha(if (enabled) 1f else 0.5f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(if (iconSlot != null) Modifier.width(iconSlot) else Modifier, contentAlignment = Alignment.Center) {
                    Icon(icon, tint = iconColor)
                }
            }
            Text(title, style = NimbraTextStyle.Body.style, color = titleColor, modifier = Modifier.weight(1f))
            trailing()
        }
    }
}

/** A List Row's value on the right, in Subhead. */
@Composable
fun ListRowValue(text: String) {
    Text(text, style = NimbraTextStyle.Subhead.style, color = NimbraTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The chevron that ends a List Row that opens a screen. */
@Composable
fun ListRowChevron() {
    Icon(NimbraIcon.Next, size = 16.dp, tint = NimbraTheme.colors.textFaint)
}

/**
 * The kit's Fact Row: a settings row that states a fact, its icon in the accent, a title in
 * Body and a line or two of detail in Footnote. Not a button (Settings › Privacy).
 */
@Composable
fun FactRow(icon: NimbraIcon, title: String, detail: String, modifier: Modifier = Modifier, divider: Boolean = true) {
    val colors = NimbraTheme.colors
    Column(modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // On the title's first line.
            Icon(icon, Modifier.padding(top = 2.dp), tint = colors.accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                Text(detail, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
            }
        }
    }
}

/** The kit's Switch: the system's, in the accent. */
@Composable
fun NimbraSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedTrackColor = colors.accent,
            checkedThumbColor = colors.onAccent,
            checkedBorderColor = colors.accent,
            uncheckedTrackColor = colors.surfaceHover,
            uncheckedThumbColor = colors.textTertiary,
            uncheckedBorderColor = colors.borderStrong,
        ),
    )
}

/**
 * A List Row with the kit's Switch: the whole row toggles it, read by TalkBack as one switch
 * named by the row's title.
 */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: NimbraIcon? = null,
    divider: Boolean = true,
    iconSlot: Dp? = null,
    enabled: Boolean = true,
) {
    ListRow(
        title = title,
        modifier = modifier,
        icon = icon,
        divider = divider,
        iconSlot = iconSlot,
        enabled = enabled,
        role = Role.Switch,
        checked = checked,
        onClick = { onCheckedChange(!checked) },
    ) {
        NimbraSwitch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * A List Row that picks from a menu (Check for mail, Undo send): the value on the right with the
 * up-and-down mark, the picked one checked in the menu, which opens under the value. Dimmed and
 * shut while not [enabled] (Notify about, while notifications are off).
 */
@Composable
fun <T> MenuRow(
    title: String,
    selection: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: NimbraIcon? = null,
    divider: Boolean = true,
    iconSlot: Dp? = null,
    enabled: Boolean = true,
) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    val value = options.firstOrNull { it.first == selection }?.second.orEmpty()
    Box(modifier) {
        ListRow(
            title = title, icon = icon, divider = divider, iconSlot = iconSlot, enabled = enabled,
            role = Role.DropdownList, onClick = { open = true },
        ) {
            ListRowValue(value)
            Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textFaint)
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                options.forEach { (option, name) ->
                    val chosen = option == selection
                    DropdownMenuItem(
                        text = { Text(name, style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                        trailingIcon = if (chosen) {
                            { Icon(NimbraIcon.Check, size = 16.dp, tint = colors.accent) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            onSelect(option)
                        },
                        modifier = Modifier.semantics { selected = chosen },
                    )
                }
            }
        }
    }
}
