package com.riangle.nimbra.features.inboxzero

import java.time.LocalDate

/**
 * The line under Inbox zero's headline (iOS: `DailyLine.swift`): a new one each day, through
 * a year of them, as on the Mac (its `inspiration.rs`, line for line). Some quiet, some silly,
 * some borrowed from people who said it first: a quote has its author after it, shown apart
 * below. The lines are the `daily_lines` string array.
 */
object DailyLine {
    /** How many lines there are: one for each day of a year. */
    const val COUNT = 365

    /** A line, and a quote's author apart. */
    data class Line(val line: String, val author: String?)

    /** The day's line, from [lines] (the string array), and a quote's author apart. */
    fun line(lines: List<String>, day: LocalDate = LocalDate.now()): Line = split(lines[index(day, lines.size)])

    /**
     * Which line a day has: the Mac's, its days since the start of the common era (as chrono
     * counts them, on the Gregorian calendar in the local time zone) round the year of lines.
     * As 365 is not a multiple of seven, a line lands on another weekday each year.
     */
    fun index(day: LocalDate, count: Int = COUNT): Int {
        val days = daysFromCommonEra(day.year, day.monthValue, day.dayOfMonth)
        return Math.floorMod(days, count)
    }

    /**
     * Days from 0001-01-01 (day 1) on the proleptic Gregorian calendar, as chrono's
     * `num_days_from_ce` counts them (Howard Hinnant's `days_from_civil`, from 1970).
     */
    fun daysFromCommonEra(year: Int, month: Int, day: Int): Int {
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468 + 719_163
    }

    /**
     * A quote and its author apart: “Less is more.” Mies is (“Less is more.”, Mies). Any
     * other line is itself, with no author.
     */
    fun split(line: String): Line {
        val end = line.lastIndexOf('”')
        if (!line.startsWith("“") || end < 0) return Line(line, null)
        val author = line.substring(end + 1).trim()
        return if (author.isEmpty()) Line(line, null) else Line(line.substring(0, end + 1), author)
    }
}
