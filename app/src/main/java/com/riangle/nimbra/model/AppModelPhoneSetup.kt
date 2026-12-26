package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.PhoneSetupException
import com.riangle.nimbra.engine.MailError
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Set up from my computer (iOS: AppModel+PhoneSetup.swift): the app's camera reads the code
// Nimbra shows on the computer, the engine fetches the settings from it over the local network,
// and they are imported as a settings backup (AppModelBackup). No password comes with them: each
// account they add is signed in to here. A code only ever comes from the camera, never from a
// link, a message, the clipboard or a file: whoever makes one chooses the settings.

/** Where Set up from my computer is. */
sealed interface PhoneSetupStep {
    /** The camera looks for the code. */
    data object Scan : PhoneSetupStep

    /** The code was read: the settings are on their way. */
    data object Connecting : PhoneSetupStep

    data class Failed(val problem: PhoneSetupProblem) : PhoneSetupStep

    /** The phone has accounts already, or a file was picked: what importing does, to confirm. */
    data class Review(val pending: PendingBackupImport) : PhoneSetupStep
}

/** Why the settings did not come, as the person can act on it. */
enum class PhoneSetupProblem {
    /** The computer did not answer. */
    NotFound,

    /** It did, but the code was used, or the connection was lost: a new code. */
    Interrupted,

    /** A newer Nimbra made the code. */
    Newer,
}

/** Reconnect your accounts: the [accountIds] a computer's settings brought, signed out; none when they held no account. */
data class Reconnecting(val accountIds: List<String>)

/** The accounts [AppState.reconnecting] lists, in the accounts' order. */
val AppState.reconnectingAccounts: List<Account>
    get() = reconnecting?.let { list -> accounts.filter { it.id in list.accountIds } }.orEmpty()

/** Opens the camera screen, from Welcome or Settings › Backup. */
fun AppModel.openPhoneSetup() {
    if (host == null) return showAlert(MailError.Worded(com.riangle.nimbra.R.string.still_opening))
    _state.update { it.copy(phoneSetup = PhoneSetupStep.Scan) }
}

/** Leaves it, at any step: settings still on their way are stopped and dropped. */
fun AppModel.closePhoneSetup() {
    stopReceiving()
    _state.update { it.copy(phoneSetup = null) }
}

/** Scan again, after a failure. */
fun AppModel.scanPhoneSetupAgain() = _state.update {
    if (it.phoneSetup is PhoneSetupStep.Failed) it.copy(phoneSetup = PhoneSetupStep.Scan) else it
}

/**
 * The camera read [text]: any code but a computer's is passed over, and so is everything once
 * one was taken. Its settings are fetched (local network, up to half a minute), then imported
 * straight away on a phone with no account, or reviewed first.
 */
fun AppModel.scannedPhoneSetup(text: String) {
    val host = host ?: return
    if (_state.value.phoneSetup != PhoneSetupStep.Scan || !host.functions.isPhoneSetupCode(text)) return
    val receiver = host.functions.phoneSetup()
    phoneSetupReceiver = receiver
    _state.update { it.copy(phoneSetup = PhoneSetupStep.Connecting) }
    work.launch {
        var problem: PhoneSetupProblem? = null
        val bytes = try {
            host.call {
                try {
                    receiver.receive(text, device.name)
                } catch (error: PhoneSetupException) {
                    problem = error.problem
                    null
                }
            }
        } catch (_: MailError) {
            null
        }
        // Left meanwhile, or another scan started: this one's answer is nobody's.
        if (phoneSetupReceiver !== receiver) return@launch
        phoneSetupReceiver = null
        val pending = bytes?.let { reviewSettingsBackup(null) { ByteArrayInputStream(it) } }
        // Left while it was read.
        if (_state.value.phoneSetup != PhoneSetupStep.Connecting) return@launch
        when {
            pending == null -> _state.update { it.copy(phoneSetup = PhoneSetupStep.Failed(problem ?: PhoneSetupProblem.Interrupted)) }
            _state.value.allAccounts.isEmpty() -> importPhoneSetup(pending)
            else -> _state.update { it.copy(phoneSetup = PhoneSetupStep.Review(pending)) }
        }
    }
}

/** Use a file: Import… with the file [name] picked, whose review shows in place of the camera. */
suspend fun AppModel.setUpFromFile(name: String, open: () -> InputStream) {
    val pending = reviewSettingsBackup(name, open) ?: return
    if (_state.value.phoneSetup == null) return
    stopReceiving()
    _state.update { it.copy(phoneSetup = PhoneSetupStep.Review(pending)) }
}

/**
 * Imports what was scanned or picked, then shows the accounts it added, to sign in to
 * ([AppState.reconnecting]). They are in the engine by then, so an app stopped halfway opens on
 * them signed out, as any other. With none added, Settings › Backup says how it went.
 */
suspend fun AppModel.importPhoneSetup(pending: PendingBackupImport) {
    val done = importSettingsBackup(pending)
    if (done == null) {
        // The alert says why.
        _state.update { it.copy(phoneSetup = null) }
        return
    }
    val added = done.added.map { it.lowercase() }.toSet()
    _state.update { state ->
        val ids = state.accounts.filter { it.email.lowercase() in added }.map { it.id }
        val wasWelcome = state.phase == Phase.Welcome
        if (ids.isEmpty() && !wasWelcome) {
            state.copy(phoneSetup = null, settings = state.settings.copy(broughtIn = done))
        } else {
            state.copy(
                phoneSetup = null,
                reconnecting = Reconnecting(ids),
                showsSettings = false,
                phase = if (state.allAccounts.isEmpty()) state.phase else Phase.SignedIn,
            )
        }
    }
}

/** Later, Open without waiting or Open Nimbra: the inbox, or Welcome with no account to show. */
fun AppModel.finishReconnecting() = _state.update { it.copy(reconnecting = null) }

/** Settings › Backup said what the import did ([SettingsState.broughtIn]). */
fun AppModel.saidBroughtIn() = _state.update { it.copy(settings = it.settings.copy(broughtIn = null)) }

private fun AppModel.stopReceiving() {
    phoneSetupReceiver?.cancel()
    phoneSetupReceiver = null
}

/** What the person can do about it; a code that is none of a computer's, or cancelled, is as one that was lost. */
private val PhoneSetupException.problem: PhoneSetupProblem
    get() = when (this) {
        is PhoneSetupException.NotFound -> PhoneSetupProblem.NotFound
        is PhoneSetupException.Newer -> PhoneSetupProblem.Newer
        else -> PhoneSetupProblem.Interrupted
    }
