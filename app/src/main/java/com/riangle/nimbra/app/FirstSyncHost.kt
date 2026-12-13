package com.riangle.nimbra.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.riangle.nimbra.R
import com.riangle.nimbra.design.FirstSyncCard
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.FirstSyncService
import com.riangle.nimbra.model.firstSync

/**
 * The first-sync card where the toast floats ([modifier] places it as the toast), while the
 * account shown (any account, in All inboxes) comes down for the first time and the app is in
 * front. A toast takes its place while it shows. Fades in and out.
 */
@Composable
fun FirstSyncHost(state: AppState, modifier: Modifier = Modifier) {
    val inFront by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val service = state.firstSync.takeIf { inFront.isAtLeast(Lifecycle.State.STARTED) && state.toast == null }
    // The words stay as they were while the card fades out.
    val last = remember { arrayOfNulls<FirstSyncService>(1) }
    if (service != null) last[0] = service
    AnimatedVisibility(
        visible = service != null,
        modifier = modifier,
        enter = fadeIn(tween(250)),
        exit = fadeOut(tween(200)),
        label = "first sync",
    ) {
        last[0]?.let { FirstSyncCard(firstSyncText(it)) }
    }
}

/** "Loading Gmail for the first time…", "Loading Outlook…", or "Loading your mail…". */
@Composable
private fun firstSyncText(service: FirstSyncService): String = when (service) {
    FirstSyncService.Gmail -> stringResource(R.string.first_sync, stringResource(R.string.first_sync_gmail))
    FirstSyncService.Outlook -> stringResource(R.string.first_sync, stringResource(R.string.first_sync_outlook))
    FirstSyncService.Mail -> stringResource(R.string.first_sync_mail)
}
