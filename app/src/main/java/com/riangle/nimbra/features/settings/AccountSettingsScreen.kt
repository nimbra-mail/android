package com.riangle.nimbra.features.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.InboxCategories
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.AccountPictureButton
import com.riangle.nimbra.design.ColorSwatches
import com.riangle.nimbra.design.FactRow
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.engine.OAuthProvider
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.askAccountPhotoAgain
import com.riangle.nimbra.model.canTurnOff
import com.riangle.nimbra.model.chooseAccountPicture
import com.riangle.nimbra.model.clearAccountMailConfirmed
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.domain
import com.riangle.nimbra.model.keepAccountNickname
import com.riangle.nimbra.model.loadCategories
import com.riangle.nimbra.model.loadKeys
import com.riangle.nimbra.model.loadSignatures
import com.riangle.nimbra.model.notifyImportantOnly
import com.riangle.nimbra.model.ownerName
import com.riangle.nimbra.model.palette
import com.riangle.nimbra.model.pickAccountColor
import com.riangle.nimbra.model.pickAvatarColor
import com.riangle.nimbra.model.pickCategoryStyle
import com.riangle.nimbra.model.pictureUnopened
import com.riangle.nimbra.model.removeAccountInSettings
import com.riangle.nimbra.model.removeAccountPicture
import com.riangle.nimbra.model.setNotifies
import com.riangle.nimbra.model.showStorage
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.sortOnGmail
import com.riangle.nimbra.model.turnOffAccount
import com.riangle.nimbra.model.turnOnAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The most a picked picture may weigh before it is read: past it, it is not a photo to keep. */
private const val MOST_PICKED_BYTES = 40 * 1024 * 1024

/** The stream's bytes, or null past [MOST_PICKED_BYTES]. */
private fun readAtMost(input: java.io.InputStream): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) return out.toByteArray()
        if (out.size() + read > MOST_PICKED_BYTES) return null
        out.write(buffer, 0, read)
    }
}

/**
 * 08 · Settings · Account (iOS: AccountSettingsView): who it is and its picture (one to choose,
 * kept on this phone), its name and colour (as the Mac's account page), its signatures, the
 * addresses it sends from, its Mail group (Always Bcc, its notifications, the folders it uses and
 * a Microsoft account's shared mailboxes), signing in again when its sign-in is gone or its
 * Microsoft photo needs it, what it keeps on this phone and clearing it, turning it off and on,
 * and removing it from this phone, confirmed first. While it is off, only what works without
 * opening it shows.
 */
