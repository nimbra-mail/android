package com.riangle.nimbra.features.inbox

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.ListingKey

/** Mark all as read, in a list's More: an inbox category's names it, as only its mail is marked. */
@Composable
fun markAllReadText(key: ListingKey?): String =
    key?.let { InboxSplit.of(it.mailbox) }?.let { stringResource(R.string.mark_category_as_read, stringResource(it.title)) }
        ?: stringResource(R.string.mark_all_as_read)

/** The whole Inbox (null) or a category's name, as the Mac has it. */
@get:StringRes
val InboxSplit?.title: Int
    get() = when (this) {
        null -> R.string.inbox
        InboxSplit.IMPORTANT -> R.string.mailbox_important
        InboxSplit.PRIMARY -> R.string.category_people
        InboxSplit.UPDATES -> R.string.category_notifications
        InboxSplit.PROMOTIONS -> R.string.category_newsletters
        InboxSplit.OTHER -> R.string.category_other
    }
