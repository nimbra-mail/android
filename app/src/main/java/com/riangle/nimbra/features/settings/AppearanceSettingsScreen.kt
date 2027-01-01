package com.riangle.nimbra.features.settings

import com.riangle.nimbra.model.starredSendersOn
import com.riangle.nimbra.model.collapseStarred
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.PictureTile
import com.riangle.nimbra.design.SegmentedControl
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ThemeColors
import com.riangle.nimbra.design.ThemeTile
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.features.inboxzero.InboxZeroPicture
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.setAccountColors
import com.riangle.nimbra.model.setAppearance
import com.riangle.nimbra.model.InboxType
import com.riangle.nimbra.model.setInboxType
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.ZeroLook
import com.riangle.nimbra.model.setZeroLook
import com.riangle.nimbra.model.setThemeColors
import com.riangle.nimbra.model.standardPreferences

/**
 * 08 · Settings · Appearance (iOS: AppearanceSettingsView): the theme (the phone's, light or
 * dark, for the whole app) and its colors, what Inbox zero shows (the sun and the moon, or
 * Classic), the layout (the size of mail text, the order of a conversation, the subject's
 * line in a list, account colors, senders' pictures), everything about the star (Inbox type,
 * starred senders) and how mail is shown: its original formatting, dark emails, remote
 * images, and when a thread counts as read.
 */
