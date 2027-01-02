package com.riangle.nimbra.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.background.NotificationButton
import com.riangle.nimbra.background.NotificationSound
import com.riangle.nimbra.background.NotificationSoundPreview
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.CheckInterval
import com.riangle.nimbra.model.FoldersChoice
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.loadNotificationSettings
import com.riangle.nimbra.model.notifies
import com.riangle.nimbra.model.setNotificationButton
import com.riangle.nimbra.model.setNotificationSound
import com.riangle.nimbra.model.setNotifies
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.standardPreferences
import kotlin.time.Duration.Companion.seconds

/**
 * 08 · Settings · Notifications (iOS: NotificationSettingsView): how often mail is checked, whether new mail notifies,
 * about which folders (the Mac's Notify about), with a sound and which one, the badge, which accounts notify, and the buttons a notification shows (the
 * Mac's Notification buttons). What is notified is Notifications' own work; this page keeps
 * the switches (the engine's preferences, each account's, and the buttons, kept on the device).
 */
@Composable
fun NotificationSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    LaunchedEffect(Unit) { model.loadNotificationSettings() }
    SettingsScreen(stringResource(R.string.notifications), SheetLeading.Back, onBack) {
        GroupCard {
            MenuRow(
                stringResource(R.string.check_for_mail),
                selection = CheckInterval.of(preferences.checkEverySeconds),
                options = CheckInterval.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(checkEverySeconds = choice.seconds) } },
                icon = NimbraIcon.Reload,
                divider = false,
            )
        }
        GroupFootnote(stringResource(R.string.check_for_mail_footnote))
        GroupCard {
            ToggleRow(
                stringResource(R.string.notify_new_mail), preferences.notifications,
                { on -> model.setPreference { it.copy(notifications = on) } },
                icon = NimbraIcon.Bell, divider = false,
            )
            // The Mac's Notify about: mail a filter files away is in a folder, not the inbox.
            MenuRow(
                stringResource(R.string.notify_about),
                selection = FoldersChoice.of(preferences.notifyAllFolders),
                options = FoldersChoice.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(notifyAllFolders = choice.allFolders) } },
                icon = NimbraIcon.Folder, enabled = preferences.notifications,
            )
            ToggleRow(
                stringResource(R.string.play_a_sound), preferences.notificationSound,
                { on -> model.setPreference { it.copy(notificationSound = on) } },
                icon = NimbraIcon.Bell, enabled = preferences.notifications,
            )
            if (preferences.notifications && preferences.notificationSound) {
                val context = LocalContext.current
                MenuRow(
                    stringResource(R.string.notification_sound),
                    selection = state.notifications.sound,
                    options = NotificationSound.entries.map { it to stringResource(it.label) },
                    onSelect = { sound ->
                        NotificationSoundPreview.play(context, sound)
                        model.setNotificationSound(sound)
                    },
                    icon = NimbraIcon.Bell,
                )
            }
            ToggleRow(
                stringResource(R.string.badge_app_icon), preferences.badge,
                { on -> model.setPreference { it.copy(badge = on) } },
                icon = NimbraIcon.Inbox,
            )
            // What the number counts: mail a filter files away is in a folder, not the inbox.
            MenuRow(
                stringResource(R.string.badge_counts),
                selection = FoldersChoice.of(preferences.badgeAllFolders),
                options = FoldersChoice.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(badgeAllFolders = choice.allFolders) } },
                icon = NimbraIcon.Folder,
                enabled = preferences.badge,
            )
        }
        // What notifies, as Notify about says, and what the badge counts.
        GroupFootnote(
            stringResource(
                when {
                    preferences.notifyAllFolders && preferences.badgeAllFolders -> R.string.notifications_all_folders_badge_footnote
                    preferences.notifyAllFolders -> R.string.notifications_all_folders_footnote
                    preferences.badgeAllFolders -> R.string.notifications_badge_all_folders_footnote
                    else -> R.string.notifications_footnote
                },
            ),
        )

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

        SettingsHeader(stringResource(R.string.notification_buttons_header))
        GroupCard {
            NotificationButton.entries.forEachIndexed { index, button ->
                ToggleRow(
                    stringResource(button.title), button in state.notifications.buttons,
                    { on -> model.setNotificationButton(button, on) },
                    icon = button.icon, divider = index > 0, enabled = preferences.notifications,
                )
            }
        }
        GroupFootnote(stringResource(R.string.notification_actions_footnote))
    }
}
