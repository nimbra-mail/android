package com.riangle.nimbra.features.mailboxes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.ReorderHandle
import com.riangle.nimbra.design.SectionHeader

/**
 * 06 · Mailboxes · Edit accounts: the accounts with reorder handles, then Add account, and
 * what the order is for. The order is every list of accounts' (Mailboxes, All inboxes and
 * From in Compose). A row moves while its handle is dragged; TalkBack has Move up and Move
 * down on each row. [onMove] takes the place it was at and the place it ends at.
 */
@Composable
fun AccountOrderList(
    accounts: List<Account>,
    onMove: (from: Int, to: Int) -> Unit,
    onAddAccount: (() -> Unit)?,
    contentPadding: PaddingValues,
) {
    val colors = NimbraTheme.colors
    // The order shown while a row is dragged; the model's once it is dropped.
    var order by remember(accounts) { mutableStateOf(accounts) }
    var dragged by remember { mutableStateOf<String?>(null) }
    var dragStart by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableFloatStateOf(1f) }
    val move by rememberUpdatedState(onMove)
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(stringResource(R.string.accounts_header), Modifier.padding(start = 4.dp, top = 10.dp))
        GroupCard {
            order.forEachIndexed { index, account ->
                key(account.id) {
                    val isDragged = dragged == account.id
                    Box(
                        Modifier
                            .zIndex(if (isDragged) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragged) offset else 0f }
                            .then(if (isDragged) Modifier.shadow(8.dp).background(colors.surfaceRaised) else Modifier)
                            .onSizeChanged { rowHeight = it.height.toFloat().coerceAtLeast(1f) }
                            .semantics(mergeDescendants = true) {
                                customActions = listOfNotNull(
                                    if (index > 0) CustomAccessibilityAction(moveUp) { move(index, index - 1); true } else null,
                                    if (index < order.lastIndex) CustomAccessibilityAction(moveDown) { move(index, index + 1); true } else null,
                                )
                            },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AccountAvatar(account, size = 28.dp)
                            AccountLines(account, Modifier.weight(1f))
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .pointerInput(account.id) {
                                        detectDragGestures(
                                            onDragStart = {
                                                dragged = account.id
                                                dragStart = order.indexOfFirst { it.id == account.id }
                                                offset = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                offset += amount.y
                                                val at = order.indexOfFirst { it.id == account.id }
                                                if (offset > rowHeight / 2 && at < order.lastIndex) {
                                                    order = order.toMutableList().apply { add(at + 1, removeAt(at)) }
                                                    offset -= rowHeight
                                                } else if (offset < -rowHeight / 2 && at > 0) {
                                                    order = order.toMutableList().apply { add(at - 1, removeAt(at)) }
                                                    offset += rowHeight
                                                }
                                            },
                                            onDragEnd = {
                                                val end = order.indexOfFirst { it.id == account.id }
                                                dragged = null
                                                offset = 0f
                                                if (end != dragStart) move(dragStart, end)
                                            },
                                            onDragCancel = {
                                                dragged = null
                                                offset = 0f
                                                order = accounts
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                ReorderHandle()
                            }
                        }
                        if (index > 0) HorizontalDivider(color = colors.borderSubtle)
                    }
                }
            }
            if (onAddAccount != null) {
                Box {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = onAddAccount)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(NimbraIcon.Plus, tint = colors.accent)
                        Text(stringResource(R.string.add_account), style = NimbraTextStyle.Body.style, color = colors.accent)
                    }
                    HorizontalDivider(color = colors.borderSubtle)
                }
            }
        }
        Text(
            stringResource(R.string.drag_accounts_footnote),
            style = NimbraTextStyle.Footnote.style,
            color = colors.textTertiary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
