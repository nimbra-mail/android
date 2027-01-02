package com.riangle.nimbra.features.inbox

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.ProviderButton
import com.riangle.nimbra.design.WarningCard
import com.riangle.nimbra.features.settings.ImapSignInAgain
import com.riangle.nimbra.features.settings.provider
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.neverSignedIn
import com.riangle.nimbra.model.signIn

/** From here on, a row's words stack instead of standing side by side. */
private const val STACKED_FONT_SCALE = 1.5f

/**
 * The accounts to sign in to, in the place of the mail they would bring: a mailbox whose
 * accounts are all signed out would otherwise look as if it loaded for ever. [starts]: a
 * sign-in starts. [open]: to the mail, without the accounts left; null while there is none.
 */
@Composable
fun SignInList(model: AppModel, state: AppState, accounts: List<Account>, modifier: Modifier = Modifier, starts: () -> Unit = {}, open: (() -> Unit)? = null) {
    val colors = NimbraTheme.colors
    Box(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
            Text(
                stringResource(if (accounts.size == 1) R.string.reconnect_account else R.string.reconnect_accounts),
                style = NimbraTextStyle.Subject.style,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.reconnect_message),
                style = NimbraTextStyle.Subhead.style,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            )
            SignInRows(model, state, accounts, starts)
            if (open != null) ProviderButton(stringResource(R.string.open_without_waiting), open, Modifier.padding(top = 16.dp)) {}
        }
    }
}

/**
 * An account a row, signed in to with its own kind of sign-in, as its page in Settings does:
 * its provider's page, or its password.
 */
@Composable
private fun SignInRows(model: AppModel, state: AppState, accounts: List<Account>, starts: () -> Unit = {}) {
    // The account whose provider's page is up, and the one whose password is asked for.
    var signingIn by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth()) {
        accounts.forEachIndexed { index, account ->
            if (index > 0) HorizontalDivider(color = NimbraTheme.colors.borderSubtle)
            SignInRow(
                account,
                isSignedIn = account.id !in state.signedOut,
                isWorking = state.isSigningIn && signingIn == account.id,
                enabled = !state.isSigningIn,
            ) {
                starts()
                val provider = account.provider
                if (provider == null) {
                    asking = account.id
                } else {
                    signingIn = account.id
                    model.signIn(provider, again = account.id)
                }
            }
        }
    }
    state.accounts.firstOrNull { it.id == asking }?.let { PasswordSheet(model, state, it) { asking = null } }
}

/** Greyed until it is signed in to, then checked. */
@Composable
private fun SignInRow(account: Account, isSignedIn: Boolean, isWorking: Boolean, enabled: Boolean, signIn: () -> Unit) {
    val colors = NimbraTheme.colors
    val done = stringResource(R.string.signed_in)
    val shown by animateFloatAsState(if (isSignedIn) 1f else 0f, label = "signed in")
    val who = @Composable { modifier: Modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AccountAvatar(account, Modifier.greyed(1f - shown), size = 44.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(account.displayName, style = NimbraTextStyle.BodyMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(account.email, style = NimbraTextStyle.Footnote.style, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val end = @Composable {
        AnimatedContent(if (isSignedIn) 2 else if (isWorking) 1 else 0, label = "sign in") { step ->
            when (step) {
                2 -> Icon(NimbraIcon.Check, tint = colors.accentMint)
                1 -> CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
                else -> Text(stringResource(R.string.imap_sign_in), style = NimbraTextStyle.SubheadMedium.style, color = colors.accent)
            }
        }
    }
    val row = Modifier
        .fillMaxWidth()
        .then(
            if (isSignedIn) Modifier.semantics(mergeDescendants = true) { stateDescription = done }
            else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = signIn),
        )
        .heightIn(min = 48.dp)
        .padding(vertical = 16.dp)
    if (LocalDensity.current.fontScale >= STACKED_FONT_SCALE) {
        Column(row, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            who(Modifier.fillMaxWidth())
            end()
        }
    } else {
        Row(row, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            who(Modifier.weight(1f))
            end()
        }
    }
}

/** Without its colours and half faded at 1, as it is at 0. */
private fun Modifier.greyed(amount: Float): Modifier = if (amount == 0f) this else drawWithContent {
    val paint = Paint().apply {
        colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1f - amount) })
        alpha = 1f - amount / 2
    }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, Size(size.width, size.height)), paint)
        drawContent()
        canvas.restore()
    }
}

