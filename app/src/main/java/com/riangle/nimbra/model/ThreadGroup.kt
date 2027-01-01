package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Threads under an overline in a mailbox's list, as the 11 frames group them (iOS:
 * ThreadGroup.swift): TODAY and EARLIER in an inbox; THIS WEEK, THIS MONTH and EARLIER in
 * the other mailboxes; and by when they come back (TODAY, TOMORROW, THIS WEEK, NEXT WEEK,
 * LATER) in Snoozed and Reminders. The screen words each [Title].
 */
data class ThreadGroup(val title: Title, val threads: List<ThreadRow>) {
    enum class Title { Today, Tomorrow, ThisWeek, NextWeek, ThisMonth, Earlier, Later }

    /** How a list groups its threads. */
    enum class Kind { Inbox, Past, Upcoming }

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
            val groups = LinkedHashMap<Title, MutableList<ThreadRow>>()
            for (thread in threads) {
                groups.getOrPut(title(date(thread), kind, now, zone, locale)) { mutableListOf() }.add(thread)
            }
            return groups.map { (title, rows) -> ThreadGroup(title, rows) }
        }

        /**
         * The Inbox's threads as it lists them: with Starred first on (Settings › Appearance)
         * and a thread starred, the starred ones above the rest without groups, as the Mac
         * does; otherwise TODAY and EARLIER alone.
         */
        fun inbox(
            threads: List<ThreadRow>,
            starredFirst: Boolean,
            now: Instant = Instant.now(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): InboxLayout {
            if (!starredFirst || threads.none { it.starred }) {
                return InboxLayout(starred = null, groups = group(threads, Kind.Inbox, now = now, zone = zone))
            }
            return InboxLayout(
                starred = threads.filter { it.starred },
                groups = group(threads.filter { !it.starred }, Kind.Inbox, now = now, zone = zone),
            )
        }

        private fun title(ms: Long, kind: Kind, now: Instant, zone: ZoneId, locale: Locale): Title {
            val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            val today = now.atZone(zone).toLocalDate()
            val firstDay: DayOfWeek = WeekFields.of(locale).firstDayOfWeek
            fun weekStart(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(firstDay))
            val sameWeek = weekStart(day) == weekStart(today)
            return when (kind) {
                Kind.Inbox -> if (day == today) Title.Today else Title.Earlier
                Kind.Past -> when {
                    sameWeek -> Title.ThisWeek
                    day.year == today.year && day.month == today.month -> Title.ThisMonth
                    else -> Title.Earlier
                }
                Kind.Upcoming -> when {
                    day == today -> Title.Today
                    day == today.plusDays(1) -> Title.Tomorrow
                    sameWeek -> Title.ThisWeek
                    weekStart(day) == weekStart(today).plusWeeks(1) -> Title.NextWeek
                    else -> Title.Later
                }
            }
        }
    }
}

/**
 * How the Inbox lists its threads ([ThreadGroup.inbox]). [starred]: with Starred first, the
 * starred threads under STARRED, in the list's order; [groups] are then the rest, under
 * EVERYTHING ELSE. Null: no sections, the groups are all. With Starred senders on, it has the
 * newest only ([inboxLayout]).
 */
data class InboxLayout(
    val starred: List<ThreadRow>?,
    val groups: List<ThreadGroup>,
    /** The section has its own ground: Starred senders is on. */
    val isStarredMarked: Boolean = false,
    /** More are starred than the section lists: Show all opens them. */
    val hasMoreStarred: Boolean = false,
)
