package com.riangle.nimbra.app

import androidx.annotation.StringRes
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraIcon

/** The tab bar's tabs (Snoozed is a mailbox). */
enum class AppTab(@StringRes val title: Int, val icon: NimbraIcon) {
    Inbox(R.string.inbox, NimbraIcon.Inbox),
    Mailboxes(R.string.tab_mailboxes, NimbraIcon.Sidebar),
}
