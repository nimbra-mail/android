package com.riangle.nimbra.features.setup

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SecondaryButton
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.features.settings.ImapSignInAgain
import com.riangle.nimbra.features.settings.provider
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.finishReconnecting
import com.riangle.nimbra.model.reconnectingAccounts
import com.riangle.nimbra.model.signIn
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * Reconnect your accounts (iOS: ReconnectView), once a computer's settings are in: a row for
 * each account they brought, to sign in to as Settings › the account does (Google's or
 * Microsoft's page, else its password or token in a sheet). The app opens without waiting for
 * any: an account left for later is signed out, as Settings shows it. Back is the bottom button.
 */
@Composable
fun ReconnectScreen(model: AppModel, state: AppState) {
    val colors = NimbraTheme.colors
    val accounts = state.reconnectingAccounts
    val left = accounts.count { it.id in state.signedOut }
    var passwordFor by rememberSaveable { mutableStateOf<String?>(null) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler { progress ->
        try {
            progress.collect { backProgress = it.progress }
            model.finishReconnecting()
        } catch (cancelled: CancellationException) {
            backProgress = 0f
            throw cancelled
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val scale = 1f - 0.1f * backProgress
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(28.dp * backProgress)
                clip = backProgress > 0f
            }
            // What is under it is not to be touched through it.
            .pointerInput(Unit) { detectTapGestures {} }
            .background(colors.bgList)
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.weight(1f).widthIn(max = PAGE_WIDTH).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 32.dp, bottom = 16.dp)) {
            AnimatedContent(left == 0, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) }, label = "title") { ready ->
                Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(if (ready) R.string.setup_all_set else R.string.setup_reconnect),
                        style = NimbraTextStyle.Subject.style, color = colors.textPrimary, modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(
                            when {
                                !ready -> R.string.setup_reconnect_detail
                                accounts.isEmpty() -> R.string.setup_no_account_detail
                                else -> R.string.setup_all_set_detail
                            },
                        ),
                        style = NimbraTextStyle.Subhead.style, color = colors.textSecondary,
                    )
                }
            }
            Column(Modifier.padding(top = 16.dp)) {
                accounts.forEachIndexed { index, account ->
                    if (index > 0) RowDivider()
                    ReconnectRow(account, isSignedIn = account.id !in state.signedOut, enabled = !state.isSigningIn) {
                        val provider = account.provider
                        if (provider != null) model.signIn(provider, again = account.id) else passwordFor = account.id
                    }
                }
            }
        }
        Box(Modifier.widthIn(max = PAGE_WIDTH).padding(horizontal = 24.dp, vertical = 16.dp)) {
            if (left == 0) {
                PrimaryButton(stringResource(R.string.setup_open_nimbra), { model.finishReconnecting() })
            } else {
                SecondaryButton(stringResource(if (left < accounts.size) R.string.setup_open_now else R.string.setup_later), { model.finishReconnecting() })
            }
        }
    }
    accounts.firstOrNull { it.id == passwordFor }?.let { account ->
        PasswordSheet(model, account, isSignedIn = account.id !in state.signedOut) { passwordFor = null }
    }
}

/** An account: greyed until it is signed in to, then with its check. Read as one element. */
@Composable
private fun ReconnectRow(account: Account, isSignedIn: Boolean, enabled: Boolean, onSignIn: () -> Unit) {
    val colors = NimbraTheme.colors
    // At the large font sizes, under the address, which then has the row's width.
    val isLarge = LocalDensity.current.fontScale >= 1.5f
    val signIn = @Composable {
        Text(stringResource(R.string.imap_sign_in), style = NimbraTextStyle.SubheadMedium.style, color = colors.accent.copy(alpha = if (enabled) 1f else 0.5f))
    }
    val strength by animateFloatAsState(if (isSignedIn) 1f else 0f, tween(300), label = "signed in")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .then(
                if (isSignedIn) Modifier.semantics(mergeDescendants = true) {}
                else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onSignIn),
            )
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountAvatar(account, Modifier.greyed { strength }, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Column(Modifier.alpha(0.62f + 0.38f * strength)) {
                Text(account.displayName, style = NimbraTextStyle.BodyMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(account.email, style = NimbraTextStyle.Footnote.style, color = colors.textSecondary, maxLines = if (isLarge) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
            if (isLarge && !isSignedIn) signIn()
        }
        AnimatedContent(isSignedIn, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) }, label = "state") { signedIn ->
            if (signedIn) {
                Icon(NimbraIcon.Check, tint = colors.accentMint, contentDescription = stringResource(R.string.setup_signed_in))
            } else if (!isLarge) {
                signIn()
            }
        }
    }
}

/** Grey and half there at 0, itself at 1. */
private fun Modifier.greyed(strength: () -> Float) = drawWithContent {
    val shown = strength()
    if (shown == 1f) return@drawWithContent drawContent()
    val paint = Paint().apply {
        alpha = 0.5f + 0.5f * shown
        colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(shown) })
    }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), paint)
        drawContent()
        canvas.restore()
    }
}

/** The account's password (or API token), as Settings' Sign in again asks for it. It closes once it took. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasswordSheet(model: AppModel, account: Account, isSignedIn: Boolean, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }
    LaunchedEffect(isSignedIn) { if (isSignedIn) close() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = NimbraTheme.colors.surfaceRaised,
        contentColor = NimbraTheme.colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = NimbraTheme.colors.textFaint) },
    ) {
        Column(Modifier.navigationBarsPadding().imePadding()) {
            SheetNavBar(account.email, SheetLeading.Close, close)
            ImapSignInAgain(account, model, Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp), isFirst = true)
        }
    }
}
