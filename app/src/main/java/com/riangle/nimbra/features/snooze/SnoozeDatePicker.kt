package com.riangle.nimbra.features.snooze

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import com.riangle.nimbra.R
import com.riangle.nimbra.core.TimeOfDay
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.model.SnoozePick
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 05 · Snooze's "Pick a date and time": a day in the calendar, and a time typed as on the Mac
 * ("4:30 PM", "16:30", "430p", "noon"), read by the engine. The day starts on today when the
 * time is still ahead, else tomorrow. (iOS: SnoozeDatePicker.)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnoozeDatePicker(functions: EngineFunctions, kept: SnoozeKept, snooze: (Long) -> Unit) {
    val colors = NimbraTheme.colors
    val focus = LocalFocusManager.current
    var minutes by remember { mutableIntStateOf(kept.minutes) }
    var typed by remember { mutableStateOf("") }
    val time = TimeOfDay((minutes / 60).toUInt(), (minutes % 60).toUInt())
    val today = remember { LocalDate.now() }
    val firstDay = remember { SnoozePick.firstOpenDay(time) }
    val days = rememberDatePickerState(
        initialSelectedDateMillis = firstDay.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = !utcDay(utcTimeMillis).isBefore(today)
            override fun isSelectableYear(year: Int) = year >= today.year
        },
    )
    val day = days.selectedDateMillis?.let(::utcDay) ?: firstDay
    val typedIsBad = typed.isNotBlank() && SnoozePick.time(typed, functions) == null
    val chosen = SnoozePick.date(day, time, functions)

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
        val hint = stringResource(R.string.snooze_time_hint)
        val timeWord = stringResource(R.string.snooze_time)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NimbraIcon.Clock, tint = colors.textSecondary)
            Text(timeWord, style = NimbraTextStyle.Body.style, color = colors.textPrimary)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (typed.isEmpty()) {
                    Text(SnoozePick.text(time), style = NimbraTextStyle.Body.style, color = colors.textTertiary, textAlign = TextAlign.End)
                }
                BasicTextField(
                    value = typed,
                    onValueChange = { text ->
                        typed = text
                        SnoozePick.time(text, functions)?.let {
                            minutes = it.hour.toInt() * 60 + it.minute.toInt()
                            kept.minutes = minutes
                        }
                    },
                    singleLine = true,
                    textStyle = NimbraTextStyle.Body.style.copy(color = if (typedIsBad) colors.accentRose else colors.textPrimary, textAlign = TextAlign.End),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = timeWord
                        stateDescription = hint
                    },
                )
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                typedIsBad -> Note(stringResource(R.string.not_a_time))
                chosen == null -> Note(stringResource(R.string.time_has_passed))
            }
            PrimaryButton(stringResource(R.string.snooze), onClick = { chosen?.let(snooze) }, enabled = chosen != null && !typedIsBad)
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = NimbraTextStyle.Footnote.style, color = NimbraTheme.colors.textTertiary, modifier = Modifier.fillMaxWidth())
}

/** The calendar's day: it gives midnight UTC of the day picked. */
private fun utcDay(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
