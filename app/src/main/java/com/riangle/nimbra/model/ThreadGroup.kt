package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Threads under an overline in a mailbox's list, as the 11 frames group them (iOS:
 * ThreadGroup.swift): by how long ago they came, as the Mac groups them (TODAY, YESTERDAY,
 * THIS WEEK, LAST WEEK, then NOVEMBER and 2025), and by when they come back (TODAY, TOMORROW,
 * THIS WEEK, NEXT WEEK, LATER) in Snoozed and Reminders. The screen words each [Title].
 */
data class ThreadGroup(val title: Title, val threads: List<ThreadRow>) {
    sealed interface Title {
        data object Today : Title
        data object Yesterday : Title
        data object Tomorrow : Title
        data object ThisWeek : Title
        data object LastWeek : Title
        data object NextWeek : Title
        data object Later : Title

        /** A month of this year. */
        data class InMonth(val month: Month) : Title

        /** An earlier year. */
        data class InYear(val year: Int) : Title
    }

    /** How a list groups its threads. */
    enum class Kind {
        /** By how long ago each came: today, yesterday, this week, last week, a month of this year, an earlier year. */
        Past,

        /** By when each comes back: today, tomorrow, this week, next week, later. */
        Upcoming,
    }

    companion object {
        /** The threads in order, under their overlines; [date] is when each is placed. */
        fun group(
            threads: List<ThreadRow>,
            kind: Kind,
            date: (ThreadRow) -> Long = { it.timestampMs },
            now: Instant = Instant.now(),
            zone: ZoneId = ZoneId.systemDefault(),
            locale: Locale = Locale.getDefault(),
        ): List<ThreadGroup> {
            val calendar = Calendar(now, zone, locale)
            val groups = LinkedHashMap<Title, MutableList<ThreadRow>>()
            for (thread in threads) {
                val title = if (kind == Kind.Past) calendar.past(date(thread)) else calendar.upcoming(date(thread))
                groups.getOrPut(title) { mutableListOf() }.add(thread)
            }
            return groups.map { (title, rows) -> ThreadGroup(title, rows) }
        }

        /**
         * The Inbox's threads as it lists them: with Starred first on (Settings › Appearance)
         * and a thread starred, the starred ones above the rest without groups, as the Mac
         * does; otherwise the groups alone.
         */
        fun inbox(
            threads: List<ThreadRow>,
            starredFirst: Boolean,
            now: Instant = Instant.now(),
            zone: ZoneId = ZoneId.systemDefault(),
            locale: Locale = Locale.getDefault(),
        ): InboxLayout {
            if (!starredFirst || threads.none { it.starred }) {
                return InboxLayout(starred = null, groups = group(threads, Kind.Past, now = now, zone = zone, locale = locale))
            }
            return InboxLayout(
                starred = threads.filter { it.starred },
                groups = group(threads.filter { !it.starred }, Kind.Past, now = now, zone = zone, locale = locale),
            )
        }
    }

    /**
     * Where the days, weeks and months around [now] begin, in ms: worked out once for a list, which
     * is grouped again at every change, so each of its threads only has numbers to compare.
     */
    private class Calendar(now: Instant, private val zone: ZoneId, locale: Locale) {
        private val day: LocalDate = now.atZone(zone).toLocalDate()
        private val week: LocalDate = day.with(TemporalAdjusters.previousOrSame(WeekFields.of(locale).firstDayOfWeek))
        private val yesterday = start(day.minusDays(1))
        private val today = start(day)
        private val tomorrow = start(day.plusDays(1))
        private val dayAfter = start(day.plusDays(2))
        private val lastWeek = start(week.minusWeeks(1))
        private val thisWeek = start(week)
        private val nextWeek = start(week.plusWeeks(1))
        private val weekAfter = start(week.plusWeeks(2))
        /** This year's months so far, the latest first. */
        private val months = (day.monthValue downTo 1).map { start(LocalDate.of(day.year, it, 1)) to Title.InMonth(Month.of(it)) }

        private fun start(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

        fun past(ms: Long): Title = when {
            // Or ahead: a sender's clock running fast.
            ms >= today -> Title.Today
            ms >= yesterday -> Title.Yesterday
            ms >= thisWeek -> Title.ThisWeek
            ms >= lastWeek -> Title.LastWeek
            else -> months.firstOrNull { ms >= it.first }?.second ?: Title.InYear(Instant.ofEpochMilli(ms).atZone(zone).year)
        }

        fun upcoming(ms: Long): Title = when {
            ms in today until tomorrow -> Title.Today
            ms in tomorrow until dayAfter -> Title.Tomorrow
            ms in thisWeek until nextWeek -> Title.ThisWeek
            ms in nextWeek until weekAfter -> Title.NextWeek
            else -> Title.Later
        }
    }
}

/**
 * How the Inbox lists its threads ([ThreadGroup.inbox]). [starred]: with Starred first, the
 * starred threads under STARRED, in the list's order; [groups] are then the rest, under
 * EVERYTHING ELSE. Null: no sections, the groups are all.
 */
data class InboxLayout(val starred: List<ThreadRow>?, val groups: List<ThreadGroup>)
