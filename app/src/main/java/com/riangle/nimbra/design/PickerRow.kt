package com.riangle.nimbra.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The kit's List Row with a menu picker: the title in Body, the chosen value in Subhead and
 * the up-and-down mark at the end (Security: SSL/TLS). Tapping it opens the system's menu of
 * [options], each a value and its title.
 */
@Composable
fun <T> PickerRow(
    title: String,
    selection: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    divider: Boolean = true,
    enabled: Boolean = true,
) {
    val colors = NimbraTheme.colors
    var open by rememberSaveable { mutableStateOf(false) }
    val value = remember(selection, options) { options.firstOrNull { it.first == selection }?.second.orEmpty() }
    Column(modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
                Text(value, style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
                Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textFaint)
            }
            // Anchored at the row's end, under the value, as iOS's menu opens there.
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    containerColor = colors.surfaceRaised,
                ) {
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
}
