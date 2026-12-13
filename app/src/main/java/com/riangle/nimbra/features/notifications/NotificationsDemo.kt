package com.riangle.nimbra.features.notifications

import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.NotificationsState
import com.riangle.nimbra.model.Phase
import com.riangle.nimbra.model.allowNotifications
import com.riangle.nimbra.model.loadNotificationSettings
import com.riangle.nimbra.model.withPicture
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Debug builds on the sample mail (`--ez signedIn true`) open these at launch, for screenshots
 * (iOS: `NotificationsDemo.swift`): `--es present notifications-ask` (16 · Ask), and
 * `--es present notify` (the system's prompt if it was never answered, then a new mail
 * notification for the newest thread, through the app's own notifier). `inbox-zero` (07,
 * the sample with an empty inbox) is chosen where the engine is made.
 */
fun AppModel.notificationsDemo(present: String?) {
    if (present != "notifications-ask" && present != "notify") return
    work.launch {
        state.first { it.phase == Phase.SignedIn && it.inboxListing?.isFresh == true }
        delay(600)
        when (present) {
            "notifications-ask" -> _state.update { it.copy(notifications = it.notifications.ask()) }
            "notify" -> {
                loadNotificationSettings()
                if (state.value.notifications.permission != NotificationPermission.Allowed) allowNotifications()
                val row = state.value.inboxListing?.threads?.firstOrNull() ?: return@launch
                val account = row.accountId ?: state.value.accountId ?: return@launch
                upkeep.notifier.post(withPicture(MailNotification.thread(row, account, sound = true)))
            }
        }
    }
}

private fun NotificationsState.ask() = copy(isAsking = true)
