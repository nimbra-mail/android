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
 * The add-account sheet's pages: the providers (09), and another address's setup (10) on top
 * of them, or on its own from Welcome. [onClose] closes the sheet.
 */
@Composable
fun AddAccountSheet(model: AppModel, start: AddAccountStart, isSigningIn: Boolean, onClose: () -> Unit) {
    if (start == AddAccountStart.OtherAddress) {
        ImapSetupScreen(model, SheetLeading.Close, onLeave = onClose, onDone = onClose)
        return
    }
    var showsSetup by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showsSetup) { showsSetup = false }
    AnimatedContent(
        targetState = showsSetup,
        transitionSpec = {
            if (targetState) {
                slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
            } else {
                slideInHorizontally { -it } togetherWith slideOutHorizontally { it }
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "add account",
    ) { setup ->
        if (setup) {
            ImapSetupScreen(model, SheetLeading.Back, onLeave = { showsSetup = false }, onDone = onClose)
        } else {
            AddAccountScreen(
                isSigningIn = isSigningIn,
                onClose = onClose,
                onSignIn = { model.signIn(it) },
                onOtherAddress = { showsSetup = true },
            )
        }
    }
}