@Composable
fun AppearanceSettingsScreen(model: AppModel, state: AppState, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    SettingsScreen(stringResource(R.string.appearance), SheetLeading.Back, onBack) {
        SettingsHeader(stringResource(R.string.theme_header))
        SegmentedControl(
            options = Appearance.entries.map { it to stringResource(it.label) },
            selection = state.appearance,
            onSelect = { model.setAppearance(it) },
        )
        GroupFootnote(stringResource(R.string.theme_footnote))

        SettingsHeader(stringResource(R.string.colors_header))
        // The sides each tile shows: both while Theme follows the phone.
        val sides = when (state.appearance) {
            Appearance.System -> listOf(false, true)
            Appearance.Light -> listOf(false)
            Appearance.Dark -> listOf(true)
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (row in ThemeColors.entries.chunked(3)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (theme in row) {
                        ThemeTile(theme, sides, isSelected = theme == state.themeColors, onClick = { model.setThemeColors(theme) }, modifier = Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        GroupFootnote(stringResource(R.string.colors_footnote))

        SettingsHeader(stringResource(R.string.inbox_zero_header))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (look in ZeroLook.entries) {
                PictureTile(stringResource(look.label), isSelected = look == state.zeroLook, onClick = { model.setZeroLook(look) }, modifier = Modifier.weight(1f)) {
                    InboxZeroPicture(look, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        SettingsHeader(stringResource(R.string.layout_header))
        GroupCard {
            MenuRow(
                stringResource(R.string.mail_text_size),
                selection = preferences.textSize,
                options = textSizes.map { it to stringResource(it.label) },
                onSelect = { size -> model.setPreference { it.copy(textSize = size) } },
                icon = NimbraIcon.Type,
                divider = false,
            )
            ToggleRow(
                stringResource(R.string.group_conversations), preferences.conversations,
                { on -> model.setPreference { it.copy(conversations = on) } }, icon = NimbraIcon.Mail,
            )
            ToggleRow(
                stringResource(R.string.group_mail_by_sender), preferences.groupBySender,
                { on -> model.setPreference { it.copy(groupBySender = on) } }, icon = NimbraIcon.Users,
            )
            ToggleRow(
                stringResource(R.string.newest_message_first), preferences.newestFirst,
                { on -> model.setPreference { it.copy(newestFirst = on) } }, icon = NimbraIcon.Sort,
            )
            ToggleRow(
                stringResource(R.string.subject_own_line), preferences.subjectOwnLine,
                { on -> model.setPreference { it.copy(subjectOwnLine = on) } }, icon = NimbraIcon.List,
            )
            // Only a list of several accounts has rows to tell apart.
            if (state.accounts.size > 1) {
                ToggleRow(stringResource(R.string.account_colors), state.accountColors, { model.setAccountColors(it) }, icon = NimbraIcon.Users)
            }
            val sources = state.settings.avatarSources
            ListRow(stringResource(R.string.profile_pictures), icon = NimbraIcon.User, onClick = { open(SettingsPage.ProfilePictures) }) {
                if (sources.isNotEmpty()) ListRowValue(stringResource(if (sources.any { it.enabled }) R.string.setting_on else R.string.setting_off))
                ListRowChevron()
            }
        }
        // The size applies to the text of emails only: the rest of the app follows the phone's font size.
        GroupFootnote(stringResource(R.string.text_size_footnote))
        GroupFootnote(stringResource(R.string.group_conversations_footnote))
        GroupFootnote(stringResource(R.string.group_mail_by_sender_footnote))

        SettingsHeader(stringResource(R.string.star_header))
        GroupCard {
            for (row in StarSettingsRow.shown(starredFirst = state.inboxType == InboxType.StarredFirst, autoStar = state.starredSendersOn)) {
                StarRow(row, model, state, open)
            }
        }
        if (state.inboxType == InboxType.StarredFirst) GroupFootnote(stringResource(R.string.collapse_starred_note))
        GroupFootnote(stringResource(R.string.starred_senders_note))

        SettingsHeader(stringResource(R.string.reading_header))
        GroupCard {
            ToggleRow(
                stringResource(R.string.show_original_formatting), preferences.originalView,
                { on -> model.setPreference { it.copy(originalView = on) } }, icon = NimbraIcon.Brush, divider = false,
            )
            ToggleRow(
                stringResource(R.string.darken_emails), preferences.darkEmails,
                { on -> model.setPreference { it.copy(darkEmails = on) } }, icon = NimbraIcon.Moon,
            )
            ToggleRow(
                stringResource(R.string.load_remote_images), preferences.loadImages,
                { on -> model.setPreference { it.copy(loadImages = on) } }, icon = NimbraIcon.Image,
            )
            ToggleRow(
                stringResource(R.string.show_images_in_reader_mode), preferences.readerImages,
                { on -> model.setPreference { it.copy(readerImages = on) } }, icon = NimbraIcon.News,
            )
            ListRow(stringResource(R.string.always_load_images_from), icon = NimbraIcon.Users, onClick = { open(SettingsPage.ImagesFrom) }) {
                if (preferences.imagesFrom.isNotEmpty()) ListRowValue("%,d".format(preferences.imagesFrom.size))
                ListRowChevron()
            }
            MenuRow(
                stringResource(R.string.show_attachments),
                selection = preferences.attachmentsAbove,
                options = listOf(false to stringResource(R.string.attachments_below), true to stringResource(R.string.attachments_above)),
                onSelect = { above -> model.setPreference { it.copy(attachmentsAbove = above) } },
                icon = NimbraIcon.Clip,
            )
            MenuRow(
                stringResource(R.string.mark_as_read_setting),
                selection = preferences.markRead,
                options = markReadChoices.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(markRead = choice) } },
                icon = NimbraIcon.Eye,
            )
        }
        GroupFootnote(stringResource(R.string.reading_footnote))
    }
}

@Composable
private fun StarRow(row: StarSettingsRow, model: AppModel, state: AppState, open: (SettingsPage) -> Unit) {
    when (row) {
        StarSettingsRow.Type -> MenuRow(
            stringResource(R.string.inbox_type),
            selection = state.inboxType,
            options = InboxType.entries.map { it to stringResource(it.label) },
            onSelect = { model.setInboxType(it) },
            icon = NimbraIcon.Star,
            divider = false,
        )
        StarSettingsRow.Collapse -> ToggleRow(
            stringResource(R.string.collapse_starred), state.collapseStarred,
            { on -> model.setPreference { it.copy(collapseStarred = on) } }, icon = NimbraIcon.Star,
        )
        StarSettingsRow.AutoStar -> ToggleRow(
            stringResource(R.string.auto_star_senders), state.starredSendersOn,
            { on -> model.setPreference { it.copy(starredSendersOn = on) } }, icon = NimbraIcon.Star,
        )
        StarSettingsRow.SenderList -> ListRow(stringResource(R.string.starred_sender_list), icon = NimbraIcon.Users, onClick = { open(SettingsPage.StarredSenders) }) {
            ListRowValue("%,d".format(state.starredSenders.size))
            ListRowChevron()
        }
    }
}
