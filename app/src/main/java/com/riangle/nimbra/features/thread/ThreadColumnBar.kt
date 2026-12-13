package com.riangle.nimbra.features.thread

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.BarAction
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.glass

/**
 * The top bar of a thread beside the list (tablet; iOS: ThreadColumn's toolbar, the kit's
 * iPad/Toolbar · Thread): [leading] first (the button that hides the sidebar and the list, or
 * Back to Inbox), then the thread's actions, Star and More, then [trailing] (the previous and
 * next thread). [bottom] floats at the page's foot (the quick reply, on its own).
 */
class ThreadColumnBar(
    val leading: @Composable () -> Unit,
    val trailing: @Composable () -> Unit,
    val bottom: (@Composable () -> Unit)? = null,
)

/** The quick reply's height with its gap under it, which the page keeps clear. */
object QuickReplyMeasures {
    val height = 56.dp + 20.dp
}

/**
 * The column's bar: [bar]'s leading button, Done, Snooze, Reply and Forward with their names
 * on one glass (their icons alone where the column is too narrow for the names), then Star,
 * More and [bar]'s trailing ones.
 */
@Composable
internal fun ColumnHeader(
    bar: ThreadColumnBar,
    actions: List<BarAction>,
    starred: Boolean,
    onStar: () -> Unit,
    more: @Composable (close: () -> Unit) -> Unit,
) {
    val colors = NimbraTheme.colors
    var menu by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val named = maxWidth >= NamedActionsWidth
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = FloatingChrome.margin, vertical = 6.dp)
            .height(FloatingChrome.itemSize),
        horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        bar.leading()
        if (actions.isNotEmpty()) {
            Row(Modifier.fillMaxHeight().glass(CircleShape).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                for (action in actions) {
                    Row(
                        Modifier
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = action.run)
                            .then(if (named) Modifier else Modifier.semantics { contentDescription = action.label })
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(action.icon)
                        if (named) Text(action.label, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (actions.isNotEmpty()) {
            GlassIconButton(
                NimbraIcon.Star,
                stringResource(if (starred) R.string.unstar else R.string.star),
                onStar,
                tint = if (starred) colors.accentAmber else colors.textPrimary,
                selected = starred,
            )
            Box {
                GlassIconButton(NimbraIcon.More, stringResource(R.string.more), { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = colors.surfaceRaised) {
                    more { menu = false }
                }
            }
        }
        bar.trailing()
    }
    }
}

/** How wide the column must be for the actions' names beside their icons. */
private val NamedActionsWidth = 760.dp
