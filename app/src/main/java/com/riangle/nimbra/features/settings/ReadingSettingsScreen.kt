package com.riangle.nimbra.features.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.markRead
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.standardPreferences

/**
 * 08 · Settings · Reading (iOS: ReadingSettingsView): the images in mail, how a message and its
 * conversation are shown, and when it counts as read.
 */
@Composable
fun ReadingSettingsScreen(model: AppModel, state: AppState, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    SettingsScreen(stringResource(R.string.settings_reading), SheetLeading.Back, onBack) {
        GroupCard {
            ToggleRow(
                stringResource(R.string.load_remote_images), preferences.loadImages,
                { on -> model.setPreference { it.copy(loadImages = on) } }, icon = NimbraIcon.Image, divider = false,
            )
            ListRow(stringResource(R.string.always_load_images_from), icon = NimbraIcon.Users, onClick = { open(SettingsPage.ImagesFrom) }) {
                if (preferences.imagesFrom.isNotEmpty()) ListRowValue("%,d".format(preferences.imagesFrom.size))
                ListRowChevron()
            }
            ToggleRow(
                stringResource(R.string.show_images_in_reader_mode), preferences.readerImages,
                { on -> model.setPreference { it.copy(readerImages = on) } }, icon = NimbraIcon.News,
            )
            ToggleRow(
                stringResource(R.string.show_original_formatting), preferences.originalView,
                { on -> model.setPreference { it.copy(originalView = on) } }, icon = NimbraIcon.Brush,
            )
        }
        GroupFootnote(stringResource(R.string.reading_footnote))
        GroupCard {
            ToggleRow(
                stringResource(R.string.darken_emails), preferences.darkEmails,
                { on -> model.setPreference { it.copy(darkEmails = on) } }, icon = NimbraIcon.Moon, divider = false,
            )
            MenuRow(
                stringResource(R.string.show_attachments),
                selection = preferences.attachmentsAbove,
                options = listOf(false to stringResource(R.string.attachments_below), true to stringResource(R.string.attachments_above)),
                onSelect = { above -> model.setPreference { it.copy(attachmentsAbove = above) } },
                icon = NimbraIcon.Clip,
            )
            ToggleRow(
                stringResource(R.string.newest_message_first), preferences.newestFirst,
                { on -> model.setPreference { it.copy(newestFirst = on) } }, icon = NimbraIcon.Sort,
            )
            MenuRow(
                stringResource(R.string.mark_as_read_setting),
                selection = preferences.markRead,
                options = markReadChoices.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(markRead = choice) } },
                icon = NimbraIcon.Eye,
            )
        }
    }
}
