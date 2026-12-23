package com.riangle.nimbra.features.snooze

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SnoozeLabel
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.model.SnoozeText

/**
 * The field at the top of Snooze and Send later to type a time in ("7d", "fri 4pm"), as the
 * Mac's menus have: under it what was understood and when exactly that is, to tap (or Done on
 * the keyboard), else forms that can be typed. TalkBack says the guess as it changes.
 */
@Composable
fun TypedTimeCard(functions: EngineFunctions, pick: (Long) -> Unit) {
    val colors = NimbraTheme.colors
    val language = LocalConfiguration.current.locales[0].language
    val reader = remember(functions, language) { SnoozeText(functions, language) }
    var typed by rememberSaveable { mutableStateOf("") }
    val guess = remember(typed, reader) { reader.read(typed) }
    // Read again as it is picked: "10m" counts from then, and a time gone by is none.
    val pickTyped = { reader.read(typed)?.let { pick(it.atMs) } ?: Unit }
    val label = stringResource(R.string.snooze_type_label)
    val clear = stringResource(R.string.search_clear)

    GroupCard {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NimbraIcon.Pencil, tint = colors.textSecondary)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (typed.isEmpty()) {
                    Text(
                        stringResource(R.string.snooze_type_placeholder, remember(reader) { reader.examples(brief = true) }),
                        style = NimbraTextStyle.Body.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    textStyle = NimbraTextStyle.Body.style.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { pickTyped() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
            }
            if (typed.isNotEmpty()) {
                Box(
                    Modifier.size(44.dp).clickable(role = Role.Button) { typed = "" }.semantics { contentDescription = clear },
                    contentAlignment = Alignment.Center,
                ) { Icon(NimbraIcon.X, size = 16.dp, tint = colors.textTertiary) }
            }
        }
        HorizontalDivider(color = colors.borderSubtle)
        // Always as tall, so the times below stay put as one types.
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (guess != null) Modifier.clickable(role = Role.Button) { pickTyped() } else Modifier)
                .semantics(mergeDescendants = true) { if (typed.isNotBlank()) liveRegion = LiveRegionMode.Polite }
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (guess != null) {
                Icon(NimbraIcon.Clock, tint = colors.accent)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(guess.label.text(), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                    Text(SnoozeText.exact(guess.atMs), style = NimbraTextStyle.Footnote.style, color = colors.accent)
                }
            } else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    if (typed.isNotBlank()) {
                        Text(stringResource(R.string.snooze_type_not_a_time), style = NimbraTextStyle.Footnote.style, color = colors.accentRose)
                    }
                    Text(
                        stringResource(R.string.snooze_type_hint, remember(reader) { reader.examples(brief = false) }),
                        style = NimbraTextStyle.Footnote.style, color = colors.textTertiary,
                    )
                }
            }
        }
    }
}

/** What a typed time was understood as, in the Mac's words. */
@Composable
private fun SnoozeLabel.text(): String {
    @Composable
    fun count(id: Int, n: Long): String {
        val shown = n.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return pluralStringResource(id, shown, shown)
    }
    return when (this) {
        is SnoozeLabel.InMinutes -> count(R.plurals.snooze_guess_in_minutes, minutes)
        is SnoozeLabel.InHours -> count(R.plurals.snooze_guess_in_hours, hours)
        is SnoozeLabel.InHoursMinutes -> stringResource(R.string.snooze_guess_in_hours_minutes, hours, minutes)
        is SnoozeLabel.InDays -> count(R.plurals.snooze_guess_in_days, days)
        is SnoozeLabel.InWeeks -> count(R.plurals.snooze_guess_in_weeks, weeks.toLong())
        is SnoozeLabel.InMonths -> count(R.plurals.snooze_guess_in_months, months.toLong())
        is SnoozeLabel.InYears -> count(R.plurals.snooze_guess_in_years, years.toLong())
        SnoozeLabel.LaterToday -> stringResource(R.string.snooze_later_today)
        SnoozeLabel.InThreeHours -> stringResource(R.string.snooze_in_three_hours)
        is SnoozeLabel.TodayAt -> stringResource(R.string.snooze_guess_today_at, SnoozeText.time(time))
        is SnoozeLabel.TomorrowAt -> stringResource(R.string.snooze_guess_tomorrow_at, SnoozeText.time(time))
        SnoozeLabel.Tomorrow -> stringResource(R.string.snooze_tomorrow)
        SnoozeLabel.TomorrowEvening -> stringResource(R.string.snooze_tomorrow_evening)
        SnoozeLabel.ThisAfternoon -> stringResource(R.string.snooze_guess_this_afternoon)
        SnoozeLabel.ThisEvening -> stringResource(R.string.snooze_guess_this_evening)
        SnoozeLabel.Tonight -> stringResource(R.string.snooze_guess_tonight)
        SnoozeLabel.EndOfDay -> stringResource(R.string.snooze_guess_end_of_day)
        SnoozeLabel.EndOfWeek -> stringResource(R.string.snooze_guess_end_of_week)
        SnoozeLabel.EndOfMonth -> stringResource(R.string.snooze_guess_end_of_month)
        SnoozeLabel.ThisWeekend -> stringResource(R.string.snooze_this_weekend)
        SnoozeLabel.NextWeekend -> stringResource(R.string.snooze_guess_next_weekend)
        SnoozeLabel.NextWeek -> stringResource(R.string.snooze_next_week)
        SnoozeLabel.NextMonth -> stringResource(R.string.snooze_guess_next_month)
        SnoozeLabel.NextYear -> stringResource(R.string.snooze_guess_next_year)
        is SnoozeLabel.NextWeekday -> stringResource(R.string.snooze_guess_next_day, SnoozeText.weekday(day))
        is SnoozeLabel.Weekday -> SnoozeText.weekday(day)
        is SnoozeLabel.Date -> SnoozeText.date(day, withYear)
    }
}
