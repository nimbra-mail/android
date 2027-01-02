package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val spaces = Regex("\\s+")

/** A person's initials: the first letters of their first and last names, else of the address. */
fun initials(name: String, address: String): String {
    val words = name.trim().split(spaces).filter { it.isNotEmpty() }
    val letters = listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull())
        .map { it.substring(0, it.offsetByCodePoints(0, 1)) }
    if (letters.isNotEmpty()) return letters.joinToString("").uppercase()
    return address.take(1).uppercase()
}

/**
 * An account's name in lists, as on iOS: its nickname ("Work"), else its address's domain
 * ("riangle.com").
 */
val Account.displayName: String get() = nickname.ifEmpty { domain }

/** Its address's domain ("riangle.com"). */
val Account.domain: String get() = email.substringAfterLast('@')

/** Who the account belongs to, for its avatar: the address before the @, in words ("Luan"). */
val Account.ownerName: String
    get() = email.substringBefore('@').split('.', '-', '_').filter { it.isNotEmpty() }
        .joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.titlecase() } }

/** How a date reads in the app's lists and threads, as the iOS app's `MailDate`. */
object MailDate {
    /**
     * A thread's date in a row: the time today, [yesterday], the weekday this week, else the
     * day and month, with the year for mail from an earlier year.
     */
    fun short(
        timestampMs: Long,
        yesterday: String,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val day = date.toLocalDate()
        return when {
            day == today -> clock(locale).format(date)
            day == today.minusDays(1) -> yesterday
            ChronoUnit.DAYS.between(day, today) in 0..6 -> weekday(locale).format(date)
            day.year == today.year -> words("dMMM", locale).format(date)
            else -> words("dMMMy", locale).format(date)
        }
    }

    /** Today's date under the Inbox's title: the weekday, the month and the day. */
    fun today(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        words("EEEEMMMd", locale).format(now.atZone(zone))

    /** A month on its own, over the mail that came in it ("November"). */
    fun month(month: Month, locale: Locale = Locale.getDefault()): String = month.getDisplayName(TextStyle.FULL_STANDALONE, locale)

    /** A year on its own, over the mail that came in it ("2025", "2025年"). */
    fun year(year: Int, locale: Locale = Locale.getDefault()): String =
        words("y", locale).format(LocalDate.of(year, 1, 1))

    /** When a snoozed thread or reminder comes back: the time today, else the weekday and time ("Fri 8:00 AM"). */
    fun wake(timestampMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val time = clock(locale).format(date)
        if (date.toLocalDate() == now.atZone(zone).toLocalDate()) return time
        return weekday(locale).format(date) + " " + time
    }

    /**
     * When a message of a thread came, as the Mac's reader shows it: "9:41 PM" today, "Fri,
     * Nov 21, 9:41 PM" this year, "Fri, Nov 21, 2025, 9:41 PM" before. Every message of a
     * conversation shows its time, so two from one day never look alike.
     */
    fun sent(timestampMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val time = clock(locale).format(date)
        if (date.toLocalDate() == today) return time
        val day = words(if (date.year == today.year) "EEEMMMd" else "EEEMMMdy", locale)
        return day.format(date) + ", " + time
    }

    /** A message's whole date, in its details card: "Friday, Nov 21, 2025, 9:41 PM". */
    fun details(timestampMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val time = clock(locale).format(date)
        return words("EEEEMMMdy", locale).format(date) + ", " + time
    }

    /** Whether the message came today. */
    fun isToday(timestampMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Boolean =
        Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()

    // Every row says its date as it comes into sight, and working out a format takes far longer than using it.
    private val formats = ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

    private fun kept(name: String, locale: Locale, make: () -> DateTimeFormatter): DateTimeFormatter =
        formats.getOrPut(name to locale, make)

    private fun clock(locale: Locale) = kept("time", locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    private fun weekday(locale: Locale) = kept("EEE", locale) { DateTimeFormatter.ofPattern("EEE", locale) }
    private fun words(skeleton: String, locale: Locale) =
        kept(skeleton, locale) { DateTimeFormatter.ofPattern(skeleton(skeleton, locale), locale) }

    private fun skeleton(skeleton: String, locale: Locale): String =
        android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
            ?: when (skeleton) {
                "dMMMy" -> "d MMM y"
                "EEEEMMMd" -> "EEEE, MMM d"
                "EEEMMMd" -> "EEE, MMM d"
                "EEEMMMdy" -> "EEE, MMM d, y"
                "EEEEMMMdy" -> "EEEE, MMM d, y"
                "y" -> "y"
                else -> "d MMM"
            }
}
