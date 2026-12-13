package com.riangle.nimbra.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riangle.nimbra.app.duo.DuoSplitView
import com.riangle.nimbra.app.keyboard.LocalMailKeys
import com.riangle.nimbra.app.keyboard.mailKeys
import com.riangle.nimbra.app.regular.RegularSplitView
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.mailIsInFront

/**
 * The signed-in app, laid out for the [window]'s width ([AppLayout]; iOS: AdaptiveRoot): the
 * tabs on a phone, the list and the thread on a foldable's open screen, and the sidebar, list
 * and thread on a tablet. The hardware keyboard's shortcuts reach all of them.
 */
@Composable
fun AdaptiveRoot(model: AppModel, state: AppState, window: WindowShape) {
    val keys = LocalMailKeys.current
    val keyboard = if (keys != null) Modifier.mailKeys(model, keys, state.mailIsInFront(isSearching = false)) else Modifier
    Box(Modifier.fillMaxSize().then(keyboard)) {
        when (window.layout) {
            AppLayout.Compact -> MainTabs(model, state)
            // The list and the thread side by side, the tabs under the list.
            AppLayout.Duo -> DuoSplitView(model, state, window)
            AppLayout.Regular -> RegularSplitView(model, state, window, onSettings = { model.openSettings() })
        }
    }
}
