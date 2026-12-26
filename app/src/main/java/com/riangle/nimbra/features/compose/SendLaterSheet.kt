package com.riangle.nimbra.features.compose

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SendLaterKind
import com.riangle.nimbra.core.SendLaterTime
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.features.snooze.TypedTimeCard
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 13 · Compose · Send later, as a bottom sheet: the engine's times, any day and time, and honest
 * words about when it goes: Nimbra sends it when it next runs at or after that time.
 * (iOS: SendLaterSheet.) Scheduled's Change time is the same sheet, by its own [title]. [schedule] gets when, in ms since 1970.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendLaterSheet(
    subject: String,
    functions: EngineFunctions,
    times: List<SendLaterTime>,
    onDismiss: () -> Unit,
    @StringRes title: Int = R.string.send_later,
    schedule: (Long) -> Unit,
) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var picksDate by remember { mutableStateOf(false) }

    fun pick(atMs: Long) {
        schedule(atMs)
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 4.dp).semantics(mergeDescendants = true) { heading() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(stringResource(title), style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
                Text(
                    subject.ifEmpty { stringResource(R.string.compose_new_message) }.uppercase(),
                    style = NimbraTextStyle.Overline.style,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TypedTimeCard(functions, ::pick)
            GroupCard {
                times.forEachIndexed { index, time ->
                    GroupRow(
                        icon = time.kind.icon,
                        iconColor = colors.accent,
                        title = stringResource(time.kind.title),
                        divider = index > 0,
                        onClick = { pick(time.atMs) },
                    ) {
                        Text(label(time.kind, time.atMs), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
                    }
                }
            }
            GroupCard {
                val shownWord = stringResource(if (picksDate) R.string.shown else R.string.hidden)
                GroupRow(
                    icon = NimbraIcon.Calendar,
                    iconColor = colors.textSecondary,
                    title = stringResource(R.string.pick_date_and_time),
                    divider = false,
                    onClick = { picksDate = !picksDate },
                    modifier = Modifier.semantics { stateDescription = shownWord },
                )
                AnimatedVisibility(picksDate) {
                    Column {
                        HorizontalDivider(color = colors.borderSubtle)
                        DateAndTime(::pick)
                    }
                }
            }
            Text(
                stringResource(R.string.send_later_note),
                style = NimbraTextStyle.Footnote.style,
                color = colors.textTertiary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
        }
    }
}

/** Any day from today, and a time on it (an hour from now at first); only a time still ahead sends. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateAndTime(schedule: (Long) -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val start = remember { Instant.now().plusSeconds(3600).atZone(zone) }
    val today = remember { LocalDate.now(zone) }
    val days = rememberDatePickerState(
        initialSelectedDateMillis = start.toLocalDate().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = !utcDay(utcTimeMillis).isBefore(today)
            override fun isSelectableYear(year: Int) = year >= today.year
        },
    )
    val time = rememberTimePickerState(start.hour, start.minute, DateFormat.is24HourFormat(context))
    val day = days.selectedDateMillis?.let(::utcDay) ?: start.toLocalDate()
    val at = day.atTime(LocalTime.of(time.hour, time.minute)).atZone(zone).toInstant().toEpochMilli()
    val isAhead = at > System.currentTimeMillis()
    Column {
        DatePicker(
            state = days,
            title = null,
            headline = null,
            showModeToggle = false,
            colors = DatePickerDefaults.colors(
                containerColor = colors.surfaceRaised.copy(alpha = 0f),
                weekdayContentColor = colors.textTertiary,
                navigationContentColor = colors.textPrimary,
                yearContentColor = colors.textPrimary,
                currentYearContentColor = colors.accent,
                selectedYearContainerColor = colors.accent,
                selectedYearContentColor = colors.onAccent,
                dayContentColor = colors.textPrimary,
                disabledDayContentColor = colors.textFaint,
                selectedDayContainerColor = colors.accent,
                selectedDayContentColor = colors.onAccent,
                todayContentColor = colors.accent,
                todayDateBorderColor = colors.accent,
            ),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        HorizontalDivider(color = colors.borderSubtle)
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.send_at), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, modifier = Modifier.fillMaxWidth())
            TimeInput(
                state = time,
                colors = TimePickerDefaults.colors(
                    timeSelectorSelectedContainerColor = colors.surfaceSelected,
                    timeSelectorUnselectedContainerColor = colors.surfaceHover,
                    timeSelectorSelectedContentColor = colors.accent,
                    timeSelectorUnselectedContentColor = colors.textPrimary,
                    periodSelectorBorderColor = colors.borderStrong,
                    periodSelectorSelectedContainerColor = colors.surfaceSelected,
                    periodSelectorUnselectedContainerColor = colors.surfaceRaised.copy(alpha = 0f),
                    periodSelectorSelectedContentColor = colors.accent,
                    periodSelectorUnselectedContentColor = colors.textSecondary,
                ),
            )
            if (!isAhead) {
                Text(stringResource(R.string.time_has_passed), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, modifier = Modifier.fillMaxWidth())
            }
            PrimaryButton(stringResource(R.string.send_later), onClick = { if (isAhead) schedule(at) }, enabled = isAhead)
        }
    }
}

/** The calendar's day: it gives midnight UTC of the day picked. */
private fun utcDay(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

/** The time on the right: "10:41 AM", "Fri 8:00 AM", "Nov 30, 8:00 AM". */
private fun label(kind: SendLaterKind, atMs: Long): String {
    val locale = Locale.getDefault()
    val skeleton = when (kind) {
        SendLaterKind.IN_AN_HOUR, SendLaterKind.THIS_EVENING -> "jmm"
        SendLaterKind.TOMORROW_MORNING -> "EEEjmm"
        SendLaterKind.MONDAY_MORNING -> "MMMdjmm"
    }
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
        .format(Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()))
}

private val SendLaterKind.icon: NimbraIcon
    get() = when (this) {
        SendLaterKind.IN_AN_HOUR -> NimbraIcon.Clock
        SendLaterKind.THIS_EVENING -> NimbraIcon.Moon
        SendLaterKind.TOMORROW_MORNING -> NimbraIcon.Sun
        SendLaterKind.MONDAY_MORNING -> NimbraIcon.Calendar
    }

private val SendLaterKind.title: Int
    get() = when (this) {
        SendLaterKind.IN_AN_HOUR -> R.string.send_later_in_an_hour
        SendLaterKind.THIS_EVENING -> R.string.send_later_this_evening
        SendLaterKind.TOMORROW_MORNING -> R.string.send_later_tomorrow_morning
        SendLaterKind.MONDAY_MORNING -> R.string.send_later_monday_morning
    }
