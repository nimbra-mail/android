package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Grouped rows in a rounded card (Mailboxes, Snooze), with the kit's hairline. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(18.dp)
    // The field rows' labels, so their fields line up (`FieldRow`).
    val labels = remember { FieldLabels() }
    CompositionLocalProvider(LocalFieldLabels provides labels) {
        Column(
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surfaceHover, shape)
                .border(1.dp, colors.borderSubtle, shape),
            content = content,
        )
    }
}

/**
 * A row in a [GroupCard]: an icon, a title, what is on the right ([trailing]), and a line above
 * every row but the first ([divider]). [titleColor] tints a destructive one (Empty Trash).
 * Without [onClick] it is not a button. One element for TalkBack.
 */
@Composable
fun GroupRow(
    icon: NimbraIcon,
    iconColor: Color,
    title: String,
    divider: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    titleColor: Color = NimbraTheme.colors.textPrimary,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = NimbraTheme.colors
    Column(modifier) {
        if (divider) HorizontalDivider(color = colors.borderSubtle)
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .semantics(mergeDescendants = true) {}
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, tint = iconColor)
            Text(title, style = NimbraTextStyle.Body.style, color = titleColor, modifier = Modifier.weight(1f).padding(end = 8.dp))
            trailing()
        }
    }
}
