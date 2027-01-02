package com.riangle.nimbra.features.settings

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.color
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.UndoSendDelay
import com.riangle.nimbra.model.blockedCount
import com.riangle.nimbra.model.filterCount
import com.riangle.nimbra.model.needsSignIn
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.standardPreferences
import kotlin.time.Duration.Companion.seconds

/**
 * 08 · Settings (iOS: SettingsView): one row to the accounts and their Spaces, signing in again
 * where one is signed out, then a page for each subject.
 */
@Composable
fun SettingsView(state: AppState, open: (SettingsPage) -> Unit, signIn: (Account) -> Unit, close: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    // The largest text needs the width for the row's name.
    val showsValues = LocalDensity.current.fontScale <= LargeText

    @Composable
    fun page(page: SettingsPage, title: Int, icon: NimbraIcon, value: String? = null, divider: Boolean = true) =
        ListRow(stringResource(title), icon = icon, divider = divider, onClick = { open(page) }) {
            if (value != null && showsValues) ListRowValue(value)
            ListRowChevron()
        }

    SettingsScreen(stringResource(R.string.settings), SheetLeading.Back, close) {
        AccountsGroup(state, open, signIn)
        GroupCard(Modifier.padding(top = 4.dp)) {
            val notifies = stringResource(if (preferences.notifications) R.string.setting_on else R.string.setting_off)
            page(SettingsPage.Notifications, R.string.notifications, NimbraIcon.Bell, notifies, divider = false)
            page(SettingsPage.Appearance, R.string.appearance, NimbraIcon.Palette, stringResource(state.appearance.label))
            page(SettingsPage.Lists, R.string.settings_lists, NimbraIcon.List)
            page(SettingsPage.Reading, R.string.settings_reading, NimbraIcon.BookOpen)
            page(SettingsPage.Composing, R.string.settings_composing, NimbraIcon.Pen, undoSend(preferences.undoSendSeconds))
            val sorting = state.filterCount + state.blockedCount
            page(SettingsPage.Sorting, R.string.settings_sorting, NimbraIcon.Ban, if (sorting > 0) "%,d".format(sorting) else null)
            page(SettingsPage.Privacy, R.string.privacy_and_security, NimbraIcon.Lock)
            page(SettingsPage.About, R.string.settings_backup_and_about, NimbraIcon.Info, BuildConfig.VERSION_NAME)
        }
    }
}

/** How long a sent message can be taken back ("Undo: 10s"); null while that is off. */
@Composable
private fun undoSend(seconds: UInt): String? {
    val delay = UndoSendDelay.of(seconds)
    if (delay == UndoSendDelay.Off) return null
    val locale = LocalConfiguration.current.locales[0]
    // Kept as 6 seconds, offered as 5 (UndoSendDelay.label).
    val shown = if (delay == UndoSendDelay.Five) 5 else delay.seconds.toInt()
    val time = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.NARROW).format(Measure(shown, MeasureUnit.SECOND))
    return stringResource(R.string.settings_undo_value, time)
}

/** The pictures the accounts' row shows. */
private const val FIRST_FEW = 3

/** The accounts: one row to all of them and their Spaces, then the ones signed out, to sign in again from here. */
@Composable
private fun AccountsGroup(state: AppState, open: (SettingsPage) -> Unit, signIn: (Account) -> Unit) {
    val colors = NimbraTheme.colors
    val accounts = state.allAccounts
    GroupCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open(SettingsPage.Accounts) }
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp), modifier = Modifier.clearAndSetSemantics { }) {
                accounts.take(FIRST_FEW).forEachIndexed { index, account ->
                    // Each over the next, a ring of the card between them.
                    AccountAvatar(account, Modifier.zIndex(-index.toFloat()).background(colors.surfaceRaised, CircleShape).background(colors.surfaceHover, CircleShape).padding(2.dp), size = 28.dp)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(accountsTitle(state), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                accountsSummary(state)?.let { Text(it, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary) }
            }
            ListRowChevron()
        }
        for (account in accounts.filter(state::needsSignIn)) {
            key(account.id) {
                RowDivider()
                Box(Modifier.background(colors.accentAmber.copy(alpha = AmberWash))) {
                    SettingsAccountRow(account, isSigningIn = state.isSigningIn, signIn = { signIn(account) }) { open(SettingsPage.Account(account.id)) }
                }
            }
        }
    }
}

/** The address of the only account, or how many there are, and how many Spaces. */
@Composable
private fun accountsSummary(state: AppState): String? {
    val accounts = state.allAccounts
    val spaces = state.spaces.size
    if (spaces == 0 && accounts.size < 2) return accounts.firstOrNull()?.email
    val count = pluralStringResource(R.plurals.settings_spaces_count, accounts.size, accounts.size)
    return if (spaces == 0) count else count + " · " + pluralStringResource(R.plurals.settings_spaces_total, spaces, spaces)
}
