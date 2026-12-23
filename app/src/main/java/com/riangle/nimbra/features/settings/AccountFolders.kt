package com.riangle.nimbra.features.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.FolderRole
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.thread.kind
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.MailLabel
import com.riangle.nimbra.model.RoleChoice
import com.riangle.nimbra.model.id
import com.riangle.nimbra.model.isEmptied
import com.riangle.nimbra.model.roleChoices
import com.riangle.nimbra.model.setRoleFolder
import kotlinx.coroutines.launch

/** A folder picked for Trash or Spam, asked about first. */
private data class Asked(val role: FolderRole, val folder: MailLabel)

/**
 * Mailbox behaviors, as the Mac's account page: the folder the account uses for Archive, Trash,
 * Spam, Sent and Drafts, its server's own until one is picked (Gmail: only the label Archive
 * adds). Another folder for Trash or Spam, which Empty deletes for good, is asked about first.
 */
@Composable
fun MailboxBehaviorsScreen(model: AppModel, state: AppState, accountId: String, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    SettingsScreen(stringResource(R.string.mailbox_behaviors), SheetLeading.Back, onBack) { RoleFoldersGroup(model, account) }
}

@Composable
private fun RoleFoldersGroup(model: AppModel, account: Account) {
    val scope = rememberCoroutineScope()
    var choices by remember(account.id) { mutableStateOf<List<RoleChoice>?>(null) }
    /** The folder just picked, shown while the account connects again with it. */
    var picking by remember(account.id) { mutableStateOf<Pair<FolderRole, String?>?>(null) }
    var asked by remember(account.id) { mutableStateOf<Asked?>(null) }
    var isLoading by remember(account.id) { mutableStateOf(true) }
    LaunchedEffect(account.id) {
        choices = model.roleChoices(account.id)
        isLoading = false
    }
    val shown = choices?.takeIf { it.isNotEmpty() }
    if (shown == null) {
        if (isLoading) LoadingFolders() else GroupFootnote(stringResource(R.string.error_failed))
        return
    }
    val gmail = account.kind == AccountKind.GMAIL

    fun pick(role: FolderRole, folder: String?) {
        picking = role to folder
        scope.launch {
            if (model.setRoleFolder(role, folder, account.id)) model.roleChoices(account.id)?.let { choices = it }
            picking = null
        }
    }

    GroupCard {
        shown.forEachIndexed { index, choice ->
            val server = when {
                gmail -> stringResource(R.string.mailbox_all_mail)
                else -> choice.serverName?.let { stringResource(R.string.role_default_folder, it) } ?: stringResource(R.string.role_server_default)
            }
            val options = listOf<Pair<String?, String>>(null to server) + choice.options.map { it.id to it.name }
            MenuRow(
                title = stringResource(choice.role.title),
                selection = picking?.takeIf { it.first == choice.role }?.let { it.second } ?: choice.chosen.takeUnless { choice.isMissing || picking?.first == choice.role },
                options = options,
                onSelect = { id ->
                    val folder = choice.options.firstOrNull { it.id == id }
                    when {
                        id == choice.chosen -> Unit
                        folder != null && choice.role.isEmptied -> asked = Asked(choice.role, folder)
                        else -> pick(choice.role, id)
                    }
                },
                icon = choice.role.icon,
                divider = index > 0,
                enabled = picking == null,
            )
        }
    }
    if (gmail) GroupFootnote(stringResource(R.string.role_gmail_footnote))
    if (shown.any { it.isMissing }) GroupFootnote(stringResource(R.string.role_missing_footnote))
    if (shown.any { it.role.isEmptied && it.chosen != null && !it.isMissing }) GroupFootnote(stringResource(R.string.role_emptied_footnote))

    asked?.let { (role, folder) ->
        val colors = NimbraTheme.colors
        val trash = role == FolderRole.TRASH
        AlertDialog(
            onDismissRequest = { asked = null },
            confirmButton = {
                TextButton({
                    asked = null
                    pick(role, folder.id)
                }) {
                    Text(stringResource(if (trash) R.string.role_use_trash else R.string.role_use_spam), style = NimbraTextStyle.BodyMedium.style, color = colors.accentRose)
                }
            },
            dismissButton = {
                TextButton({ asked = null }) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
            },
            title = {
                Text(
                    stringResource(if (trash) R.string.role_trash_title else R.string.role_spam_title, folder.name),
                    style = NimbraTextStyle.Headline.style,
                    color = colors.textPrimary,
                )
            },
            text = { Text(stringResource(R.string.role_emptied_footnote), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
            containerColor = colors.surfaceRaised,
        )
    }
}

/** While the server says its folders. */
@Composable
private fun LoadingFolders() {
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = NimbraTheme.colors.accent)
    }
}

private val FolderRole.title: Int
    get() = when (this) {
        FolderRole.ARCHIVE -> R.string.role_archive
        FolderRole.TRASH -> R.string.mailbox_trash
        FolderRole.SPAM -> R.string.mailbox_spam
        FolderRole.SENT -> R.string.mailbox_sent
        FolderRole.DRAFTS -> R.string.mailbox_drafts
    }

private val FolderRole.icon: NimbraIcon
    get() = when (this) {
        FolderRole.ARCHIVE -> NimbraIcon.Archive
        FolderRole.TRASH -> NimbraIcon.Trash
        FolderRole.SPAM -> NimbraIcon.Ban
        FolderRole.SENT -> NimbraIcon.Send
        FolderRole.DRAFTS -> NimbraIcon.Draft
    }
