package com.riangle.nimbra.features.spaces

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SpaceGlyph
import com.riangle.nimbra.design.SpaceWash
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.design.spaceInk
import com.riangle.nimbra.features.mailboxes.AccountLines
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.accountsToMove
import com.riangle.nimbra.model.createSpace
import com.riangle.nimbra.model.freeSpaceColor
import com.riangle.nimbra.model.palette
import com.riangle.nimbra.model.space
import com.riangle.nimbra.model.spaceNameChars
import com.riangle.nimbra.model.spaceNameCut
import com.riangle.nimbra.model.spaceOf
import com.riangle.nimbra.model.updateSpace
import kotlinx.coroutines.launch

/**
 * New Space and Edit Space (18 · Spaces · New Space): how it will look in the bar, the name (one line, cut at the engine's
 * longest, Create or Save off while it is blank; a new one starts blank), its icon (the
 * letter to start), its colour (a new one starts on the first colour no Space wears), and the
 * accounts to move here, each with its Space's name: every account for a new Space, those in
 * other Spaces for one being edited, [moves] checked to start. [spaceId] null makes one; [switches] shows it once made.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpaceSheet(model: AppModel, state: AppState, spaceId: String?, switches: Boolean, moves: List<String> = emptyList(), onDone: () -> Unit) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val editing = spaceId?.let { state.space(it) }
    val palette = model.palette()
    val limit = model.spaceNameChars()
    val firstName = stringResource(R.string.spaces_first_name)
    // A new one starts blank, from "+" and Settings alike, as on iOS.
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(editing?.icon) }
    var color by rememberSaveable { mutableStateOf(if (editing != null) editing.color else state.freeSpaceColor(palette.map { it.hex })) }
    var moving by rememberSaveable { mutableStateOf(moves) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val accounts = state.accountsToMove(spaceId)
    val blank = name.isBlank()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onDone() } }
    val save: () -> Unit = save@{
        if (blank) return@save
        val typed = name.trim()
        if (spaceId == null) {
            model.createSpace(firstName, typed, icon, color, moving, switches)
        } else {
            model.updateSpace(spaceId, typed, icon, color, moving)
        }
        close()
    }

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(NimbraIcon.X, stringResource(R.string.cancel), close)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        NavTitle(stringResource(if (spaceId == null) R.string.spaces_new_title else R.string.spaces_edit_title))
                    }
                    GlassIconButton(
                        NimbraIcon.Check,
                        stringResource(if (spaceId == null) R.string.spaces_create else R.string.spaces_save),
                        save,
                        Modifier.alpha(if (blank) 0.4f else 1f).semantics { if (blank) disabled() },
                    )
                }
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpacePreview(icon, name, color, Modifier.padding(top = 12.dp, bottom = 12.dp).align(Alignment.CenterHorizontally))
                    GroupCard {
                        FieldRow(
                            label = stringResource(R.string.spaces_name_placeholder),
                            value = name,
                            // One line, no longer than the engine keeps.
                            onValueChange = { typed -> name = spaceNameCut(typed, limit) },
                            divider = false,
                            fieldModifier = Modifier.focusRequester(focus),
                            placeholder = stringResource(R.string.spaces_name_placeholder),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { save() }),
                        )
                    }
                    SectionHeader(stringResource(R.string.spaces_icon), Modifier.padding(start = 4.dp, top = 10.dp))
                    GroupCard {
                        SpaceIconGrid(
                            selection = icon,
                            name = name,
                            tint = spaceColor(color),
                            onPick = { icon = it },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    SectionHeader(stringResource(R.string.spaces_color), Modifier.padding(start = 4.dp, top = 10.dp))
                    GroupCard {
                        SpaceColorRow(palette, color, { color = it }, Modifier.padding(horizontal = 12.dp, vertical = 12.dp))
                    }
                    if (accounts.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.spaces_accounts), Modifier.padding(start = 4.dp, top = 10.dp))
                        GroupCard {
                            accounts.forEachIndexed { index, account ->
                                MovingRow(
                                    account = account,
                                    // Its Space now; before there are Spaces, the first one's name it will have.
                                    from = state.spaceOf(account.id)?.name ?: firstName,
                                    isChecked = account.id in moving,
                                    divider = index > 0,
                                ) {
                                    moving = if (account.id in moving) moving - account.id else moving + account.id
                                }
                            }
                        }
                        GroupFootnote(stringResource(R.string.spaces_accounts_note))
                    }
                }
            }
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), color = colors.textFaint)
        }
    }
}

/**
 * The Space as the bar shows it, while its name, icon and colour are picked: "Name" until it has
 * one. Nothing for TalkBack, which reads the choices themselves.
 */
@Composable
internal fun SpacePreview(icon: String?, name: String, color: String?, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val tint by animateColorAsState(spaceColor(color), label = "preview")
    val inset = SpacesBarMeasures.inset * 2
    Row(
        modifier
            .clearAndSetSemantics { }
            .widthIn(max = SpacesBarMeasures.named.dp)
            .height((SpacesBarMeasures.height - inset).dp)
            .background(tint.copy(alpha = SpaceWash), CircleShape)
            .padding(start = SpacesBarMeasures.itemStart.dp, end = SpacesBarMeasures.itemEnd.dp),
        horizontalArrangement = Arrangement.spacedBy(SpacesBarMeasures.glyphGap.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.widthIn(min = SpacesBarMeasures.glyph.dp), contentAlignment = Alignment.Center) {
            SpaceGlyph(icon, name, spaceInk(tint, colors.surfaceRaised, colors.isDark), SpacesBarMeasures.glyph.dp)
        }
        Text(
            name.ifBlank { stringResource(R.string.spaces_name_placeholder) },
            style = NimbraTextStyle.SubheadMedium.style,
            color = if (name.isBlank()) colors.textTertiary else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** An account the sheet can move here: its avatar, name and address, its Space, and a check when picked. */
@Composable
private fun MovingRow(account: Account, from: String, isChecked: Boolean, divider: Boolean, onToggle: () -> Unit) {
    val colors = NimbraTheme.colors
    Column {
        if (divider) HorizontalDivider(color = colors.borderSubtle)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .semantics(mergeDescendants = true) { toggleableState = ToggleableState(isChecked) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(account, size = 28.dp)
            AccountLines(account, Modifier.weight(1f))
            Text(from, style = NimbraTextStyle.Subhead.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                if (isChecked) Icon(NimbraIcon.Check, size = 18.dp, tint = colors.accent)
            }
        }
    }
}
