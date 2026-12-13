package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The kit's iPad/Sidebar Row (iOS: SidebarRow): an icon (or an account's avatar), the name and
 * the count. Selected, it sits on surface/selected with the accent for the icon, name and
 * count (an account's colour in its place, [LocalAccountTint]); otherwise the primary text
 * color, the count tertiary. [leading] draws in the color
 * it is given. One element for TalkBack, selected as its state; [onLongClick] opens its menu.
 */
@Composable
fun SidebarRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    leading: @Composable (tint: Color) -> Unit,
) {
    val colors = NimbraTheme.colors
    val accountTint = LocalAccountTint.current
    val accent = accountTint ?: colors.accent
    val tint = if (isSelected) accent else colors.textPrimary
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isSelected) colors.selected(accountTint) else Color.Transparent, shape)
            .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = isSelected }
            .padding(start = 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading(tint)
        Text(title, style = NimbraTextStyle.Body.style, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (count > 0) {
            Text("$count", style = NimbraTextStyle.Subhead.style, color = if (isSelected) accent else colors.textTertiary)
        }
    }
}

/** A sidebar row with a kit icon. */
@Composable
fun SidebarRow(
    icon: NimbraIcon,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
    isSelected: Boolean = false,
) {
    SidebarRow(title, onClick, modifier, count, isSelected) { tint -> Icon(icon, tint = tint) }
}
