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
import com.riangle.nimbra.model.loadNotificationSettings
import com.riangle.nimbra.model.notifies
import com.riangle.nimbra.model.setNotifies
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.standardPreferences

/**
 * 08 · Settings · Notifications (iOS: NotificationSettingsView): whether new mail notifies,
 * with a sound, the badge, and which accounts notify. What is notified is Notifications' own
 * work; this page keeps the switches (the engine's preferences, and each account's).
 */
@Composable
fun NotificationSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    LaunchedEffect(Unit) { model.loadNotificationSettings() }
    SettingsScreen(stringResource(R.string.notifications), SheetLeading.Back, onBack) {
        GroupCard {
            ToggleRow(
                stringResource(R.string.notify_new_mail), preferences.notifications,
                { on -> model.setPreference { it.copy(notifications = on) } },
                icon = NimbraIcon.Bell, divider = false,
            )
            ToggleRow(
                stringResource(R.string.play_a_sound), preferences.notificationSound,
                { on -> model.setPreference { it.copy(notificationSound = on) } },
                icon = NimbraIcon.Bell, enabled = preferences.notifications,
            )
            ToggleRow(
                stringResource(R.string.badge_app_icon), preferences.badge,
                { on -> model.setPreference { it.copy(badge = on) } },
                icon = NimbraIcon.Inbox,
            )
        }
        GroupFootnote(stringResource(R.string.notifications_footnote))

        SettingsHeader(stringResource(R.string.from_header))
        GroupCard {
            state.accounts.forEachIndexed { index, account ->
                ToggleRow(
                    account.displayName, state.notifies(account.id),
                    { on -> model.setNotifies(on, account.id) },
                    icon = NimbraIcon.Mail, divider = index > 0, enabled = preferences.notifications,
                )
            }
        }
        GroupFootnote(stringResource(R.string.notification_actions_footnote))
    }
}
