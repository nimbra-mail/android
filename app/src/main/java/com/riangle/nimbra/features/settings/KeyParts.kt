package com.riangle.nimbra.features.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OpenPgpKeyOrigin
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.addaccount.EyeButton
import com.riangle.nimbra.model.SealTone
import com.riangle.nimbra.model.addresses
import java.text.DateFormat
import java.util.Date

/** The primary user's name: "Mira" of "Mira <mira@…>"; its address when it has none. */
val OpenPgpKey.ownerName: String
    get() = userIds.firstOrNull()?.substringBefore('<')?.trim()?.trim('"').orEmpty().ifEmpty { ownerAddress }

/** Its first address; "" when it has none. */
val OpenPgpKey.ownerAddress: String get() = addresses.firstOrNull().orEmpty()

@get:StringRes
val OpenPgpKeyOrigin.label: Int
    get() = when (this) {
        OpenPgpKeyOrigin.IMPORTED -> R.string.origin_imported
        OpenPgpKeyOrigin.AUTOCRYPT -> R.string.origin_mail
        OpenPgpKeyOrigin.WKD -> R.string.origin_domain
        OpenPgpKeyOrigin.KEYSERVER -> R.string.origin_server
        OpenPgpKeyOrigin.ATTACHED -> R.string.origin_attached
        OpenPgpKeyOrigin.MANUAL -> R.string.origin_manual
    }

@get:StringRes
val OpenPgpKeyTrust.label: Int
    get() = when (this) {
        OpenPgpKeyTrust.UNVERIFIED -> R.string.trust_unverified
        OpenPgpKeyTrust.VERIFIED -> R.string.trust_verified
        OpenPgpKeyTrust.CHANGED -> R.string.trust_changed
    }

val OpenPgpKeyTrust.tone: SealTone
    get() = when (this) {
        OpenPgpKeyTrust.UNVERIFIED -> SealTone.Neutral
        OpenPgpKeyTrust.VERIFIED -> SealTone.Verified
        OpenPgpKeyTrust.CHANGED -> SealTone.Warning
    }

/** "Dec 23, 2026", as the phone writes dates. */
fun keyDate(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

/** "Ed25519, created Dec 23, 2026", and when it expires. */
@Composable
fun keyDetails(key: OpenPgpKey): String {
    val expires = key.expiresMs
    return if (expires == null) {
        stringResource(R.string.key_details, key.algorithm, keyDate(key.createdMs))
    } else {
        stringResource(R.string.key_details_expires, key.algorithm, keyDate(key.createdMs), keyDate(expires))
    }
}

/** A fingerprint in its groups of four, five to a line, to compare one by one. */
@Composable
fun FingerprintText(fingerprint: String, modifier: Modifier = Modifier, color: Color = NimbraTheme.colors.textPrimary) {
    val lines = remember(fingerprint) { fingerprint.trim().split(Regex("\\s+")).chunked(5).joinToString("\n") { it.joinToString(" ") } }
    Text(lines, style = NimbraTextStyle.Mono.style.copy(lineHeight = 20.sp), color = color, modifier = modifier)
}

/** A key's fingerprint and, under it, what it is ([details]), at the top of a card. */
@Composable
fun FingerprintBlock(fingerprint: String, details: String?, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.fingerprint), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        FingerprintText(fingerprint)
        if (details != null) Text(details, style = NimbraTextStyle.Footnote.style, color = colors.textSecondary)
    }
}

/** Facts one under another, their labels in a column [labelWidth] wide (a certificate's Subject, Issued by and Valid until). */
@Composable
fun FactsBlock(facts: List<Pair<String, String>>, labelWidth: Dp, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    // The labels grow with the font.
    val width = labelWidth * LocalDensity.current.fontScale
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((label, value) in facts) {
            Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(label, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, modifier = Modifier.width(width).padding(top = 1.dp))
                Text(value, style = NimbraTextStyle.Subhead.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** What a certificate says of itself. */
@Composable
fun certificateFacts(certificate: SecurityCertificate): List<Pair<String, String>> = listOf(
    stringResource(R.string.certificate_subject) to (listOf(certificate.name) + certificate.addresses).filter(String::isNotBlank).distinct().joinToString("\n"),
    stringResource(R.string.issued_by) to certificate.issuer,
    stringResource(R.string.valid_until) to keyDate(certificate.expiresMs),
)

/** Asks before something that cannot be undone here ([confirm], in rose unless it only [makes] something). */
@Composable
internal fun AskDialog(title: String, detail: String, confirm: String, makes: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                onDismiss()
                onConfirm()
            }) { Text(confirm, style = NimbraTextStyle.BodyMedium.style, color = if (makes) colors.accent else colors.accentRose) }
        },
        dismissButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(title, style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(detail, style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}

/** A passphrase or a password being typed: hidden unless its eye is tapped, never saved with the screen, and off the keyboard's suggestions. */
@Composable
internal fun SecretRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    fieldModifier: Modifier = Modifier,
    submit: () -> Unit,
) {
    var shows by remember { mutableStateOf(false) }
    FieldRow(
        label = label,
        value = value,
        onValueChange = onValueChange,
        divider = false,
        enabled = enabled,
        fieldModifier = fieldModifier,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        visualTransformation = if (shows) VisualTransformation.None else PasswordVisualTransformation(),
        accessory = { EyeButton(token = false, shown = shows) { shows = !shows } },
    )
}

/** Why something was refused, under what it was about; read out as it comes. */
@Composable
internal fun RefusedText(text: String) {
    Text(
        text,
        style = NimbraTextStyle.Footnote.style,
        color = NimbraTheme.colors.accentRose,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}
