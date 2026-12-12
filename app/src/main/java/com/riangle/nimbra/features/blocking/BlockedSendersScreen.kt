package com.riangle.nimbra.features.blocking

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.features.inbox.ChromeRow
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName

/**
 * 12 · Blocked senders (iOS: BlockedSendersView): each account's blocked addresses with
 * Unblock, confirmed first. iOS opens it from Settings; until Android has Settings, Mailboxes
 * does. [onShow] reads the lists as it opens.
 */
@Composable
fun BlockedSendersScreen(state: AppState, onShow: () -> Unit, onUnblock: (address: String, accountId: String) -> Unit, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    /** The sender whose Unblock was tapped, until it is confirmed: their address and account. */
    var unblocking by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(Unit) { onShow() }

    Column(Modifier.fillMaxSize().background(colors.surfaceRaised).statusBarsPadding()) {
        ChromeRow(
            modifier = Modifier.padding(top = 6.dp),
            leading = { GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack) },
            title = { NavTitle(stringResource(R.string.blocked_senders)) },
        )
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "intro") {
                Footnote(stringResource(R.string.blocked_footnote), Modifier.padding(bottom = 6.dp))
            }
            for (account in state.accounts) {
                val blocked = state.blockedSenders[account.id].orEmpty()
                if (blocked.isEmpty()) continue
                item(key = "header-${account.id}") {
                    SectionHeader(account.displayName.uppercase(), Modifier.padding(start = 4.dp, top = 10.dp))
                }
                item(key = "card-${account.id}") {
                    GroupCard {
                        blocked.forEachIndexed { index, address ->
                            BlockedSenderRow(address, divider = index > 0) { unblocking = address to account.id }
                        }
                    }
                }
            }
            item(key = "how") { Footnote(stringResource(R.string.blocked_how), Modifier.padding(top = 2.dp)) }
        }
    }

    unblocking?.let { (address, accountId) ->
        AlertDialog(
            onDismissRequest = { unblocking = null },
            confirmButton = {
                TextButton({
                    unblocking = null
                    onUnblock(address, accountId)
                }) { Text(stringResource(R.string.unblock), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
            },
            dismissButton = {
                TextButton({ unblocking = null }) {
                    Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
                }
            },
            title = { Text(stringResource(R.string.unblock_title), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
            text = { Text(stringResource(R.string.unblock_message, address), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
            containerColor = colors.surfaceRaised,
        )
    }
}

@Composable
private fun Footnote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = NimbraTextStyle.Footnote.style,
        color = NimbraTheme.colors.textTertiary,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp),
    )
}
