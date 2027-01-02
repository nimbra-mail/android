package com.riangle.nimbra.features.settings

import androidx.annotation.StringRes
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AvatarSourceId
import com.riangle.nimbra.core.MarkReadChoice
import com.riangle.nimbra.core.TextSize
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.engine.OAuthProvider
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.CheckInterval
import com.riangle.nimbra.model.FoldersChoice
import com.riangle.nimbra.model.InboxType
import com.riangle.nimbra.model.SwipeChoice
import com.riangle.nimbra.model.UndoSendDelay
import com.riangle.nimbra.model.SpaceButtonSide
import com.riangle.nimbra.model.ZeroLook
import com.riangle.nimbra.model.isFastmail

// How Settings' choices read (iOS: SettingsChoices.swift's labels, Account+Settings.swift and
// AvatarSourceId+Display.swift).

@get:StringRes
val CheckInterval.label: Int
    get() = when (this) {
        CheckInterval.TenSeconds -> R.string.seconds_10
        CheckInterval.ThirtySeconds -> R.string.seconds_30
        CheckInterval.OneMinute -> R.string.minute_1
        CheckInterval.FiveMinutes -> R.string.minutes_5
    }

@get:StringRes
val UndoSendDelay.label: Int
    get() = when (this) {
        UndoSendDelay.Off -> R.string.setting_off
        UndoSendDelay.Five -> R.string.seconds_5
        UndoSendDelay.Ten -> R.string.seconds_10
        UndoSendDelay.Twenty -> R.string.seconds_20
        UndoSendDelay.Thirty -> R.string.seconds_30
    }

@get:StringRes
val SwipeChoice.label: Int
    get() = when (this) {
        SwipeChoice.None -> R.string.swipe_choice_none
        SwipeChoice.Done -> R.string.swipe_choice_done
        SwipeChoice.Snooze -> R.string.swipe_choice_snooze
        SwipeChoice.Trash -> R.string.swipe_choice_trash
        SwipeChoice.Read -> R.string.swipe_choice_read
        SwipeChoice.Star -> R.string.swipe_choice_star
    }

@get:StringRes
val InboxType.label: Int
    get() = when (this) {
        InboxType.Standard -> R.string.inbox_type_default
        InboxType.StarredFirst -> R.string.inbox_type_starred_first
    }

@get:StringRes
val SpaceButtonSide.label: Int
    get() = when (this) {
        SpaceButtonSide.Left -> R.string.spaces_button_left
        SpaceButtonSide.Right -> R.string.spaces_button_right
    }

@get:StringRes
val ZeroLook.label: Int
    get() = when (this) {
        ZeroLook.SunAndMoon -> R.string.inbox_zero_sun_and_moon
        ZeroLook.Classic -> R.string.inbox_zero_classic
    }

@get:StringRes
val FoldersChoice.label: Int
    get() = when (this) {
        FoldersChoice.Inbox -> R.string.folders_choice_inbox
        FoldersChoice.AllFolders -> R.string.folders_choice_all
    }

/** The choices in Mark as read's menu, in the Mac's order. */
val markReadChoices = listOf(MarkReadChoice.OPEN, MarkReadChoice.DELAY, MarkReadChoice.NEVER)

@get:StringRes
val MarkReadChoice.label: Int
    get() = when (this) {
        MarkReadChoice.OPEN -> R.string.mark_read_open
        MarkReadChoice.DELAY -> R.string.mark_read_delay
        MarkReadChoice.NEVER -> R.string.mark_read_never
    }

/** The sizes in Mail text size's menu. */
val textSizes = listOf(TextSize.SMALL, TextSize.DEFAULT, TextSize.LARGE, TextSize.EXTRA_LARGE)

@get:StringRes
val TextSize.label: Int
    get() = when (this) {
        TextSize.SMALL -> R.string.text_size_small
        TextSize.DEFAULT -> R.string.text_size_default
        TextSize.LARGE -> R.string.text_size_large
        TextSize.EXTRA_LARGE -> R.string.text_size_extra_large
    }

@get:StringRes
val Appearance.label: Int
    get() = when (this) {
        Appearance.System -> R.string.appearance_system
        Appearance.Light -> R.string.appearance_light
        Appearance.Dark -> R.string.appearance_dark
    }

/**
 * Who signs it in again: Google or Microsoft (an account with its own servers takes its
 * password again in its setup instead, and a JMAP account a new API token).
 */
val Account.provider: OAuthProvider?
    get() = when (kind) {
        AccountKind.GMAIL -> OAuthProvider.Google
        AccountKind.MICROSOFT -> OAuthProvider.Microsoft
        AccountKind.IMAP, AccountKind.JMAP -> null
    }

/** What the account is, after its address ("luan@riangle.com · Gmail"). */
@get:StringRes
val Account.providerLabel: Int
    get() = when {
        isFastmail -> R.string.provider_fastmail
        else -> when (kind) {
            AccountKind.GMAIL -> R.string.provider_gmail
            AccountKind.MICROSOFT -> R.string.provider_microsoft
            AccountKind.IMAP -> R.string.provider_imap
            AccountKind.JMAP -> R.string.provider_jmap
        }
    }

/** A source of senders' pictures, in the Mac's words: what it shows and who learns what from it. */
@get:StringRes
val AvatarSourceId.title: Int
    get() = when (this) {
        AvatarSourceId.APPLE -> R.string.source_contacts
        AvatarSourceId.BUSINESS -> R.string.source_business
        AvatarSourceId.GRAVATAR -> R.string.source_gravatar
        AvatarSourceId.WEBSITE -> R.string.source_website
        AvatarSourceId.GOOGLE -> R.string.source_google
    }

@get:StringRes
val AvatarSourceId.detail: Int
    get() = when (this) {
        AvatarSourceId.APPLE -> R.string.source_contacts_detail
        AvatarSourceId.BUSINESS -> R.string.source_business_detail
        AvatarSourceId.GRAVATAR -> R.string.source_gravatar_detail
        AvatarSourceId.WEBSITE -> R.string.source_website_detail
        AvatarSourceId.GOOGLE -> R.string.source_google_detail
    }

val AvatarSourceId.icon: NimbraIcon
    get() = when (this) {
        AvatarSourceId.APPLE -> NimbraIcon.Users
        AvatarSourceId.BUSINESS -> NimbraIcon.Mail
        AvatarSourceId.GRAVATAR -> NimbraIcon.User
        AvatarSourceId.WEBSITE -> NimbraIcon.Link
        AvatarSourceId.GOOGLE -> NimbraIcon.Search
    }

/** A signature's name, or "Untitled" for one without. */
@androidx.compose.runtime.Composable
fun com.riangle.nimbra.core.SignatureInfo.displayName(): String =
    name.trim().ifEmpty { androidx.compose.ui.res.stringResource(R.string.untitled) }
