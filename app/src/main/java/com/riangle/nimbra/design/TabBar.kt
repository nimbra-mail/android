package com.riangle.nimbra.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One item of the [TabBar]: its glyph and its name. */
data class TabBarItem(val icon: NimbraIcon, val title: String)

/**
 * The kit's iOS/Tab Bar, drawn by the app: the tabs on a glass capsule at the left, each an
 * icon over its name with the selected one on the accent's tint, and Compose, the brand's
 * round button, at the right. Compose is never a tab: it opens the composer.
 */
@Composable
fun TabBar(
    items: List<TabBarItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    composeLabel: String,
    onCompose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = TabBarMeasures.margin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .height(TabBarMeasures.height)
                .glass(CircleShape)
                .padding(TabBarMeasures.inset)
                .selectableGroup(),
        ) {
            items.forEachIndexed { index, item ->
                TabItem(item, isSelected = index == selected, onClick = { onSelect(index) })
            }
        }
        Box(Modifier.weight(1f))
        ComposeButton(label = composeLabel, onClick = onCompose)
    }
}

@Composable
private fun TabItem(item: TabBarItem, isSelected: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    val background by animateColorAsState(if (isSelected) colors.surfaceSelected else Color.Transparent, label = "tab")
    val tint by animateColorAsState(if (isSelected) colors.accent else colors.textPrimary, label = "tint")
    Column(
        Modifier
            .widthIn(min = TabBarMeasures.itemWidth)
            .height(TabBarMeasures.height - TabBarMeasures.inset * 2)
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = TabBarMeasures.itemPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(item.icon, size = 22.dp, tint = tint)
        Text(item.title, style = NimbraTextStyle.Tab.style, color = tint, maxLines = 1)
    }
}

/**
 * The kit's Compose button beside the tab bar: the brand gradient (at 82%) on a 62 dp
 * circle, with the compose glyph.
 */
@Composable
fun ComposeButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = TabBarMeasures.height) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brand.button, alpha = ComposeOpacity)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(NimbraIcon.Compose, size = 24.dp, tint = NimbraTheme.colors.onAccent)
    }
}

/** How opaque the brand gradient is under Compose's glyph. */
private const val ComposeOpacity = 0.82f

/** The tab bar's measures, from the kit (iOS/Tab Bar). */
object TabBarMeasures {
    val height = 62.dp
    val inset = 4.dp
    /** An item's width, or wider when its name needs it (Russian "Почтовые ящики"). */
    val itemWidth = 88.dp
    /** Between an item's name and its edges when the name makes it wider. */
    val itemPadding = 12.dp
    /** From the screen's sides. */
    val margin = 20.dp
    /** Above the system's navigation bar. */
    val bottomGap = 8.dp
}
