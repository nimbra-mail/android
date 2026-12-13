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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.design.AccountPictureButton
import com.riangle.nimbra.design.FactRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.model.loadSignatures
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.engine.OAuthProvider
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.askAccountPhotoAgain
import com.riangle.nimbra.model.chooseAccountPicture
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.ownerName
import com.riangle.nimbra.model.pictureUnopened
import com.riangle.nimbra.model.removeAccountInSettings
import com.riangle.nimbra.model.removeAccountPicture
import com.riangle.nimbra.model.signIn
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
 * kept on this phone), signing in again when its sign-in is gone or its Microsoft photo needs
 * it, and removing it from this phone, confirmed first.
 */
@Composable
fun AccountSettingsScreen(model: AppModel, state: AppState, accountId: String, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmsRemove by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(accountId) { model.loadSignatures(accountId) }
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
        SignaturesGroup(state.signatures[accountId].orEmpty(), accountId, open)
        // The addresses it sends from (08 · Settings · Account · Send as).
        GroupCard {
            ListRow(stringResource(R.string.addresses), icon = NimbraIcon.Mail, divider = false, onClick = { open(SettingsPage.Addresses(accountId)) }) {
                ListRowValue("%,d".format(account.aliases.size + 1))
                ListRowChevron()
            }
        }
        when {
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
        Spacer(Modifier.height(8.dp))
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
}

/** The picture with its badge, the owner's name, "address · provider", and Choose a picture in the accent. */
@Composable
private fun Profile(account: Account, state: AppState, onChoose: () -> Unit, onRemove: () -> Unit) {
    val colors = NimbraTheme.colors
    val changing = state.accountPictures.isChanging
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.padding(bottom = 6.dp)) {
            AccountPictureButton(account, account.id in state.accountPictures.chosen, enabled = !changing, onChoose = onChoose, onRemove = onRemove)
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
        Text(
            stringResource(R.string.choose_a_picture),
            style = NimbraTextStyle.Subhead.style,
            color = colors.accent,
            modifier = Modifier.alpha(if (changing) 0.5f else 1f).clickable(enabled = !changing, role = Role.Button, onClick = onChoose),
        )
    }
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
