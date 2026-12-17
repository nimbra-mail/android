package com.riangle.nimbra.features.addaccount

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.signIn

/**
 * The add-account sheet's pages: the providers (09), and another address's setup (10) or the
 * Gmail form on top of them, or either on its own from Welcome. [onClose] closes the sheet.
 */
@Composable
fun AddAccountSheet(model: AppModel, start: AddAccountStart, isSigningIn: Boolean, onClose: () -> Unit) {
    if (start != AddAccountStart.Providers) {
        ImapSetupScreen(model, start == AddAccountStart.Gmail, isSigningIn, SheetLeading.Close, onLeave = onClose, onDone = onClose)
        return
    }
    // The setup shown over the providers: another address, or Gmail.
    var setup by rememberSaveable { mutableStateOf<AddAccountStart?>(null) }
    BackHandler(enabled = setup != null) { setup = null }
    AnimatedContent(
        targetState = setup,
        transitionSpec = {
            if (targetState != null) {
                slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
            } else {
                slideInHorizontally { -it } togetherWith slideOutHorizontally { it }
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "add account",
    ) { shown ->
        if (shown != null) {
            ImapSetupScreen(model, shown == AddAccountStart.Gmail, isSigningIn, SheetLeading.Back, onLeave = { setup = null }, onDone = onClose)
        } else {
            AddAccountScreen(
                isSigningIn = isSigningIn,
                onClose = onClose,
                onSignIn = { model.signIn(it) },
                onOtherAddress = { setup = AddAccountStart.OtherAddress },
                onGmail = { setup = AddAccountStart.Gmail },
            )
        }
    }
}