/**
 * The card first in a mailbox that has mail to show while an account of it is signed out:
 * nothing else says that its new mail does not come. [onOpen] shows the accounts ([SignInSheet]).
 */
fun LazyListScope.signedOutCard(accounts: List<Account>, onOpen: (List<String>) -> Unit) {
    if (accounts.isEmpty()) return
    item(key = "signed-out", contentType = "signed-out") {
        SignedOutCard(accounts, Modifier.animateItem()) { onOpen(accounts.map { it.id }) }
    }
}

@Composable
private fun SignedOutCard(accounts: List<Account>, modifier: Modifier, onOpen: () -> Unit) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val words = @Composable { place: Modifier ->
        Column(place, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // One account by its name, several by how many they are.
            val title = accounts.singleOrNull()?.let { stringResource(R.string.account_is_signed_out, it.displayName) }
                ?: pluralStringResource(R.plurals.accounts_signed_out, accounts.size, accounts.size)
            Text(title, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary)
            Text(stringResource(R.string.signed_out_no_new_mail), style = NimbraTextStyle.Footnote.style, color = colors.textSecondary)
        }
    }
    val again = @Composable { place: Modifier ->
        Text(stringResource(R.string.sign_in_again_button), style = NimbraTextStyle.SubheadMedium.style, color = colors.accent, textAlign = TextAlign.End, modifier = place)
    }
    WarningCard(
        modifier
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
            .clip(shape)
            // Inbox zero's sky stays out of the tint, so the card reads at any time of day.
            .background(colors.bgList)
            .clickable(role = Role.Button, onClick = onOpen),
    ) {
        if (LocalDensity.current.fontScale >= STACKED_FONT_SCALE) {
            Icon(NimbraIcon.Alert, tint = colors.accentAmber)
            words(Modifier.fillMaxWidth())
            again(Modifier)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(NimbraIcon.Alert, tint = colors.accentAmber)
                words(Modifier.weight(1f))
                again(Modifier.widthIn(max = 140.dp))
            }
        }
    }
}

/**
 * The same list over a mailbox that has mail, as tall as its accounts: those signed in to since
 * it opened stay in it, checked. Closes once every one is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInSheet(model: AppModel, state: AppState, ids: List<String>, onDismiss: () -> Unit) {
    val accounts = ids.mapNotNull { id -> state.accounts.firstOrNull { it.id == id } }
    FittedSheet(
        stringResource(if (accounts.size == 1) R.string.reconnect_account else R.string.reconnect_accounts),
        isDone = accounts.none { it.id in state.signedOut },
        onDismiss,
    ) { SignInRows(model, state, accounts) }
}

/** The account's password or API token, asked for as its page in Settings does. Closes once its server took it. */
@Composable
private fun PasswordSheet(model: AppModel, state: AppState, account: Account, onDismiss: () -> Unit) {
    val isFirst = rememberSaveable(account.id) { model.neverSignedIn(account.id) }
    FittedSheet(account.email, isDone = account.id !in state.signedOut, onDismiss) { ImapSignInAgain(account, model, isFirst = isFirst) }
}

/** A sheet as tall as what it holds under its [title], which goes down by itself once it [isDone]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FittedSheet(title: String, isDone: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(isDone) {
        if (!isDone) return@LaunchedEffect
        sheet.hide()
        onDismiss()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                style = NimbraTextStyle.Headline.style,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
            )
            content()
        }
    }
}
