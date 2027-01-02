package com.riangle.nimbra.features.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PillButton
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SealChip
import com.riangle.nimbra.design.SheetTitle
import com.riangle.nimbra.design.WarningCard
import com.riangle.nimbra.design.color
import com.riangle.nimbra.design.fill
import com.riangle.nimbra.design.icon
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.features.settings.FactsBlock
import com.riangle.nimbra.features.settings.FingerprintBlock
import com.riangle.nimbra.features.settings.detail
import com.riangle.nimbra.features.settings.keyDate
import com.riangle.nimbra.features.settings.label
import com.riangle.nimbra.features.settings.tone
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.Seal
import com.riangle.nimbra.model.SettingsOpening
import com.riangle.nimbra.model.addresses
import com.riangle.nimbra.model.bookKey
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.seals

/** A message's seals, under its sender (23 · Thread · Seal): tapping one opens what it means ([SecuritySheet]). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageSeals(security: MessageSecurity, open: () -> Unit, modifier: Modifier = Modifier) {
    val seals = security.seals
    if (seals.isEmpty()) return
    val hint = stringResource(R.string.security)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (seal in seals) SealChip(stringResource(seal.title), seal.tone, hint = hint, onClick = open)
    }
}

/** The key a message was signed with took the place of another for its sender: compared before it is trusted. */
@Composable
fun ChangedKeyNotice(address: String, compare: () -> Unit) {
    val colors = NimbraTheme.colors
    WarningCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(NimbraIcon.ShieldAlert, tint = colors.accentAmber)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.key_changed), style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary)
                Text(stringResource(R.string.key_changed_detail, address), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary)
            }
        }
        PillButton(stringResource(R.string.compare_fingerprint), accent = true, onClick = compare)
    }
}

/** An OpenPGP key came with the message: Add key puts it in the key book, not verified. */
@Composable
fun AttachedKeyNotice(enabled: Boolean, add: () -> Unit) =
    KeyNotice(NimbraIcon.Key, stringResource(R.string.attached_key), stringResource(R.string.add_key), enabled, add)

/** The message could not be decrypted: why, in place of its body, and the account's Security. */
@Composable
fun LockedNotice(scheme: SecurityScheme, settings: () -> Unit) =
    KeyNotice(NimbraIcon.Lock, stringResource(Seal.Locked.detail(scheme)), stringResource(R.string.security), enabled = true, action = settings)

@Composable
private fun KeyNotice(icon: NimbraIcon, text: String, button: String, enabled: Boolean, action: () -> Unit) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().background(colors.surfaceHover, shape).border(1.dp, colors.borderSubtle, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, tint = colors.accent)
            Text(text, style = NimbraTextStyle.Subhead.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
        }
        PillButton(button, accent = true, enabled = enabled, onClick = action)
    }
}

/**
 * Security (23 · Seal details): what a message's seal means, who signed it and with what: an
 * OpenPGP key's fingerprint, to compare in Settings, or a certificate's subject, issuer and end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySheet(model: AppModel, security: MessageSecurity, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val seal = security.seals.firstOrNull() ?: return
    val signer = security.signature?.signer
    val openpgp = security.scheme == SecurityScheme.OPEN_PGP
    val known by produceState<KnownOpenPgpKey?>(null, signer) {
        value = if (openpgp && signer != null) model.bookKey(signer.fingerprint)?.known else null
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        SheetTitle(stringResource(R.string.security))
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(56.dp).background(seal.tone.fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(seal.tone.icon, size = 26.dp, tint = seal.tone.color)
            }
            Text(stringResource(seal.title), style = NimbraTextStyle.Headline.style, color = colors.textPrimary, textAlign = TextAlign.Center)
            Text(
                stringResource(seal.detail(security.scheme)), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 8.dp),
            )
            val facts = mutableListOf<Pair<String, String>>()
            if (signer != null) {
                facts += stringResource(R.string.signed_by) to (listOf(signer.name) + signer.addresses).filter(String::isNotBlank).distinct().joinToString("\n")
                if (!openpgp) {
                    facts += stringResource(R.string.issued_by) to signer.issuer
                    facts += stringResource(R.string.valid_until) to keyDate(signer.expiresMs)
                }
            }
            known?.let { facts += stringResource(R.string.signing_key) to stringResource(it.origin.label) + " · " + stringResource(it.trust.label) }
            if (security.encryption == EncryptionState.DECRYPTED && seal != Seal.Encrypted) {
                facts += stringResource(R.string.seal_encrypted) to stringResource(R.string.seal_encrypted_detail)
            }
            if (facts.isNotEmpty()) {
                GroupCard {
                    FactsBlock(facts, labelWidth = 80.dp)
                    if (openpgp && signer != null) {
                        RowDivider()
                        FingerprintBlock(signer.fingerprint, details = null)
                        // Only a key the book has can be compared and marked there.
                        if (known != null) {
                            ListRow(stringResource(R.string.compare_fingerprint), icon = NimbraIcon.ShieldCheck, onClick = {
                                onDismiss()
                                model.openSettings(SettingsOpening.Key(signer.fingerprint))
                            }) { ListRowChevron() }
                        }
                    }
                }
            }
        }
    }
}
