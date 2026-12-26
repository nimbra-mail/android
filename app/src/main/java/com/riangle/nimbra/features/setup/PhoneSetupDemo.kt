package com.riangle.nimbra.features.setup

import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.PendingBackupImport
import com.riangle.nimbra.model.Phase
import com.riangle.nimbra.model.PhoneSetupProblem
import com.riangle.nimbra.model.PhoneSetupStep
import com.riangle.nimbra.model.Reconnecting
import com.riangle.nimbra.model.openPhoneSetup
import com.riangle.nimbra.model.scannedPhoneSetup
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Debug builds, on the sample mail (`--ez signedIn true`), show a screen of Set up from my
 * computer at launch, for screenshots: `--es phoneSetup scan|connecting|not-found|interrupted|
 * newer|review|reconnect|reconnect-one|all-set|no-account`.
 */
fun AppModel.phoneSetupDemo(screen: String) {
    work.launch {
        state.first { it.phase == Phase.SignedIn && it.inboxListing?.isFresh == true }
        // The sample's other accounts are checked by then, which would sign them in here.
        delay(2500)
        val ids = state.value.accounts.map { it.id }
        val step = when (screen) {
            "scan" -> PhoneSetupStep.Scan
            "connecting" -> PhoneSetupStep.Connecting
            "not-found" -> PhoneSetupStep.Failed(PhoneSetupProblem.NotFound)
            "interrupted" -> PhoneSetupStep.Failed(PhoneSetupProblem.Interrupted)
            "newer" -> PhoneSetupStep.Failed(PhoneSetupProblem.Newer)
            "review" -> PhoneSetupStep.Review(
                PendingBackupImport(null, ByteArray(0), BackupReview(state.value.accounts.map { it.email }, listOf("team@example.com"), emptyList())),
            )
            else -> null
        }
        val signedOut = when (screen) {
            "reconnect" -> ids
            "reconnect-one" -> ids.drop(1)
            "all-set" -> emptyList()
            "no-account" -> emptyList()
            else -> null
        }
        _state.update {
            it.copy(
                phoneSetup = step,
                signedOut = signedOut?.toSet() ?: it.signedOut,
                reconnecting = if (signedOut == null) null else Reconnecting(if (screen == "no-account") emptyList() else ids),
            )
        }
    }
}

/**
 * Debug builds hand the camera screen a code (`--es setupCode …`), as an emulator's camera
 * cannot read one: from there on, everything is as after a scan.
 */
fun AppModel.phoneSetupDemoCode(code: String) {
    work.launch {
        state.first { it.phase != Phase.Starting }
        openPhoneSetup()
        delay(1500)
        scannedPhoneSetup(code)
    }
}
