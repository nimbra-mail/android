package com.riangle.nimbra.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.riangle.nimbra.R
import com.riangle.nimbra.app.regular.ComposeSheet
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.design.LocalAccountPhotos
import com.riangle.nimbra.design.LocalAccountStripes
import com.riangle.nimbra.design.LocalAvatarColors
import com.riangle.nimbra.design.LocalOwnAddresses
import com.riangle.nimbra.design.LocalSenderPictures
import com.riangle.nimbra.design.LocalSubjectOwnLine
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.design.text
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.features.addaccount.AddAccountSheet
import com.riangle.nimbra.features.compose.ComposeScreen
import com.riangle.nimbra.features.notifications.NotificationAskSheet
import com.riangle.nimbra.features.settings.BackupReviewSheet
import com.riangle.nimbra.features.settings.SettingsSheet
import com.riangle.nimbra.features.setup.PhoneSetupScreen
import com.riangle.nimbra.features.setup.ReconnectScreen
import com.riangle.nimbra.features.welcome.WelcomeScreen
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.HeldSend
import com.riangle.nimbra.model.Phase
import com.riangle.nimbra.model.PhoneSetupStep
import com.riangle.nimbra.model.accountStripes
import com.riangle.nimbra.model.addAccount
import com.riangle.nimbra.model.closeAddAccount
import com.riangle.nimbra.model.closePhoneSetup
import com.riangle.nimbra.model.dismissAlert
import com.riangle.nimbra.model.followNetwork
import com.riangle.nimbra.model.importPhoneSetup
import com.riangle.nimbra.model.keepSystemContactsCurrent
import com.riangle.nimbra.model.learnContacts
import com.riangle.nimbra.model.leaveHeldSend
import com.riangle.nimbra.model.loadAccountPhotos
import com.riangle.nimbra.model.notNowNotifications
import com.riangle.nimbra.model.openHeldSend
import com.riangle.nimbra.model.openPhoneSetup
import com.riangle.nimbra.model.ownAddresses
import com.riangle.nimbra.model.ownAddressesByAccount
import com.riangle.nimbra.model.retryUnreadable
import com.riangle.nimbra.model.saveHeldDrafts
import com.riangle.nimbra.model.scheduleSnoozeReturns
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.stayCurrent
import com.riangle.nimbra.model.stayOnTime
import com.riangle.nimbra.model.turnOnNotifications
import kotlinx.coroutines.launch

/**
 * The root: Welcome until there is an account, then the tabs or the large screens' columns
 * ([AdaptiveRoot]) (iOS: RootView); the
 * add-account sheet, 16 · Ask and alerts over them, and the mail kept current while it is in front.
 */
