package com.riangle.nimbra.features.thread

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SheetTitle
import com.riangle.nimbra.model.CalendarInvite
import kotlinx.coroutines.launch

/**
 * Add to Calendar (iOS: `AddToCalendarSheet`, the system's new event sheet): the invitation's
 * event as it will be added, its title, when, where, its link and notes, then Add to Calendar,
 * which hands it to the calendar app's new event to pick the calendar and save it. Nothing in
 * it is fetched or opened from here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToCalendarSheet(invite: CalendarInvite, add: () -> Unit, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: (then: () -> Unit) -> Unit = { then -> scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss(); then() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetTitle(stringResource(R.string.add_to_calendar))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GroupCard {
                    Text(
                        invite.title.ifEmpty { stringResource(R.string.untitled) },
                        style = NimbraTextStyle.Headline.style,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                    EventRow(NimbraIcon.Calendar, divider = true) {
                        Text(eventTime(context, invite), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                        if (invite.isAllDay) {
                            Text(stringResource(R.string.event_all_day), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary)
                        }
                    }
                    invite.location?.let { location ->
                        EventRow(NimbraIcon.House, divider = true) {
                            Text(location, style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                        }
                    }
                    invite.url?.let { url ->
                        EventRow(NimbraIcon.Link, divider = true) {
                            Text(url, style = NimbraTextStyle.Subhead.style, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    invite.notes?.let { notes ->
                        EventRow(NimbraIcon.Info, divider = true) {
                            Text(notes, style = NimbraTextStyle.Subhead.style, color = colors.textSecondary, maxLines = 12, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            PrimaryButton(stringResource(R.string.add_to_calendar), { close(add) }, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp))
        }
    }
}

/** A line of the event: its glyph, then what it says, read as one. */
@Composable
private fun EventRow(icon: NimbraIcon, divider: Boolean, content: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    if (divider) HorizontalDivider(color = colors.borderSubtle)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, tint = colors.textSecondary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

/** When it is, in the phone's words: its days for an event of whole days, else its times too. */
private fun eventTime(context: Context, invite: CalendarInvite): String {
    val days = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_YEAR
    val flags = if (invite.isAllDay) days else days or DateUtils.FORMAT_SHOW_TIME
    return DateUtils.formatDateRange(context, invite.startMs, invite.endMs, flags)
}
