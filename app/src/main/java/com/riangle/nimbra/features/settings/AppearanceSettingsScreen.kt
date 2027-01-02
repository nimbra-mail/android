package com.riangle.nimbra.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import com.riangle.nimbra.features.inboxzero.InboxZeroPicture
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.SpaceButtonSide
import com.riangle.nimbra.model.ZeroLook
import com.riangle.nimbra.model.avatarSources
import com.riangle.nimbra.model.barHasAccounts
import com.riangle.nimbra.model.isSelected
import com.riangle.nimbra.model.setAppearance
import com.riangle.nimbra.model.setPreference
import com.riangle.nimbra.model.setSpaceButtonSide
import com.riangle.nimbra.model.setThemeColors
import com.riangle.nimbra.model.setZeroLook
import com.riangle.nimbra.model.standardPreferences

/**
 * 08 · Settings · Appearance (iOS: AppearanceSettingsView): the theme (the phone's, light or
 * dark, for the whole app) and its colors, what Inbox zero shows (the sun and the moon, or
 * Classic), and the layout: the size of mail text, the side of the bar's round button and
 * senders' pictures. How lists and mail read is Lists and swipes' and Reading's.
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
            // The phone's bar has the button: with Spaces, or accounts to choose from.
            if (state.barHasAccounts) {
                MenuRow(
                    stringResource(R.string.spaces_button_side),
                    selection = state.spaceButtonSide,
                    options = SpaceButtonSide.entries.map { it to stringResource(it.label) },
                    onSelect = { model.setSpaceButtonSide(it) },
                    icon = NimbraIcon.Layers,
                )
            }
            val sources = state.settings.avatarSources
            ListRow(stringResource(R.string.profile_pictures), icon = NimbraIcon.User, onClick = { open(SettingsPage.ProfilePictures) }) {
                if (sources.isNotEmpty()) ListRowValue(stringResource(if (sources.any { it.enabled }) R.string.setting_on else R.string.setting_off))
                ListRowChevron()
            }
        }
        // The size applies to the text of emails only: the rest of the app follows the phone's font size.
        GroupFootnote(stringResource(R.string.text_size_footnote))
    }
}
