package com.riangle.nimbra.features.mailboxes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme

/**
 * An empty mailbox, in the Mac's words: what will show up here, or how to put something
 * here (Snoozed, Reminders). Read as one element.
 */
@Composable
fun EmptyMailboxView(mailbox: Mailbox, name: String, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.nothing_in, name), style = NimbraTextStyle.Headline.style, color = colors.textPrimary, textAlign = TextAlign.Center)
        val hint = when (mailbox) {
            Mailbox.Snoozed -> R.string.empty_snoozed
            Mailbox.Reminders -> R.string.empty_reminders
            else -> R.string.empty_mailbox
        }
        Text(stringResource(hint), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary, textAlign = TextAlign.Center)
    }
}
