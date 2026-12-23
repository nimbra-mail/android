package com.riangle.nimbra.features.settings

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SecureWindow
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.design.text
import com.riangle.nimbra.model.AccountKeys
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Toast
import com.riangle.nimbra.model.chooseScheme
import com.riangle.nimbra.model.exportKey
import com.riangle.nimbra.model.id
import com.riangle.nimbra.model.keyFileNotSaved
import com.riangle.nimbra.model.loadKeys
import com.riangle.nimbra.model.makeKey
import com.riangle.nimbra.model.removeCertificate
import com.riangle.nimbra.model.removeKey
import com.riangle.nimbra.model.setDefaultProtection
import com.riangle.nimbra.model.show
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings › an account › Security (20 · Security): what it signs and encrypts with, OpenPGP and
 * S/MIME, and what its new messages ask for. An account with both picks which one new mail uses,
 * and its key has a page of its own ([SecurityKeyScreen]).
 */
@Composable
fun SecurityScreen(model: AppModel, state: AppState, accountId: String, isStart: Boolean, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    LaunchedEffect(accountId) { model.loadKeys(accountId) }
    val keys = state.accountKeys[accountId]
    SettingsScreen(stringResource(R.string.security), if (isStart) SheetLeading.Close else SheetLeading.Back, onBack) {
        // Refused by the Keystore: said, never shown as an account with nothing.
        state.keysRefused[accountId]?.let { RefusedText(it.text()) }
        if (keys == null) return@SettingsScreen
        val key = keys.openpgp
        val certificate = keys.certificate
        when {
            key != null && certificate != null -> {
                SchemeGroup(model, accountId, keys)
                NewMessagesGroup(model, accountId, keys)
                SettingsHeader(stringResource(R.string.openpgp))
                GroupCard {
                    ListRow(stringResource(R.string.openpgp_key), icon = NimbraIcon.Key, divider = false, onClick = { open(SettingsPage.SecurityKey(accountId)) }) {
                        ListRowValue(shortFingerprint(key.fingerprint))
                        ListRowChevron()
                    }
                }
                CertificateGroup(model, account, certificate)
            }
            key != null -> {
                KeyGroup(model, account, key)
                NewMessagesGroup(model, accountId, keys)
                RemoveKeyGroup(model, account)
                NoCertificateGroup(accountId, open)
            }
            certificate != null -> {
                CertificateGroup(model, account, certificate)
                NewMessagesGroup(model, accountId, keys)
                NoKeyGroup(model, account, open)
            }
            else -> {
                NoKeyGroup(model, account, open)
                NoCertificateGroup(accountId, open)
            }
        }
    }
}

/** The OpenPGP key of an account with a certificate too: its fingerprint, exporting it, and removing it. */
@Composable
fun SecurityKeyScreen(model: AppModel, state: AppState, accountId: String, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    val key = state.accountKeys[accountId]?.openpgp
    LaunchedEffect(accountId) { if (key == null) model.loadKeys(accountId) }
    SettingsScreen(stringResource(R.string.openpgp_key), SheetLeading.Back, onBack) {
        state.keysRefused[accountId]?.let { RefusedText(it.text()) }
        if (key != null) {
            KeyGroup(model, account, key)
            RemoveKeyGroup(model, account, onRemoved = onBack)
        }
    }
}

/** "8F2A … 94A7". */
internal fun shortFingerprint(fingerprint: String): String {
    val groups = fingerprint.trim().split(Regex("\\s+"))
    return if (groups.size < 3) fingerprint else "${groups.first()} … ${groups.last()}"
}

@Composable
private fun NoKeyGroup(model: AppModel, account: Account, open: (SettingsPage) -> Unit) {
    var asks by rememberSaveable { mutableStateOf(false) }
    var isMaking by remember { mutableStateOf(false) }
    SettingsHeader(stringResource(R.string.openpgp))
    GroupCard {
        ListRow(stringResource(R.string.make_a_key), icon = NimbraIcon.Key, divider = false, enabled = !isMaking, onClick = { asks = true })
        ListRow(stringResource(R.string.import_a_key), icon = NimbraIcon.Upload, enabled = !isMaking, onClick = { open(SettingsPage.ImportKey(account.id)) }) {
            ListRowChevron()
        }
    }
    GroupFootnote(stringResource(R.string.openpgp_footnote))
    if (asks) {
        AskDialog(
            stringResource(R.string.make_key_ask), stringResource(R.string.make_key_detail, account.email), stringResource(R.string.make_key),
            makes = true, onDismiss = { asks = false },
        ) {
            isMaking = true
            model.work.launch {
                model.makeKey(account.id)
                isMaking = false
            }
        }
    }
}

