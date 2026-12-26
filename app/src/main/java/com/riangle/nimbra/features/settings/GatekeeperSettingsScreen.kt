package com.riangle.nimbra.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.setGatekeeper
import com.riangle.nimbra.model.showGatekeeperSettings

/**
 * Settings › Privacy & Security › Gatekeeper (iOS: GatekeeperSettingsView): a switch for each
 * account, off until turned on, what it does, and that every device has its own.
 */
@Composable
fun GatekeeperSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    LaunchedEffect(Unit) { model.showGatekeeperSettings() }
    SettingsScreen(stringResource(R.string.gatekeeper), SheetLeading.Back, onBack) {
        GroupCard {
            state.accounts.forEachIndexed { index, account ->
                ToggleRow(
                    account.displayName, state.gatekeeperOn[account.id] == true,
                    { on -> model.setGatekeeper(on, account.id) },
                    icon = NimbraIcon.Mail, divider = index > 0, enabled = account.id in state.gatekeeperOn,
                )
            }
        }
        GroupFootnote(stringResource(R.string.gatekeeper_what))
        GroupFootnote(stringResource(R.string.gatekeeper_each_device))
    }
}
