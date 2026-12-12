package com.riangle.nimbra.model

import com.riangle.nimbra.core.SnoozeKind
import com.riangle.nimbra.core.SnoozeTime
import com.riangle.nimbra.core.TimeOfDay
import com.riangle.nimbra.engine.EngineFunctions
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * A quick time in 05 · Snooze, from the engine's `snooze_times` (the Mac's menu): later today
 * (or in three hours, after 5 PM), tomorrow morning and evening, the weekend, next week. The
 * reminders are not rows: "Only if nobody replies" makes any time one. (iOS: SnoozeChoice.swift.)
 */
data class SnoozeChoice(val kind: SnoozeKind, val untilMs: Long) {
    companion object {
        /** The quick times from now, soonest first. */
        fun quickTimes(times: List<SnoozeTime>): List<SnoozeChoice> =
            times.filter { !it.onlyIfNoReply }.mapNotNull { time ->
                when (time.kind) {
                    SnoozeKind.NO_REPLY_IN_THREE_DAYS, SnoozeKind.NO_REPLY_IN_A_WEEK -> null
                    else -> SnoozeChoice(time.kind, time.untilMs)
                }
            }
    }
}

/**
 * How a snooze's time reads, as in 05 · Snooze: the time alone today ("6:00 PM"), the weekday
 * within the week ("Fri 8:00 AM"), the date after that ("Mon, Dec 7, 8:00 AM").
 */
object SnoozeTimeText {
    fun hint(untilMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(untilMs).atZone(zone)
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(date)
        val days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), date.toLocalDate())
        return when (days) {
            0L -> time
            in 1L..6L -> DateTimeFormatter.ofPattern("EEE", locale).format(date) + " " + time
            else -> DateTimeFormatter.ofPattern(bestPattern("EEEMMMd", "EEE, MMM d", locale), locale).format(date) + ", " + time
        }
    }

    private fun bestPattern(skeleton: String, fallback: String, locale: Locale): String =
        runCatching { android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton) }.getOrNull() ?: fallback
}

/**
 * A day picked in the calendar, at a time typed in ("4:30 PM", "16:30", "430p", "noon"), read
 * by the engine as the Mac reads it.
 */
object SnoozePick {
    /** The time typed, or null when it is not one. */
    fun time(text: String, functions: EngineFunctions): TimeOfDay? = functions.parseTime(text)

    /** When that day and time come back in the device's time zone; null for a time gone by. */
    fun date(day: LocalDate, time: TimeOfDay, functions: EngineFunctions): Long? =
        functions.dayTime(day.year, day.monthValue.toUInt(), day.dayOfMonth.toUInt(), time)

    /** The day the calendar starts on: today if the time is still ahead today, else tomorrow. */
    fun firstOpenDay(time: TimeOfDay, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): LocalDate {
        val today = now.atZone(zone).toLocalDate()
        val at = today.atTime(LocalTime.of(time.hour.toInt(), time.minute.toInt())).atZone(zone).toInstant()
        return if (at.isAfter(now)) today else today.plusDays(1)
    }

    /** "9:00 AM", as the locale writes it. */
    fun text(time: TimeOfDay, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
            .format(LocalTime.of(time.hour.toInt(), time.minute.toInt()))
}
