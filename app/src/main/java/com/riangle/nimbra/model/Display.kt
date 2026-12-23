package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A person's initials: the first letters of their first and last names, else of the address. */
fun initials(name: String, address: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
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

/** The Split Inbox's categories. The engine still names Social, but lists its mail (and Forums') in Updates. */
val SPLIT_CATEGORIES = listOf(SplitCategory.PRIMARY, SplitCategory.UPDATES, SplitCategory.PROMOTIONS)

/** Gmail's label for the category, which also names it where the place is kept. */
val SplitCategory.labelId: String
    get() = when (this) {
        SplitCategory.PRIMARY -> "CATEGORY_PERSONAL"
        SplitCategory.UPDATES, SplitCategory.SOCIAL -> "CATEGORY_UPDATES"
        SplitCategory.PROMOTIONS -> "CATEGORY_PROMOTIONS"
    }

/** Gmail's labels in the category, whose unread counts together are the chip's. */
val SplitCategory.labelIds: List<String>
    get() = when (this) {
        SplitCategory.UPDATES, SplitCategory.SOCIAL -> listOf(labelId, "CATEGORY_FORUMS", "CATEGORY_SOCIAL")
        else -> listOf(labelId)
    }

/** The category a kept place names; null for one that is no longer one (Social): the whole inbox. */
fun splitCategory(labelId: String): SplitCategory? = SPLIT_CATEGORIES.firstOrNull { it.labelId == labelId }

/** The inbox, or one of its categories. */
fun inboxMailbox(split: SplitCategory?): Mailbox = split?.let { Mailbox.Split(it) } ?: Mailbox.Inbox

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
            day == today -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(date)
            day == today.minusDays(1) -> yesterday
            ChronoUnit.DAYS.between(day, today) in 0..6 -> DateTimeFormatter.ofPattern("EEE", locale).format(date)
            day.year == today.year -> DateTimeFormatter.ofPattern(skeleton("dMMM", locale), locale).format(date)
            else -> DateTimeFormatter.ofPattern(skeleton("dMMMy", locale), locale).format(date)
        }
    }

    /** Today's date under the Inbox's title: the weekday, the month and the day. */
    fun today(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern(skeleton("EEEEMMMd", locale), locale).format(now.atZone(zone))

    /** When a snoozed thread or reminder comes back: the time today, else the weekday and time ("Fri 8:00 AM"). */
    fun wake(timestampMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(date)
        if (date.toLocalDate() == now.atZone(zone).toLocalDate()) return time
        return DateTimeFormatter.ofPattern("EEE", locale).format(date) + " " + time
    }

    /**
     * When a message of a thread came, as the Mac's reader shows it: "9:41 PM" today, "Fri,
     * Nov 21, 9:41 PM" this year, "Fri, Nov 21, 2025, 9:41 PM" before. Every message of a
     * conversation shows its time, so two from one day never look alike.
     */
    fun sent(timestampMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(date)
        if (date.toLocalDate() == today) return time
        val day = if (date.year == today.year) skeleton("EEEMMMd", locale) else skeleton("EEEMMMdy", locale)
        return DateTimeFormatter.ofPattern(day, locale).format(date) + ", " + time
    }

    /** A message's whole date, in its details card: "Friday, Nov 21, 2025, 9:41 PM". */
    fun details(timestampMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(date)
        return DateTimeFormatter.ofPattern(skeleton("EEEEMMMdy", locale), locale).format(date) + ", " + time
    }

    /** Whether the message came today, for the TODAY and EARLIER sections. */
    fun isToday(timestampMs: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Boolean =
        Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate() == LocalDate.ofInstant(now, zone)

    private fun skeleton(skeleton: String, locale: Locale): String =
        android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
            ?: when (skeleton) {
                "dMMMy" -> "d MMM y"
                "EEEEMMMd" -> "EEEE, MMM d"
                "EEEMMMd" -> "EEE, MMM d"
                "EEEMMMdy" -> "EEE, MMM d, y"
                "EEEEMMMdy" -> "EEEE, MMM d, y"
                else -> "d MMM"
            }
}