@Composable
fun NimbraApp(model: AppModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val window = rememberWindowShape()
    // Settings › Appearance › Account colors: each account's colour for its rows in lists of
    // several accounts; none while it is off.
    val stripes = remember(state.accountColors, state.accounts) {
        if (!state.accountColors) {
            emptyMap()
        } else {
            accountStripes(state.accounts)
                .mapNotNull { (id, hex) -> engineColor(hex)?.let { id to it } }
                .toMap()
        }
    }

    CompositionLocalProvider(
        LocalSenderPictures provides model.pictures,
        LocalAvatarColors provides model.avatarColors,
        LocalAccountPhotos provides state.accountPictures.photos,
        LocalSubjectOwnLine provides (state.preferences?.subjectOwnLine ?: true),
        LocalAccountStripes provides stripes,
        LocalOwnAddresses provides remember(state.allAccounts) { state.ownAddressesByAccount },
    ) {
        // Covered by Reconnect your accounts, it is not TalkBack's to read.
        val covered = if (state.reconnecting != null) Modifier.clearAndSetSemantics {} else Modifier
        Box(Modifier.fillMaxSize().then(covered).background(NimbraTheme.colors.bgList)) {
            when (state.phase) {
                // The launch: the list's background alone, as iOS's.
                Phase.Starting -> Unit
                Phase.Welcome -> WelcomeScreen(
                    isSigningIn = state.isSigningIn,
                    onSignIn = { model.signIn(it) },
                    onOtherAddress = { model.addAccount(AddAccountStart.OtherAddress) },
                    onGmail = { model.addAccount(AddAccountStart.Gmail) },
                    onSetUp = { model.openPhoneSetup() },
                    window = window,
                )
                // The tabs, or the foldable's and the tablet's columns, by the window's width.
                Phase.SignedIn -> AdaptiveRoot(model, state, window)
            }
        }
        // 04 · Compose, over the tabs as iOS's sheet: up from the bottom, and back down; on a
        // tablet, its centred page (ComposeSheetSizing).
        AnimatedContent(
            targetState = state.composer.takeIf { state.phase == Phase.SignedIn },
            contentKey = { it?.id },
            transitionSpec = { slideInVertically(tween(350)) { it } togetherWith slideOutVertically(tween(300)) { it } },
            label = "composer",
        ) { composer ->
            if (composer == null) return@AnimatedContent
            if (window.layout == AppLayout.Regular) {
                ComposeSheet(window.width, window.height) { ComposeScreen(model, state, composer) }
            } else {
                ComposeScreen(model, state, composer)
            }
        }
        // Reconnect your accounts, over the tabs once a computer's settings are in (or over Welcome, with no account in them).
        AnimatedContent(
            targetState = state.reconnecting != null,
            transitionSpec = { slideInVertically(tween(350)) { it } togetherWith slideOutVertically(tween(300)) { it } },
            label = "reconnect",
        ) { shown -> if (shown) ReconnectScreen(model, state) }
        if (state.showsSettings) SettingsSheet(model, state, centred = window.layout == AppLayout.Regular, width = window.width, height = window.height)
    }
    state.addingAccount?.let { start -> AddAccount(model, start, state.isSigningIn) }
    PhoneSetup(model, state.phoneSetup)
    // 16 · Ask waits until the accounts are signed in to, or left for later.
    if (state.notifications.isAsking && state.reconnecting == null && state.phoneSetup == null) {
        NotificationAskSheet(
            onTurnOn = { model.turnOnNotifications() },
            onNotNow = { model.notNowNotifications() },
            centred = window.layout == AppLayout.Regular,
        )
    }
    state.alert?.let { error -> Alert(error) { model.dismissAlert() } }
    // Never over what is being written, which Open would put away.
    if (state.alert == null && state.composer == null) state.heldSends.firstOrNull()?.let { HeldSendDialog(it, model) }
    StayCurrent(model, state.phase, state.accountId, state.snoozes)
    KeepPictures(model, state)
    FollowNetwork(model, state)
}

/** Set up from my computer, over Welcome or Settings: the camera, or what the import would change, to confirm. */
@Composable
private fun PhoneSetup(model: AppModel, step: PhoneSetupStep?) {
    val scope = rememberCoroutineScope()
    when (step) {
        null -> Unit
        is PhoneSetupStep.Review -> BackupReviewSheet(step.pending, onDismiss = { model.closePhoneSetup() }) {
            scope.launch { model.importPhoneSetup(step.pending) }
        }
        else -> PhoneSetupScreen(model, step)
    }
}

/**
 * Whether the device has a network, followed while the app is started (`followNetwork`), and
 * threads that could not be loaded read again once the connection or the network is back
 * (iOS: RootView's Reading).
 */
@Composable
private fun FollowNetwork(model: AppModel, state: AppState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.followNetwork() }
    }
    LaunchedEffect(state.isOffline) {
        if (state.isOffline) return@LaunchedEffect
        model.saveHeldDrafts()
        model.retryUnreadable()
    }
    LaunchedEffect(state.hasNetwork) {
        if (state.hasNetwork) model.retryUnreadable()
    }
}