@Composable
private fun NoCertificateGroup(accountId: String, open: (SettingsPage) -> Unit) {
    SettingsHeader(stringResource(R.string.smime))
    GroupCard {
        ListRow(stringResource(R.string.import_a_certificate), icon = NimbraIcon.Upload, divider = false, onClick = { open(SettingsPage.ImportCertificate(accountId)) }) {
            ListRowChevron()
        }
    }
    GroupFootnote(stringResource(R.string.smime_footnote))
}

/** New mail uses: for an account with a key and a certificate only. */
@Composable
private fun SchemeGroup(model: AppModel, accountId: String, keys: AccountKeys) {
    SettingsHeader(stringResource(R.string.new_mail_uses))
    GroupCard(Modifier.selectableGroup()) {
        for ((index, scheme) in listOf(SecurityScheme.OPEN_PGP, SecurityScheme.SMIME).withIndex()) {
            val chosen = keys.security.scheme == scheme
            ListRow(
                stringResource(if (scheme == SecurityScheme.OPEN_PGP) R.string.openpgp else R.string.smime),
                modifier = Modifier.semantics { selected = chosen },
                divider = index > 0,
                role = Role.RadioButton,
                onClick = { if (!chosen) model.work.launch { model.chooseScheme(accountId, scheme) } },
            ) {
                if (chosen) Icon(NimbraIcon.Check, size = 18.dp, tint = NimbraTheme.colors.accent)
            }
        }
    }
    GroupFootnote(stringResource(R.string.new_mail_uses_footnote))
}

/** New messages: Sign and Encrypt, which every message starts with and Compose can change, and the public key with them (OpenPGP). */
@Composable
private fun NewMessagesGroup(model: AppModel, accountId: String, keys: AccountKeys) {
    val asked = keys.security.protection
    val openpgp = keys.security.scheme == SecurityScheme.OPEN_PGP
    var isChanging by remember { mutableStateOf(false) }
    var attaches by remember(accountId) { mutableStateOf(model.device.settings.attachesOwnKey(accountId)) }
    fun set(sign: Boolean, encrypt: Boolean) {
        if (isChanging) return
        isChanging = true
        model.work.launch {
            model.setDefaultProtection(accountId, sign, encrypt)
            isChanging = false
        }
    }
    SettingsHeader(stringResource(R.string.new_messages))
    GroupCard {
        ToggleRow(stringResource(R.string.sign), asked.sign, { set(it, asked.encrypt) }, icon = NimbraIcon.ShieldCheck, divider = false)
        ToggleRow(stringResource(R.string.encrypt), asked.encrypt, { set(asked.sign, it) }, icon = NimbraIcon.Lock)
        if (openpgp) {
            ToggleRow(
                stringResource(R.string.attach_my_public_key), attaches,
                {
                    attaches = it
                    model.device.settings.setAttachesOwnKey(accountId, it)
                },
                icon = NimbraIcon.Key,
            )
        }
    }
    GroupFootnote(stringResource(if (openpgp) R.string.openpgp_encrypt_footnote else R.string.smime_encrypt_footnote))
}

/** The key's fingerprint, Export public key and Back up secret key, each to a file the person picks. */
@Composable
private fun KeyGroup(model: AppModel, account: Account, key: OpenPgpKey) {
    val context = LocalContext.current
    val saved = stringResource(R.string.key_backup_file)
    val name = remember(key.fingerprint) { "OpenPGP_0x${key.fingerprint.filterNot(Char::isWhitespace).takeLast(16)}" }
    var asksPassphrase by remember { mutableStateOf(false) }
    /** What the backup is locked with, while its file is picked; null again once it is written. */
    var passphrase by remember { mutableStateOf<String?>(null) }
    var isWriting by remember { mutableStateOf(false) }

    fun export(uri: Uri, backup: Boolean, passphrase: String?) {
        isWriting = true
        model.work.launch {
            val done = model.exportKey(account.id, backup, passphrase) { bytes ->
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()
                out.use { it.write(bytes) }
            }
            if (done) {
                val file = withContext(Dispatchers.IO) { context.contentResolver.displayName(uri) } ?: "$name.asc"
                model.show(Toast(Toast.What.KeyFileSaved(file)))
            } else {
                // The empty or cut file the picker made says nothing, and is not a backup.
                withContext(Dispatchers.IO) { discard(context, uri) }
            }
            isWriting = false
        }
    }

    // A plain type: the picker keeps the name as it is.
    val publicFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ANY_FILE)) { uri ->
        if (uri != null) export(uri, backup = false, passphrase = null)
    }
    val backupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ANY_FILE)) { uri ->
        val typed = passphrase
        passphrase = null
        when {
            uri == null -> Unit
            // The app was started again behind the picker, and what was typed is gone: no file
            // is better than one without the passphrase the person gave it.
            typed == null -> {
                discard(context, uri)
                model.keyFileNotSaved()
            }
            else -> export(uri, backup = true, passphrase = typed)
        }
    }

    SettingsHeader(stringResource(R.string.openpgp_key))
    GroupCard {
        FingerprintBlock(key.fingerprint, keyDetails(key))
        ListRow(stringResource(R.string.export_public_key), icon = NimbraIcon.Upload, enabled = !isWriting, onClick = { publicFile.launch("$name.asc") }) {
            ListRowChevron()
        }
        ListRow(stringResource(R.string.back_up_secret_key), icon = NimbraIcon.Download, enabled = !isWriting, onClick = { asksPassphrase = true }) {
            ListRowChevron()
        }
    }
    GroupFootnote(stringResource(R.string.public_key_footnote))
    if (asksPassphrase) {
        BackupDialog(onDismiss = { asksPassphrase = false }) { typed ->
            asksPassphrase = false
            passphrase = typed
            backupFile.launch("${name}_$saved.asc")
        }
    }
}

