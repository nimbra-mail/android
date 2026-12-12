package com.riangle.nimbra.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One of the thread's actions: its glyph, what TalkBack says, and what it does. */
data class BarAction(val icon: NimbraIcon, val label: String, val run: () -> Unit)

/**
 * Done, Snooze, Delete, Reply and Forward in one glass capsule at the tab bar's place (the tab
 * bar slides away under it), as icons (iOS: ThreadActionBar). Delete says what it does: Move to
 * trash, or Delete forever for a thread already in Trash.
 */
@Composable
fun ThreadActionBar(actions: List<BarAction>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .glass(CircleShape)
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (action in actions) {
            Box(
                Modifier
                    .size(width = ThreadActionBarMeasures.actionWidth, height = ThreadActionBarMeasures.actionHeight)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = action.run)
                    .semantics { contentDescription = action.label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(action.icon, size = 22.dp)
            }
        }
    }
}

/** The action bar's sizes: 330 by 56, as the system's bottom bar had them on iOS. */
object ThreadActionBarMeasures {
    val actionWidth = 64.dp
    val actionHeight = 48.dp
    val height = actionHeight + 8.dp
}
