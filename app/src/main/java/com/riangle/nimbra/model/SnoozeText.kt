package com.riangle.nimbra.model

import com.riangle.nimbra.core.CalendarDay
import com.riangle.nimbra.core.SnoozeGuess
import com.riangle.nimbra.core.TimeOfDay
import com.riangle.nimbra.engine.EngineFunctions
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * A time typed in words in Snooze and Send later ("7d", "fri 4pm", "2027-01-15"), read by the
 * engine as the Mac reads it. [language] is the one the app is shown in ("en", "de").
 */
class SnoozeText(private val functions: EngineFunctions, private val language: String) {
    /** What [text] was understood as, if it is a time still ahead. */
    fun read(text: String, nowMs: Long = System.currentTimeMillis()): SnoozeGuess? =
        if (text.isBlank()) null else functions.parseSnoozeText(text, nowMs, monthFirst(language))

    /** Forms that can be typed: [brief] for the field's placeholder, more for the hint under it. */
    fun examples(brief: Boolean): String = functions.snoozeTextExamples(isEnglish(language), brief)

    companion object {
        /** The app's languages that write a date's day before its month. */
        private val dayFirst = setOf(
            "cs", "da", "de", "el", "es", "fi", "fr", "it", "nb", "nl", "pl", "pt", "ro", "ru", "sq", "sv", "tr", "uk",
        )
        private val yearFirst = setOf("ja", "ko", "zh", "hu")

        /** Whether "3/4" is the 4th of March, as the Mac's `when::month_first`: a language the app does not have shows English. */
        fun monthFirst(language: String): Boolean = language !in dayFirst

        /** Whether the app is in English, whose words the engine reads. */
        fun isEnglish(language: String): Boolean = language !in dayFirst && language !in yearFirst

        /** The exact day and time of a guess: "Tue, Dec 22, 4:00 PM", with the year when it is another one. */
        fun exact(atMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
            val date = Instant.ofEpochMilli(atMs).atZone(zone)
            val sameYear = date.year == now.atZone(zone).year
            return DateTimeFormatter.ofPattern(pattern(if (sameYear) "EEEMMMd" else "EEEMMMdy", locale), locale).format(date) +
                ", " + time(TimeOfDay(date.hour.toUInt(), date.minute.toUInt()), locale)
        }

        /** "4:00 PM", as the locale writes it. */
        fun time(time: TimeOfDay, locale: Locale = Locale.getDefault()): String =
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(LocalTime.of(time.hour.toInt(), time.minute.toInt()))

        /** "Monday". */
        fun weekday(day: CalendarDay, locale: Locale = Locale.getDefault()): String =
            DateTimeFormatter.ofPattern("EEEE", locale).format(day.date)

        /** "Friday, January 15", or "Jan 15, 2027" [withYear]. */
        fun date(day: CalendarDay, withYear: Boolean, locale: Locale = Locale.getDefault()): String =
            DateTimeFormatter.ofPattern(pattern(if (withYear) "yMMMd" else "EEEEMMMMd", locale), locale).format(day.date)

        private val CalendarDay.date: LocalDate get() = LocalDate.of(year, month.toInt(), day.toInt())

        private fun pattern(skeleton: String, locale: Locale): String =
            runCatching { android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton) }.getOrNull() ?: when (skeleton) {
                "EEEMMMd" -> "EEE, MMM d"
                "EEEMMMdy" -> "EEE, MMM d, y"
                "yMMMd" -> "MMM d, y"
                else -> "EEEE, MMMM d"
            }
    }
}
