package com.riangle.nimbra.model

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * The event in a calendar invitation (an .ics attachment, iCalendar): what Add to Calendar
 * fills the calendar app's new event with, as the Mac's Add to Calendar hands the file to its
 * calendar app (iOS: CalendarInvite.swift). The file is untrusted: only the first event is
 * read, nothing in it is fetched or run, and a link is kept only when it is the web's.
 */
data class CalendarInvite(
    val title: String,
    /** When it starts, in ms since 1970. */
    val startMs: Long,
    /** When it ends, in ms since 1970. For an event of whole days, the start of its last day. */
    val endMs: Long,
    val isAllDay: Boolean = false,
    val location: String? = null,
    val notes: String? = null,
    /** A web link (http or https) the event names. */
    val url: String? = null,
) {
    companion object {
        private const val HOUR_MS = 60 * 60 * 1000L
        private const val DAY_MS = 24 * HOUR_MS

        /** The most of a file read for its event: an invitation is a few kilobytes. */
        private const val MOST_BYTES = 1 shl 20

        /**
         * The event of a downloaded invitation, read off the main thread: its first megabyte, as
         * UTF-8 or else Latin-1. Null when it has none, or cannot be read.
         */
        fun read(file: File): CalendarInvite? = read { file.inputStream() }

        /** The same of an attachment as it was made ready to hand on. */
        fun read(file: HandedFile): CalendarInvite? = when (file) {
            is HandedFile.OnDisk -> read(file.file)
            is HandedFile.InMemory -> read { file.bytes.inputStream() }
        }

        private fun read(open: () -> InputStream): CalendarInvite? {
            val bytes = try {
                open().use { stream ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (out.size() < MOST_BYTES) {
                        val count = stream.read(buffer, 0, minOf(buffer.size, MOST_BYTES - out.size()))
                        if (count < 0) break
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
            } catch (_: IOException) {
                return null
            }
            return parse(decoded(bytes))
        }

        /** Text as UTF-8, or Latin-1 when it is not that. */
        fun decoded(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charsets.ISO_8859_1)
        }

        /** Whether a file is a calendar invitation, by its type or its name. */
        fun isInvite(name: String, mime: String): Boolean {
            val type = mime.lowercase()
            val file = name.lowercase()
            return type.startsWith("text/calendar") || type == "application/ics" || file.endsWith(".ics") || file.endsWith(".ical")
        }

        /** The first event of an iCalendar file, or null when it has none with a start. [zone] is the device's. */
        fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): CalendarInvite? {
            val properties = mutableListOf<Property>()
            var inEvent = false
            // A component inside the event (an alarm) is not the event's.
            var nested = 0
            for (line in unfolded(text)) {
                val upper = line.uppercase()
                if (!inEvent) {
                    inEvent = upper == "BEGIN:VEVENT"
                    continue
                }
                if (upper.startsWith("BEGIN:")) {
                    nested += 1
                } else if (upper.startsWith("END:")) {
                    if (nested == 0) break
                    nested -= 1
                } else if (nested == 0) {
                    property(line)?.let { properties += it }
                }
            }
            fun first(name: String) = properties.firstOrNull { it.name == name }
            val startProperty = first("DTSTART") ?: return null
            val start = date(startProperty.value, startProperty.params, zone) ?: return null
            val ending = first("DTEND")?.let { date(it.value, it.params, zone) }
            val duration = first("DURATION")?.let { duration(it.value) }
            var end = when {
                ending != null && ending.ms > start.ms -> ending.ms
                duration != null && duration > 0 -> start.ms + duration
                start.isDate -> start.ms + DAY_MS
                else -> start.ms + HOUR_MS
            }
            // iCalendar's end of whole days is the day after; an event's is its last day.
            if (start.isDate) end = maxOf(start.ms, end - DAY_MS)
            fun text(name: String) = first(name)?.let { unescaped(it.value) }?.takeIf { it.isNotEmpty() }
            return CalendarInvite(
                title = text("SUMMARY").orEmpty(),
                startMs = start.ms,
                endMs = end,
                isAllDay = start.isDate,
                location = text("LOCATION"),
                notes = text("DESCRIPTION"),
                url = first("URL")?.value?.trim()?.let(::webLink),
            )
        }

        /** A property of the event: `NAME;PARAM=value:VALUE`, the name and parameters' names in capitals. */
        private data class Property(val name: String, val params: Map<String, String>, val value: String)

        /** A time read from the file, and whether it was a DATE (a whole day). */
        private data class Moment(val ms: Long, val isDate: Boolean)

        /** The file's lines with folded ones joined (a line starting with a space or tab goes on the one before). */
        private fun unfolded(text: String): List<String> {
            val lines = mutableListOf<String>()
            for (raw in text.split(newline)) {
                val first = raw.firstOrNull()
                if ((first == ' ' || first == '\t') && lines.isNotEmpty()) {
                    lines[lines.size - 1] = lines.last() + raw.drop(1)
                } else if (raw.isNotEmpty()) {
                    lines += raw
                }
            }
            return lines
        }

        private val newline = Regex("[\\r\\n\\u000B\\u000C\\u0085\\u2028\\u2029]")

        private fun property(line: String): Property? {
            // The value starts at the first colon outside a quoted parameter.
            var quoted = false
            var colon = -1
            for ((index, character) in line.withIndex()) {
                if (character == '"') quoted = !quoted
                if (character == ':' && !quoted) {
                    colon = index
                    break
                }
            }
            if (colon < 0) return null
            val head = line.substring(0, colon).split(';').filter { it.isNotEmpty() }
            val name = head.firstOrNull()?.uppercase() ?: return null
            val params = head.drop(1).mapNotNull { param ->
                val parts = param.split('=', limit = 2)
                if (parts.size == 2) parts[0].uppercase() to parts[1].trim('"') else null
            }.toMap()
            return Property(name, params, line.substring(colon + 1))
        }

        private val dayFormat = DateTimeFormatter.ofPattern("yyyyMMdd")
        private val timeFormat = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

        /** A DATE (`20261214`, a whole day) or DATE-TIME: in UTC (`…Z`), in a `TZID`'s zone, else in [zone]. */
        private fun date(text: String, params: Map<String, String>, zone: ZoneId): Moment? {
            val value = text.trim()
            val isDate = params["VALUE"]?.uppercase() == "DATE" || (value.length == 8 && value.all { it.isDigit() })
            return try {
                if (isDate) {
                    val day = LocalDate.parse(value.take(8), dayFormat)
                    Moment(day.atStartOfDay(zone).toInstant().toEpochMilli(), true)
                } else {
                    val at = LocalDateTime.parse(value.take(15), timeFormat)
                    val its = when {
                        value.endsWith("Z") -> ZoneOffset.UTC
                        else -> params["TZID"]?.let(::zoneOf) ?: zone
                    }
                    Moment(at.atZone(its).toInstant().toEpochMilli(), false)
                }
            } catch (_: DateTimeParseException) {
                null
            }
        }

        /** A `TZID`'s zone, when Java knows it. */
        private fun zoneOf(id: String): ZoneId? = try {
            ZoneId.of(id)
        } catch (_: Exception) {
            null
        }

        private val durationPattern = Regex("([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?")

        /** A DURATION (`PT1H30M`, `P1D`, `P2W`) in ms. */
        private fun duration(value: String): Long? {
            val match = durationPattern.matchEntire(value.uppercase()) ?: return null
            fun number(group: Int) = match.groupValues[group].takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val seconds = number(2) * 604_800 + number(3) * 86_400 + number(4) * 3_600 + number(5) * 60 + number(6)
            return (if (match.groupValues[1] == "-") -seconds else seconds) * 1000
        }

        /** A TEXT value with its escapes read: `\n` a new line, `\,` `\;` `\\` themselves. */
        private fun unescaped(value: String): String {
            val result = StringBuilder()
            var escaping = false
            for (character in value) {
                when {
                    escaping -> {
                        result.append(if (character == 'n' || character == 'N') '\n' else character)
                        escaping = false
                    }
                    character == '\\' -> escaping = true
                    else -> result.append(character)
                }
            }
            return result.toString().trim()
        }

        /** [text] when it is a link to the web (http or https); anything else is left out. */
        private fun webLink(text: String): String? {
            val scheme = try {
                URI(text).scheme?.lowercase()
            } catch (_: Exception) {
                null
            }
            return text.takeIf { scheme == "http" || scheme == "https" }
        }
    }
}
