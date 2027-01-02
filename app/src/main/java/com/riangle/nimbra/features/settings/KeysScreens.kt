package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.design.Avatar
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SealChip
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.WarningCard
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.BookKey
import com.riangle.nimbra.model.addresses
import com.riangle.nimbra.model.bookKey
import com.riangle.nimbra.model.loadKeyBook
import com.riangle.nimbra.model.removeBookKey
import com.riangle.nimbra.model.verifyKey
import kotlinx.coroutines.launch

/** Settings › Privacy & Security › Keys (21 · Keys): people's OpenPGP keys, where each came from and whether it was verified, and importing one. */
@Composable
fun KeysScreen(model: AppModel, state: AppState, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    LaunchedEffect(Unit) { model.loadKeyBook() }
    val book = state.keyBook
    SettingsScreen(stringResource(R.string.keys), SheetLeading.Back, onBack) {
        SettingsHeader(stringResource(R.string.peoples_keys))
        if (!book.isNullOrEmpty()) {
            GroupCard {
                book.forEachIndexed { index, known -> PersonKeyRow(known, divider = index > 0) { open(SettingsPage.Key(known.key.fingerprint)) } }
            }
        } else if (book != null) {
            GroupCard { ListRow(stringResource(R.string.no_keys_yet), titleColor = NimbraTheme.colors.textTertiary, divider = false) }
        }
        GroupFootnote(stringResource(R.string.peoples_keys_footnote))
        GroupCard {
            ListRow(stringResource(R.string.import_a_public_key), icon = NimbraIcon.Upload, divider = false, onClick = { open(SettingsPage.ImportPublicKey) }) {
                ListRowChevron()
            }
        }
        GroupFootnote(stringResource(R.string.no_keys_yet_footnote))
    }
}

/** A person's key: their picture, their name, where the key came from, and its trust. */
@Composable
private fun PersonKeyRow(known: KnownOpenPgpKey, divider: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    Column {
        if (divider) RowDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {}
                .heightIn(min = 50.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(known.key.ownerName, known.key.ownerAddress, size = 28.dp)
            Column(Modifier.weight(1f)) {
                Text(known.key.ownerName, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(known.origin.label), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SealChip(stringResource(known.trust.label), known.trust.tone)
            Icon(NimbraIcon.Next, size = 14.dp, tint = colors.textFaint)
        }
    }
}

/**
 * A person's key (21 · Key): its fingerprint to compare with them, its trust and where it came
 * from, Mark as verified and Remove key. One that took another's place shows both, to accept the
 * new one or keep the old (21 · Key · Changed).
 */
@Composable
fun KeyScreen(model: AppModel, fingerprint: String, isStart: Boolean, onBack: () -> Unit) {
    var book by remember(fingerprint) { mutableStateOf<BookKey?>(null) }
    var isLoaded by remember(fingerprint) { mutableStateOf(false) }
    var isChanging by remember { mutableStateOf(false) }
    suspend fun load() {
        book = model.bookKey(fingerprint)
        isLoaded = true
    }
    LaunchedEffect(fingerprint) { load() }
    val scope = rememberCoroutineScope()
    fun change(work: suspend () -> Unit) {
        if (isChanging) return
        isChanging = true
        scope.launch {
            try {
                work()
            } finally {
                isChanging = false
            }
        }
    }
    val shown = book
    SettingsScreen(shown?.known?.key?.ownerName ?: stringResource(R.string.signing_key), if (isStart) SheetLeading.Close else SheetLeading.Back, onBack) {
        if (shown == null) {
            // Taken out of the book since.
            if (isLoaded) RefusedText(stringResource(R.string.key_not_in_book))
            return@SettingsScreen
        }
        val known = shown.known
        val address = known.key.ownerAddress
        Profile(known.key)
        if (known.trust == OpenPgpKeyTrust.CHANGED) {
            ChangedKey(
                shown,
                enabled = !isChanging,
                accept = { change { if (model.verifyKey(fingerprint)) load() } },
                keepOld = { change { if (model.removeBookKey(fingerprint)) onBack() } },
            )
            return@SettingsScreen
        }
        GroupCard {
            FingerprintBlock(known.key.fingerprint, keyDetails(known.key))
            ListRow(stringResource(R.string.trust), icon = NimbraIcon.Shield) { ListRowValue(stringResource(known.trust.label)) }
            ListRow(stringResource(R.string.key_added_by), icon = NimbraIcon.Mail) { ListRowValue(stringResource(known.origin.label)) }
        }
        // The user's own is theirs already, and goes with the account's key.
        if (shown.isOwn) return@SettingsScreen
        if (known.trust == OpenPgpKeyTrust.UNVERIFIED) {
            SettingsHeader(stringResource(R.string.verify))
            GroupCard {
                ListRow(
                    stringResource(R.string.mark_as_verified), icon = NimbraIcon.ShieldCheck, titleColor = NimbraTheme.colors.accent, divider = false,
                    enabled = !isChanging, onClick = { change { if (model.verifyKey(fingerprint)) load() } },
                )
            }
            GroupFootnote(stringResource(R.string.verify_footnote, known.key.ownerName))
        }
        RemoveGroup(
            title = stringResource(R.string.remove_key),
            ask = stringResource(R.string.remove_book_key_ask, address),
            footnote = stringResource(R.string.remove_book_key_footnote, address),
        ) { if (model.removeBookKey(fingerprint)) onBack() }
    }
}

@Composable
private fun Profile(key: OpenPgpKey) {
    val colors = NimbraTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Avatar(key.ownerName, key.ownerAddress, Modifier.padding(bottom = 6.dp), size = 64.dp)
        Text(key.ownerName, style = NimbraTextStyle.Headline.style, color = colors.textPrimary, textAlign = TextAlign.Center)
        // Every address the key says it is for.
        for (address in key.addresses.take(MOST_ADDRESSES)) {
            Text(address, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, textAlign = TextAlign.Center)
        }
    }
}

/** A key can name any number of addresses: the page shows a few. */
private const val MOST_ADDRESSES = 8

@Composable
private fun ChangedKey(book: BookKey, enabled: Boolean, accept: () -> Unit, keepOld: () -> Unit) {
    val colors = NimbraTheme.colors
    WarningCard(spacing = 10.dp, padding = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(NimbraIcon.ShieldAlert, tint = colors.accentAmber)
            Text(stringResource(R.string.key_changed), style = NimbraTextStyle.Headline.style, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
        }
        Text(stringResource(R.string.key_changed_detail, book.known.key.ownerAddress), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary)
        book.before?.let { before ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.key_before), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
                FingerprintText(before.key.fingerprint, color = colors.textTertiary)
            }
        }
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.key_now), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
            FingerprintText(book.known.key.fingerprint)
        }
    }
    PrimaryButton(stringResource(R.string.accept_new_key), accept, enabled = enabled)
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(colors.surfaceRaised, shape)
            .border(1.dp, colors.borderStrong, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = keepOld),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.keep_old_key), style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
    }
    GroupFootnote(stringResource(R.string.key_changed_footnote))
}