/**
 * The accounts' pictures (as kept at once, then the provider asked once a run, when the
 * accounts change), senders' pictures that could not be asked for asked again once the app is
 * back in front or online, and the phone's contacts kept current while the app is in front
 * (never asking for access; nothing while Contacts is off).
 */
@Composable
private fun KeepPictures(model: AppModel, state: AppState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val signedIn = state.phase == Phase.SignedIn
    LaunchedEffect(signedIn, state.accounts.map { it.id }) {
        if (signedIn) model.loadAccountPhotos()
    }
    LaunchedEffect(state.isOffline) {
        if (!state.isOffline) model.pictures.retry()
    }
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.pictures.retry() }
    }
    LaunchedEffect(signedIn, state.ownAddresses, state.contacts.isOn) {
        if (!signedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.keepSystemContactsCurrent() }
    }
}

/**
 * While the app is in front: everything brought up to date and kept so (`stayCurrent`,
 * started over when another account is shown), snoozes, the outbox and send later on time
 * (`stayOnTime`), the snoozes' returns scheduled again whenever the snoozes change, and
 * address suggestions learnt from mail a page at a time (`learnContacts`). All end when the app
 * leaves the front.
 */
@Composable
private fun StayCurrent(model: AppModel, phase: Phase, accountId: String?, snoozes: Map<String, List<SnoozedThread>>) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(phase, accountId) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.stayCurrent() }
    }
    LaunchedEffect(phase) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.stayOnTime() }
    }
    // Snoozed, unsnoozed or answered: the returns waiting for their time follow.
    LaunchedEffect(phase, snoozes) {
        if (phase == Phase.SignedIn) model.scheduleSnoozeReturns()
    }
    LaunchedEffect(phase) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.learnContacts() }
    }
}

/**
 * The add-account sheet: Material's, full height, as the iOS app's large sheet. Its handle
 * sits over the page, as iOS's drag indicator does, so the page's glow reaches the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAccount(model: AppModel, start: AddAccountStart, isSigningIn: Boolean) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheet.hide() }.invokeOnCompletion { model.closeAddAccount() }
    }
    ModalBottomSheet(
        onDismissRequest = { model.closeAddAccount() },
        sheetState = sheet,
        containerColor = NimbraTheme.colors.surfaceRaised,
        contentColor = NimbraTheme.colors.textPrimary,
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            AddAccountSheet(model, start, isSigningIn, close)
            BottomSheetDefaults.DragHandle(
                Modifier.align(Alignment.TopCenter).offset(y = (-16).dp),
                color = NimbraTheme.colors.textFaint,
            )
        }
    }
}

/**
 * A Send later message that was due and stayed here, as it cannot be protected as it asks: which,
 * why, and Open (when this phone can read its draft). Kept out of screenshots and Recents, as
 * its subject may be one that was to be encrypted.
 */
@Composable
private fun HeldSendDialog(held: HeldSend, model: AppModel) {
    val colors = NimbraTheme.colors
    val subject = held.subject.trim()
    val named = if (subject.isEmpty()) stringResource(R.string.a_message) else stringResource(R.string.quoted_subject, subject)
    AlertDialog(
        onDismissRequest = { model.leaveHeldSend(held) },
        confirmButton = {
            if (held.problem != null) {
                TextButton({ model.openHeldSend(held) }) { Text(stringResource(R.string.open), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
            }
        },
        dismissButton = {
            TextButton({ model.leaveHeldSend(held) }) {
                Text(stringResource(if (held.problem != null) R.string.not_now else R.string.ok), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
            }
        },
        title = { Text(stringResource(R.string.was_not_sent, named), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(held.why.text() + " " + stringResource(R.string.it_is_in_drafts), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}

/** What the person did that failed: the error's title and words, and OK. */
@Composable
private fun Alert(error: MailError, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.ok), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(error.title), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(error.words.text(), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}
