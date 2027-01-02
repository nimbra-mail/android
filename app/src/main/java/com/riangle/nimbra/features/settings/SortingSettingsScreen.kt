package com.riangle.nimbra.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.blockedCount
import com.riangle.nimbra.model.filterCount

/** 08 · Settings · Filters and blocking: what keeps mail out of the inbox. */
@Composable
fun SortingSettingsScreen(state: AppState, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    SettingsScreen(stringResource(R.string.settings_sorting), SheetLeading.Back, onBack) {
        GroupCard {
            ListRow(stringResource(R.string.filters_title), icon = NimbraIcon.Sort, divider = false, onClick = { open(SettingsPage.Filters) }) {
                if (state.filterCount > 0) ListRowValue("%,d".format(state.filterCount))
                ListRowChevron()
            }
            ListRow(stringResource(R.string.blocked_senders), icon = NimbraIcon.Ban, onClick = { open(SettingsPage.BlockedSenders) }) {
                if (state.blockedCount > 0) ListRowValue("%,d".format(state.blockedCount))
                ListRowChevron()
            }
        }
    }
}
