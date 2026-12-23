package com.riangle.nimbra.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.addAlwaysBcc
import com.riangle.nimbra.model.removeAlwaysBcc

/** The row that opens Always Bcc: how many addresses get a copy of what the account sends (iOS: AlwaysBccRow). */
@Composable
internal fun AlwaysBccRow(account: Account, open: (SettingsPage) -> Unit) {
    val count = account.alwaysBcc.size
    ListRow(stringResource(R.string.always_bcc), icon = NimbraIcon.Mail, divider = false, onClick = { open(SettingsPage.AlwaysBcc(account.id)) }) {
        ListRowValue(if (count == 0) stringResource(R.string.setting_off) else pluralStringResource(R.plurals.address_count, count, count))
        ListRowChevron()
    }
}

/**
 * Settings › an account › Always Bcc (iOS: AlwaysBccView): the addresses that get a copy of
 * everything the account sends. Composing shows them in Bcc, where one can be removed for that
 * message.
 */
@Composable
fun AlwaysBccScreen(model: AppModel, state: AppState, accountId: String, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    SettingsScreen(stringResource(R.string.always_bcc), SheetLeading.Back, onBack) {
        AddressListEditor(
            addresses = account.alwaysBcc,
            placeholder = stringResource(R.string.always_bcc_placeholder),
            footnote = stringResource(R.string.always_bcc_footnote),
            removeName = stringResource(R.string.remove_address),
            add = { model.addAlwaysBcc(it, accountId) },
            remove = { model.removeAlwaysBcc(it, accountId) },
        )
    }
}
