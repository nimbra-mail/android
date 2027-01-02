package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One of the thread's actions: its glyph, what TalkBack says, and what it does, or the [menu] it
 * opens. [name] is what shows under the glyph, shorter where it has to be; [isMain] is the
 * bar's main action, on the accent's tint.
 */
data class BarAction(
    val icon: NimbraIcon,
    val label: String,
    val name: String = label,
    val isMain: Boolean = false,
    val menu: (@Composable (close: () -> Unit) -> Unit)? = null,
    val run: () -> Unit = {},
)

/**
 * Done, Snooze, Delete, Reply and More in one glass capsule at the tab bar's place (the tab bar
 * slides away under it), each an icon over its name as the tabs are (iOS: ThreadActionBar).
 * Where there is no room for the names (a foldable's narrow side), the icons alone. Delete says
 * what it does: Move to trash, or Delete forever for a thread already in Trash.
 */
@Composable
fun ThreadActionBar(actions: List<BarAction>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        val named = maxWidth >= ThreadActionBarMeasures.namedFrom
        Row(
            Modifier
                .widthIn(max = ThreadActionBarMeasures.maxWidth)
                .fillMaxWidth()
                .height(TabBarMeasures.height)
                .glass(CircleShape)
                .padding(TabBarMeasures.inset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (action in actions) Box(Modifier.weight(1f)) { ActionItem(action, named) }
        }
    }
}

@Composable
private fun ActionItem(action: BarAction, named: Boolean) {
    val colors = NimbraTheme.colors
    val tint = if (action.isMain && named) colors.accent else colors.textPrimary
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .then(if (action.isMain && named) Modifier.background(colors.accent.copy(alpha = 0.12f)) else Modifier)
            .clickable(role = Role.Button) { if (action.menu == null) action.run() else open = true }
            .semantics { contentDescription = action.label }
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(action.icon, size = 22.dp, tint = tint)
        if (named) ActionName(action.name, NimbraTextStyle.Tab.style.copy(color = tint, textAlign = TextAlign.Center))
    }
    action.menu?.let { menu ->
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
            menu { open = false }
        }
    }
}

/** On one line, smaller when it is long. It grows with the text size only so far: the bar keeps its height. */
@Composable
private fun ActionName(name: String, style: TextStyle) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.3f))) {
        BasicText(
            name,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** The action bar's sizes; it is as tall as the tab bar. */
object ThreadActionBarMeasures {
    val maxWidth = 370.dp
    /** From this width the names fit under the icons. */
    val namedFrom = 320.dp
}
