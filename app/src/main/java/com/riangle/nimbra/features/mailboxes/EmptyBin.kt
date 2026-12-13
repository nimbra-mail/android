package com.riangle.nimbra.features.mailboxes

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.thread.FullAccessDialog
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.EmptyBinOutcome
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.binAccounts
import com.riangle.nimbra.model.emptyBin
import com.riangle.nimbra.model.grantFullAccessThenEmpty
import kotlinx.coroutines.launch

/**
 * Empty Trash or Empty Spam, at the top of the bin's list (iOS: EmptyBinButton): everything in
 * it is deleted from the server for good, every account's under its every-account list. Asked
 * first ([EmptyBinDialogs]).
 */
@Composable
fun EmptyBinButton(key: ListingKey, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    GroupCard(modifier) {
        GroupRow(
            icon = NimbraIcon.Trash,
            iconColor = colors.accentRose,
            title = stringResource(if (key.mailbox == Mailbox.Spam) R.string.empty_spam else R.string.empty_trash),
            divider = false,
            onClick = onClick,
            titleColor = colors.accentRose,
        )
    }
}

/**
 * Empty Trash or Spam as the Mac asks it, while [key] is set: a destructive confirmation
 * first, then, when a Gmail account needs its full mail access, the ask for it (Google's
 * page), after which the bin is emptied. [done] closes the confirmation.
 */
@Composable
fun EmptyBinDialogs(model: AppModel, state: AppState, key: ListingKey?, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    // The bin waiting for an account's full mail access, and that account.
    var needsAccess by remember { mutableStateOf<Pair<ListingKey, String>?>(null) }
    fun empty(bin: ListingKey) {
        scope.launch {
            val outcome = model.emptyBin(bin)
            if (outcome is EmptyBinOutcome.NeedsFullAccess) needsAccess = bin to outcome.accountId
        }
    }
    if (key != null) {
        val colors = NimbraTheme.colors
        val spam = key.mailbox == Mailbox.Spam
        val accounts = state.binAccounts(key).size
        val message = when {
            spam && accounts > 1 -> pluralStringResource(R.plurals.empty_spam_message_all, accounts, accounts)
            spam -> stringResource(R.string.empty_spam_message)
            accounts > 1 -> pluralStringResource(R.plurals.empty_trash_message_all, accounts, accounts)
            else -> stringResource(R.string.empty_trash_message)
        }
        AlertDialog(
            onDismissRequest = done,
            containerColor = colors.surfaceRaised,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = {
                Text(stringResource(if (spam) R.string.empty_spam_question else R.string.empty_trash_question), style = NimbraTextStyle.Headline.style)
            },
            text = { Text(message, style = NimbraTextStyle.Subhead.style) },
            confirmButton = {
                TextButton(onClick = {
                    done()
                    empty(key)
                }) {
                    Text(
                        stringResource(if (spam) R.string.empty_spam else R.string.empty_trash),
                        style = NimbraTextStyle.BodyMedium.style,
                        color = colors.accentRose,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = done) {
                    Text(stringResource(R.string.cancel), style = NimbraTextStyle.Body.style, color = colors.accent)
                }
            },
        )
    }
    needsAccess?.let { (bin, account) ->
        FullAccessDialog(
            grant = { model.grantFullAccessThenEmpty(bin, account) { again -> needsAccess = bin to again } },
            dismiss = { needsAccess = null },
        )
    }
}