@Composable
fun AccountSettingsScreen(model: AppModel, state: AppState, accountId: String, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmsRemove by rememberSaveable { mutableStateOf(false) }
    var confirmsClear by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(accountId) { model.loadSignatures(accountId) }
    LaunchedEffect(accountId) { model.showStorage() }
    /** Signed in again for the Microsoft photo: the provider is asked once the sign-in ends. */
    var awaitsPhoto by remember { mutableStateOf(false) }
    LaunchedEffect(state.isSigningIn) {
        if (!state.isSigningIn && awaitsPhoto) {
            awaitsPhoto = false
            model.askAccountPhotoAgain(accountId)
        }
    }
    // The system's photo picker: no access to the photos is asked for.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use(::readAtMost)
                } catch (_: Exception) {
                    null
                }
            }
            if (bytes == null) model.pictureUnopened() else model.chooseAccountPicture(accountId, bytes)
        }
    }
    val choose = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    SettingsScreen(account.displayName, SheetLeading.Back, onBack) {
        Profile(account, state, choose) { model.removeAccountPicture(accountId) }
        // Its Space, with Spaces only.
        AccountSpaceGroup(model, state, account)
        LookGroup(model, account)
        if (!account.off) {
            SignaturesGroup(state.signatures[accountId].orEmpty(), accountId, open)
            // The addresses it sends from (08 · Settings · Account · Send as).
            GroupCard {
                ListRow(stringResource(R.string.addresses), icon = NimbraIcon.Mail, divider = false, onClick = { open(SettingsPage.Addresses(accountId)) }) {
                    ListRowValue("%,d".format(account.aliases.size + 1))
                    ListRowChevron()
                }
            }
            CategoriesGroup(model, account, state.categories[accountId])
            MailGroup(model, account, state.accountKeys[accountId]?.security, open)
        }
        when {
            // Off: turned on first.
            account.off -> Unit
            accountId in state.signedOut -> {
                val provider = account.provider
                if (provider != null) {
                    SignInAgainGroup(provider, state.isSigningIn) { model.signIn(provider, again = accountId) }
                } else if (account.kind == AccountKind.IMAP || account.kind == AccountKind.JMAP) {
                    ImapSignInAgain(account, model)
                }
            }
            accountId in state.accountPictures.notAllowed && accountId !in state.accountPictures.chosen ->
                MicrosoftPhotoGroup(state.isSigningIn) {
                    awaitsPhoto = true
                    model.signIn(OAuthProvider.Microsoft, again = accountId)
                }
        }
        StorageGroup(state, account) { confirmsClear = true }
        Spacer(Modifier.height(8.dp))
        GroupCard {
            ListRow(
                stringResource(if (account.off) R.string.turn_on_account else R.string.turn_off_account),
                icon = NimbraIcon.Power,
                divider = false,
                // One account always stays on.
                enabled = accountId !in state.switchingAccounts && (account.off || state.canTurnOff(accountId)),
                onClick = { if (account.off) model.turnOnAccount(accountId) else model.turnOffAccount(accountId) },
            )
        }
        GroupFootnote(
            stringResource(
                when {
                    account.off -> R.string.account_off_footnote
                    state.canTurnOff(accountId) -> R.string.turn_off_account_footnote
                    else -> R.string.account_last_on
                },
            ),
        )
        GroupCard {
            ListRow(
                stringResource(R.string.remove_account),
                icon = NimbraIcon.Trash,
                titleColor = NimbraTheme.colors.accentRose,
                iconColor = NimbraTheme.colors.accentRose,
                divider = false,
                onClick = { confirmsRemove = true },
            )
        }
        GroupFootnote(stringResource(R.string.remove_account_footnote))
    }

    if (confirmsRemove) {
        val colors = NimbraTheme.colors
        AlertDialog(
            onDismissRequest = { confirmsRemove = false },
            confirmButton = {
                TextButton({
                    confirmsRemove = false
                    scope.launch { if (model.removeAccountInSettings(accountId)) onBack() }
                }) { Text(stringResource(R.string.remove), style = NimbraTextStyle.BodyMedium.style, color = colors.accentRose) }
            },
            dismissButton = {
                TextButton({ confirmsRemove = false }) {
                    Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
                }
            },
            title = { Text(stringResource(R.string.remove_account_title, account.email), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
            text = { Text(stringResource(R.string.remove_account_message), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
            containerColor = colors.surfaceRaised,
        )
    }

    if (confirmsClear) {
        val colors = NimbraTheme.colors
        AlertDialog(
            onDismissRequest = { confirmsClear = false },
            confirmButton = {
                TextButton({
                    confirmsClear = false
                    model.clearAccountMailConfirmed(accountId)
                }) { Text(stringResource(R.string.clear), style = NimbraTextStyle.BodyMedium.style, color = colors.accentRose) }
            },
            dismissButton = {
                TextButton({ confirmsClear = false }) {
                    Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
                }
            },
            title = { Text(stringResource(R.string.clear_account_mail_title), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
            text = {
                Text(
                    stringResource(R.string.clear_account_mail_message, storageSize(state, accountId)),
                    style = NimbraTextStyle.Subhead.style,
                    color = colors.textSecondary,
                )
            },
            containerColor = colors.surfaceRaised,
        )
    }
}

/**
 * Name and Color, as the Mac's account page: what the account is called where accounts are
 * listed, kept when it is done (Done, leaving the field or the page), and the colour of what is
 * selected while it is shown.
 */
@Composable
private fun LookGroup(model: AppModel, account: Account) {
    var nickname by rememberSaveable(account.id) { mutableStateOf(account.nickname) }
    var focused by remember { mutableStateOf(false) }
    val typed by rememberUpdatedState(nickname)
    val focus = LocalFocusManager.current
    // Leaving the page keeps what was typed.
    DisposableEffect(account.id) { onDispose { model.keepAccountNickname(account.id, typed) } }
    // Kept (trimmed, held to a length), the field shows it as the engine has it.
    LaunchedEffect(account.nickname) { if (!focused) nickname = account.nickname }
    SettingsHeader(stringResource(R.string.account_name_header))
    GroupCard {
        FieldRow(
            label = stringResource(R.string.account_name),
            value = nickname,
            onValueChange = { nickname = it },
            divider = false,
            placeholder = account.domain,
            fieldModifier = Modifier.onFocusChanged { state ->
                if (focused && !state.isFocused) model.keepAccountNickname(account.id, nickname)
                focused = state.isFocused
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
    }
    GroupFootnote(stringResource(R.string.account_name_footnote))
    SettingsHeader(stringResource(R.string.color_header))
    GroupCard {
        ColorSwatches(model.palette(), account.color, { model.pickAccountColor(account.id, it) }, Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
    }
    GroupFootnote(stringResource(R.string.account_color_footnote))
    SettingsHeader(stringResource(R.string.avatar_color))
    LaunchedEffect(account.email) { model.avatarColors.show(account.email) }
    GroupCard {
        ColorSwatches(
            model.palette(), model.avatarColors.of(account.email), { model.pickAvatarColor(account.email, it) },
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
    GroupFootnote(stringResource(R.string.avatar_color_footnote))
}

/** Storage, as the Mac's account page: what the account takes on this phone, and clearing it. */
@Composable
private fun StorageGroup(state: AppState, account: Account, onClear: () -> Unit) {
    SettingsHeader(stringResource(R.string.storage_header))
    GroupCard {
        ListRow(stringResource(R.string.storage_on_this_phone), icon = NimbraIcon.Archive, divider = false) {
            ListRowValue(storageSize(state, account.id))
        }
        ListRow(
            stringResource(R.string.clear_account_mail),
            icon = NimbraIcon.Trash,
            titleColor = NimbraTheme.colors.accentRose,
            iconColor = NimbraTheme.colors.accentRose,
            enabled = account.id !in state.settings.clearingAccounts && account.id !in state.signedOut,
            onClick = onClear,
        )
    }
    GroupFootnote(stringResource(R.string.clear_account_mail_footnote))
}

/** What the account takes on this phone, as Files says sizes ("48.3 MB"). */
@Composable
private fun storageSize(state: AppState, accountId: String): String {
    val bytes = state.settings.accountStorage[accountId] ?: 0uL
    return android.text.format.Formatter.formatShortFileSize(LocalContext.current, minOf(bytes, Long.MAX_VALUE.toULong()).toLong())
}

/** The picture with its badge, the owner's name, "address · provider", and Choose a picture in the accent (not for an account turned off, whose pictures the engine keeps closed). */
@Composable
private fun Profile(account: Account, state: AppState, onChoose: () -> Unit, onRemove: () -> Unit) {
    val colors = NimbraTheme.colors
    val changing = state.accountPictures.isChanging
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.padding(bottom = 6.dp)) {
            if (account.off) {
                AccountAvatar(account, Modifier.clearAndSetSemantics {}, size = 64.dp)
            } else {
                AccountPictureButton(account, account.id in state.accountPictures.chosen, enabled = !changing, onChoose = onChoose, onRemove = onRemove)
            }
        }
        Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(account.ownerName, style = NimbraTextStyle.Headline.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.email_and_provider, account.email, stringResource(account.providerLabel)),
                style = NimbraTextStyle.Footnote.style,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!account.off) {
            Text(
                stringResource(R.string.choose_a_picture),
                style = NimbraTextStyle.Subhead.style,
                color = colors.accent,
                modifier = Modifier.alpha(if (changing) 0.5f else 1f).clickable(enabled = !changing, role = Role.Button, onClick = onChoose),
            )
        }
    }
}

/**
 * Mail (19 · Security · Account · Scrolled): Always Bcc, its notifications, the folders it uses
 * and, for Microsoft, the mailboxes shared with it.
 */
@Composable
private fun MailGroup(model: AppModel, account: Account, security: AccountSecurity?, open: (SettingsPage) -> Unit) {
    LaunchedEffect(account.id) { model.loadKeys(account.id) }
    SettingsHeader(stringResource(R.string.settings_mail_header))
    GroupCard {
        AlwaysBccRow(account, open)
        ToggleRow(stringResource(R.string.spaces_menu_mute), account.muted, { muted -> model.setNotifies(!muted, account.id) }, icon = NimbraIcon.BellOff)
        ListRow(stringResource(R.string.security), icon = NimbraIcon.Shield, onClick = { open(SettingsPage.Security(account.id)) }) {
            // The standard its new messages use.
            when (security?.scheme) {
                SecurityScheme.OPEN_PGP -> ListRowValue(stringResource(R.string.openpgp))
                SecurityScheme.SMIME -> ListRowValue(stringResource(R.string.smime))
                null -> Unit
            }
            ListRowChevron()
        }
        ListRow(stringResource(R.string.mailbox_behaviors), icon = NimbraIcon.Folder, onClick = { open(SettingsPage.MailboxBehaviors(account.id)) }) {
            ListRowChevron()
        }
        if (account.kind == AccountKind.MICROSOFT) {
            ListRow(stringResource(R.string.shared_mailboxes), icon = NimbraIcon.Users, onClick = { open(SettingsPage.SharedMailboxes(account.id)) }) {
                if (account.sharedMailboxes.isNotEmpty()) ListRowValue("%,d".format(account.sharedMailboxes.size))
                ListRowChevron()
            }
        }
    }
}

/**
 * How the account's inbox is divided: off, categories, or Important and Other; which of it
 * notifies; and for Gmail, whether Nimbra also moves mail in Gmail itself, asked first with
 * what it does there.
 */
@Composable
private fun CategoriesGroup(model: AppModel, account: Account, categories: InboxCategories?) {
    LaunchedEffect(account.id) { model.loadCategories(account.id) }
    if (categories == null) return
    val style = categories.style
    val divided = style != CategoryStyle.OFF
    val sortsOnGmail = divided && account.kind == AccountKind.GMAIL
    var asksGmail by rememberSaveable { mutableStateOf(false) }
    if (asksGmail) {
        AskDialog(
            stringResource(R.string.sort_on_gmail_question),
            stringResource(R.string.sort_on_gmail_explained),
            confirm = stringResource(R.string.continue_word),
            makes = true,
            onDismiss = { asksGmail = false },
        ) { model.sortOnGmail(account.id, true) }
    }
    GroupCard {
        MenuRow(
            stringResource(R.string.inbox_categories),
            selection = style,
            options = listOf(
                CategoryStyle.OFF to stringResource(R.string.setting_off),
                CategoryStyle.CATEGORIES to stringResource(R.string.categories_style),
                CategoryStyle.IMPORTANT_OTHER to stringResource(R.string.categories_important_other),
            ),
            onSelect = { model.pickCategoryStyle(account.id, it) },
            icon = NimbraIcon.Inbox,
            divider = false,
        )
        if (divided) {
            ToggleRow(stringResource(R.string.important_only), categories.importantOnly, { model.notifyImportantOnly(account.id, it) }, icon = NimbraIcon.Bell)
        }
        if (sortsOnGmail) {
            ToggleRow(
                stringResource(R.string.sort_on_gmail), categories.sortOnGmail,
                { on -> if (on) asksGmail = true else model.sortOnGmail(account.id, false) }, icon = NimbraIcon.Sort,
            )
        }
    }
    GroupFootnote(
        listOfNotNull(
            stringResource(R.string.inbox_categories_footnote),
            when (style) {
                CategoryStyle.OFF -> null
                CategoryStyle.CATEGORIES -> stringResource(R.string.important_only) + ": " + stringResource(R.string.important_only_categories)
                CategoryStyle.IMPORTANT_OTHER -> stringResource(R.string.important_only) + ": " + stringResource(R.string.important_only_important)
            },
            if (sortsOnGmail) stringResource(R.string.sort_on_gmail) + ": " + stringResource(R.string.sort_on_gmail_footnote) else null,
        ).joinToString("\n"),
    )
}

/** The account's signatures, the default marked, then New signature. */
@Composable
private fun SignaturesGroup(signatures: List<SignatureInfo>, accountId: String, open: (SettingsPage) -> Unit) {
    SettingsHeader(stringResource(R.string.signatures_header))
    GroupCard {
        signatures.forEachIndexed { index, signature ->
            ListRow(
                signature.displayName(),
                icon = NimbraIcon.Pen,
                divider = index > 0,
                onClick = { open(SettingsPage.Signature(accountId, signature.id)) },
            ) {
                if (signature.isDefault) ListRowValue(stringResource(R.string.default_value))
                ListRowChevron()
            }
        }
        ListRow(
            stringResource(R.string.new_signature),
            icon = NimbraIcon.Plus,
            titleColor = NimbraTheme.colors.accent,
            divider = signatures.isNotEmpty(),
            onClick = { open(SettingsPage.Signature(accountId, null)) },
        )
    }
    GroupFootnote(stringResource(R.string.signatures_footnote))
}

/** Google or Microsoft ended the sign-in: Sign in again opens their page. */
@Composable
private fun SignInAgainGroup(provider: OAuthProvider, isSigningIn: Boolean, onSignIn: () -> Unit) {
    GroupCard {
        ListRow(
            stringResource(R.string.sign_in_again_button),
            icon = NimbraIcon.Reload,
            titleColor = NimbraTheme.colors.accent,
            divider = false,
            enabled = !isSigningIn,
            onClick = onSignIn,
        )
    }
    GroupFootnote(
        stringResource(if (provider == OAuthProvider.Google) R.string.google_signed_out_footnote else R.string.microsoft_signed_out_footnote),
    )
}

/** A Microsoft sign-in from before Nimbra asked for the photo: signing in again shares it. */
@Composable
private fun MicrosoftPhotoGroup(isSigningIn: Boolean, onSignIn: () -> Unit) {
    GroupCard {
        FactRow(NimbraIcon.User, stringResource(R.string.microsoft_photo_title), stringResource(R.string.microsoft_photo_detail), divider = false)
        ListRow(
            stringResource(R.string.sign_in_again_button),
            icon = NimbraIcon.Reload,
            titleColor = NimbraTheme.colors.accent,
            enabled = !isSigningIn,
            onClick = onSignIn,
        )
    }
}