/** Any bytes: the document picker adds no ending of its own to the name. */
private const val ANY_FILE = "application/octet-stream"

/** Deletes the file the picker made, when nothing was written to it. */
private fun discard(context: Context, uri: Uri) {
    try {
        DocumentsContract.deleteDocument(context.contentResolver, uri)
    } catch (_: Exception) {
        // The place it is in does not delete: it stays, empty.
    }
}

/** Before a backup: what the file can do, and the passphrase that locks it, with a warning while there is none. */
@Composable
private fun BackupDialog(onDismiss: () -> Unit, save: (String) -> Unit) {
    val colors = NimbraTheme.colors
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        containerColor = colors.surfaceRaised,
        title = { Text(stringResource(R.string.back_up_secret_key), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SecureWindow()
                Text(stringResource(R.string.key_backup_footnote), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary)
                GroupCard { SecretRow(stringResource(R.string.passphrase), typed, { typed = it }, enabled = true) { save(typed) } }
                Text(stringResource(R.string.backup_passphrase_footnote), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
                if (typed.isEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                        Icon(NimbraIcon.ShieldAlert, size = 18.dp, tint = colors.accentAmber)
                        Text(stringResource(R.string.backup_no_passphrase), style = NimbraTextStyle.Footnote.style, color = colors.textPrimary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ save(typed) }) { Text(stringResource(R.string.save_key_file), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        dismissButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
    )
}

@Composable
private fun RemoveKeyGroup(model: AppModel, account: Account, onRemoved: () -> Unit = {}) = RemoveGroup(
    title = stringResource(R.string.remove_key),
    ask = stringResource(R.string.remove_key_ask, account.email),
    footnote = stringResource(R.string.remove_key_footnote),
) { if (model.removeKey(account.id)) onRemoved() }

/** Remove, in rose, asked first, and what goes with it. */
@Composable
internal fun RemoveGroup(title: String, ask: String, footnote: String, remove: suspend () -> Unit) {
    val colors = NimbraTheme.colors
    val scope = rememberCoroutineScope()
    var asks by rememberSaveable { mutableStateOf(false) }
    GroupCard {
        ListRow(title, icon = NimbraIcon.Trash, titleColor = colors.accentRose, iconColor = colors.accentRose, divider = false, onClick = { asks = true })
    }
    GroupFootnote(footnote)
    if (asks) AskDialog(ask, footnote, title, onDismiss = { asks = false }) { scope.launch { remove() } }
}

/** The certificate: whose it is, who issued it and until when, and Remove. */
@Composable
private fun CertificateGroup(model: AppModel, account: Account, certificate: SecurityCertificate) {
    val colors = NimbraTheme.colors
    var asks by rememberSaveable { mutableStateOf(false) }
    val footnote = stringResource(R.string.remove_certificate_footnote)
    val remove = stringResource(R.string.remove_certificate)
    SettingsHeader(stringResource(R.string.smime_certificate))
    GroupCard {
        FactsBlock(certificateFacts(certificate), labelWidth = 88.dp)
        ListRow(remove, icon = NimbraIcon.Trash, titleColor = colors.accentRose, iconColor = colors.accentRose, onClick = { asks = true })
    }
    GroupFootnote(footnote)
    if (asks) {
        AskDialog(stringResource(R.string.remove_certificate_ask, account.email), footnote, remove, onDismiss = { asks = false }) {
            model.work.launch { model.removeCertificate(account.id) }
        }
    }
}
