package com.riangle.nimbra.model

import java.text.BreakIterator

/** What a line of a filter's search looks at. */
enum class FilterField(val key: String?) {
    From("from"), To("to"), Subject("subject"),

    /** Anywhere in the mail, and whatever fits no other field (`newer_than:7d`, `from:a OR subject:b`), as typed. */
    Words(null),

    /** Words mail must not have: every one of them is left out. */
    Without(null),
    Attachment(null),
}

/** One line of a filter's search: any of [values] is enough ([FilterField.Without]: none may be there). */
data class FilterLine(val field: FilterField, val values: List<String> = emptyList()) {
    /** Nothing asked yet: it is left out of the search. */
    val isEmpty: Boolean get() = this.field != FilterField.Attachment && values.isEmpty()
}

/**
 * A filter's search as lines, and back (iOS: FilterSearch). The engine reads a search as groups
 * that must all match, each of terms joined by OR (`query.rs`); here a group is a line, and a
 * group that fits no field is a line of [FilterField.Words] that writes back the same text, so
 * nothing of a filter made elsewhere is lost.
 */
object FilterSearch {
    /** The longest search the engine takes, in UTF-8 bytes. */
    private const val MAX_BYTES = 500

    /** Longer than the engine takes. */
    fun isTooLong(query: String): Boolean = query.encodeToByteArray().size > MAX_BYTES

    // Writing

    /** The search [lines] ask for, side by side as all of them must match. */
    fun write(lines: List<FilterLine>): String = lines.filterNot { it.isEmpty }.joinToString(" ") { line ->
        when (line.field) {
            FilterField.Attachment -> "has:attachment"
            FilterField.Without -> line.values.joinToString(" ") { "-" + quoted(it) }
            FilterField.Words -> line.values.joinToString(" OR ", transform = ::words)
            else -> line.values.joinToString(" OR ") { "${line.field.key}:${quoted(it)}" }
        }
    }

    /** What was typed or pasted in [field], as values: split at commas and OR, trimmed, each once. */
    fun values(field: FilterField, typed: String): List<String> =
        split(typed).map { if (field == FilterField.Words) asWords(it) else plain(it) }.filter { it.isNotEmpty() }.distinct()

    /** A comma or OR after a value being typed: it is one now. Not inside quotes still open. */
    fun endsValue(typed: String): Boolean = typed.count { it == '"' } % 2 == 0 && split(typed).size > 1

    /** Bare when it can be, in quotes when it has spaces or would read as something else. */
    internal fun quoted(value: String): String {
        val bare = value.none { it.isWhitespace() || it in "\"(){}" } && !value.startsWith("-") && value != "OR" && value != "AND" &&
            !(value.contains(':') && value.substringBefore(':').lowercase() in keys)
        return if (bare) value else "\"${value.replace("\"", "")}\""
    }

    /** A value of Has the words: what [asWords] kept as search words goes as it is, the rest is a word or a phrase. */
    private fun words(value: String): String = if (tokens(value).any { it.isSyntax || it.hasQuote }) value else quoted(value)

    /**
     * What was typed in Has the words: words are one phrase, their quotes out; search words
     * (`newer_than:7d`, `-from:ana`) stay as typed, a name or a subject after its key in quotes.
     */
    private fun asWords(typed: String): String {
        val text = collapsed(typed)
        val tokens = tokens(text)
        if (tokens.none { it.isSyntax }) return plain(text)
        val first = tokens.first()
        val isName = first.key in named && !first.isQuoted && tokens.size > 1 && tokens.drop(1).none { it.isSyntax || it.isQuoted }
        if (!isName) return text
        val sign = if (first.not) "-" else ""
        return "$sign${first.key}:\"${plain(text.removePrefix("-").substringAfter(':'))}\""
    }

    private fun plain(text: String): String = collapsed(text.replace("\"", ""))

    private fun collapsed(text: String): String = text.trim().split(spaces).joinToString(" ")

    /** Splits at commas and at OR between spaces, outside quotes that close. */
    private fun split(typed: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < typed.length) {
            if (typed[i] == '"') {
                val end = typed.indexOf('"', i + 1)
                if (end > 0) i = end
            } else if (typed[i] in ",，、") {
                parts += typed.substring(start, i)
                start = i + 1
            } else if (typed[i].isWhitespace()) {
                or.matchAt(typed, i)?.let {
                    parts += typed.substring(start, i)
                    start = it.range.last + 1
                    i = it.range.last
                }
            }
            i++
        }
        return parts + typed.substring(start)
    }

    // Reading

    /** [query] as lines, one for each group; the words left out are one line together. */
    fun read(query: String): List<FilterLine> {
        val lines = mutableListOf<FilterLine>()
        for (group in groups(tokens(collapsed(query)))) {
            val line = line(group)
            val same = lines.indexOfFirst { it.field == line.field }
            when {
                same >= 0 && line.field == FilterField.Without -> lines[same] = FilterLine(line.field, (lines[same].values + line.values).distinct())
                // Asked twice is asked once.
                same >= 0 && line.field == FilterField.Attachment -> Unit
                else -> lines += line
            }
        }
        return lines
    }

    private fun line(group: List<Token>): FilterLine {
        val one = group.singleOrNull()
        if (one != null && !one.not && one.key == "has" && one.value.lowercase() in attachments) return FilterLine(FilterField.Attachment)
        if (one != null && one.not && one.key == null && one.isPlain) return FilterLine(FilterField.Without, listOf(one.value))
        val field = FilterField.entries.firstOrNull { it.key != null && it.key == group.first().key }
        if (field != null && group.all { !it.not && it.key == field.key && it.isPlain }) {
            return FilterLine(field, group.map { it.value }.distinct())
        }
        return FilterLine(FilterField.Words, group.map { it.asWords }.distinct())
    }

    /** The terms joined by OR, together; as the engine does, one with nothing to look for is no term. */
    private fun groups(tokens: List<Token>): List<List<Token>> {
        val groups = mutableListOf<MutableList<Token>>()
        var or = false
        for (token in joinedDates(tokens)) {
            if (token.isOr) {
                or = groups.isNotEmpty()
                continue
            }
            if (token.isAnd || token.value.isBlank()) continue
            if (or) groups.last() += token else groups += mutableListOf(token)
            or = false
        }
        return groups
    }

    /** "since:15 March 2026" is one date, as the engine reads it: written in quotes from here on. */
    private fun joinedDates(tokens: List<Token>): List<Token> {
        val joined = mutableListOf<Token>()
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i++]
            var date = token
            if (token.key in dates && !token.isQuoted && !token.value.matches(year)) {
                val next = tokens.drop(i).take(2).takeWhile { !it.isSyntax && !it.isQuoted }
                for (n in 1..next.size) {
                    val value = (listOf(token) + next.take(n)).joinToString(" ") { it.value }
                    if (!isSpelledDate(value)) continue
                    date = token.copy(value = value, isQuoted = true, raw = "${token.key}:\"$value\"")
                    i += n
                    break
                }
            }
            joined += date
        }
        return joined
    }

    /** A year and a month by its English name, with a day or not. In another language the words stay apart, and are written back as they were. */
    private fun isSpelledDate(value: String): Boolean {
        val parts = value.lowercase().split(' ', ',', '.').filter { it.isNotEmpty() }
        val (numbers, names) = parts.partition { part -> part.all { it.isDigit() } }
        return names.size == 1 && names[0].length >= 3 && months.any { it.startsWith(names[0]) } &&
            numbers.count { it.length == 4 } == 1 && numbers.all { it.length == 4 || it.length <= 2 } && numbers.size <= 2
    }

    /** One piece of a search, read as the engine's `tokens` does. */
    private data class Token(val not: Boolean, val key: String?, val value: String, val isQuoted: Boolean, val raw: String) {
        val isOr get() = isBare && value == "OR"
        val isAnd get() = isBare && value == "AND"
        private val isBare get() = !not && key == null && !isQuoted

        /** More than a word: the language does something with it. */
        val isSyntax: Boolean get() = not || key != null || isOr || isAnd || (isQuoted && tokens(value).any { it.isSyntax })

        /** A quote in the middle of a word (`5"x`). */
        val hasQuote get() = !isQuoted && value.contains('"')

        /** A value that is the same once cleaned: a field can hold it. */
        val isPlain get() = value.isNotEmpty() && plain(value) == value

        /** As Has the words holds it, writing back the same. */
        val asWords: String
            get() = if (!isSyntax && isPlain) value else (if (not) "-" else "") + raw
    }

    private fun tokens(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            if (text[i].isWhitespace()) {
                i++
                continue
            }
            val not = text[i] == '-' && i + 1 < text.length && !text[i + 1].isWhitespace()
            if (not) i++
            val start = i
            var key: String? = null
            var quote = if (text[i] == '"') i else -1
            while (quote < 0 && i < text.length && !text[i].isWhitespace()) {
                if (text[i] == ':' && key == null) {
                    key = text.substring(start, i).lowercase().takeIf { it in keys }
                    if (key != null && text.getOrNull(i + 1) == '"') quote = i + 1
                }
                i++
            }
            if (quote >= 0) {
                val end = text.indexOf('"', quote + 1).let { if (it < 0) text.length else it }
                i = minOf(end + 1, text.length)
                // One left open is closed: it ends there anyway, and more can come after it.
                tokens += Token(not, key, text.substring(quote + 1, end), true, text.substring(start, end) + "\"")
            } else {
                val raw = text.substring(start, i)
                tokens += Token(not, key, if (key != null) raw.substringAfter(':') else raw, false, raw)
            }
        }
        return tokens
    }

    private val spaces = Regex("\\s+")
    private val or = Regex("\\s+OR(?=\\s)")
    private val attachments = setOf("attachment", "attachments")

    /** The search words whose value can be several words: people and subjects. */
    private val named = setOf("from", "to", "cc", "bcc", "subject")
    private val dates = setOf("before", "after", "since")
    private val year = Regex("\\d{4}")
    private val months = listOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
    )

    /** The engine's search words, and those only Gmail has. */
    private val keys = setOf(
        "from", "to", "cc", "bcc", "with", "subject", "in", "label", "is", "has", "filename", "before", "after", "since",
        "older_than", "newer_than", "older", "newer",
        "category", "larger", "smaller", "size", "deliveredto", "list", "rfc822msgid", "around",
    )
}

/**
 * A subject's words, to tap in a filter made from its mail. Those picked are side by side and
 * make one phrase, taken from the subject as it is written: its punctuation inside, none at the
 * ends. A language written without spaces is split by the system's own word breaker.
 */
class SubjectWords(subject: String) {
    private val text = RelatedMail.topic(subject).trim().split(Regex("\\s+")).joinToString(" ")
    private val places: List<IntRange> = chunks(text)

    /** The words, as the subject writes them. */
    val words: List<String> = places.map { text.substring(it) }

    /** The words [picked], as the filter looks for them. */
    fun phrase(picked: IntRange): String =
        text.substring(places[picked.first].first, places[picked.last].last + 1).trim { !it.isLetterOrDigit() && !isMark(it) }

    /** The words one of [values] stands for: those at [last], when they are still the ones (a word can be there twice), else the first. */
    fun picked(values: List<String>, last: IntRange? = null): IntRange? {
        fun isOne(range: IntRange) = values.any { it.equals(phrase(range), ignoreCase = true) }
        if (last != null && last.last < words.size && isOne(last)) return last
        for (first in words.indices) for (end in first until words.size) if (isOne(first..end)) return first..end
        return null
    }

    /**
     * What is picked after a tap on [word]: it alone, or with those [picked] and all between; an
     * end lets go, and inside only it stays.
     */
    fun tapped(word: Int, picked: IntRange?): IntRange? {
        val next = when {
            picked == null -> word..word
            word < picked.first -> word..picked.last
            word > picked.last -> picked.first..word
            picked.first == picked.last -> return null
            word == picked.first -> word + 1..picked.last
            word == picked.last -> picked.first until word
            else -> word..word
        }
        // A phrase cannot have a quote in it: the word alone.
        return if (phrase(next).contains('"')) word..word else next
    }

    companion object {
        private val unspaced = setOf(
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.THAI,
            Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
        )

        /** An accent or a vowel sign written after its letter is part of it. */
        private fun isMark(char: Char): Boolean = when (Character.getType(char)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt() -> true
            else -> false
        }

        /** Where each word is: between spaces or quotes, with a letter or a digit in it. */
        private fun chunks(text: String): List<IntRange> = Regex("[^\\s\"]+").findAll(text).flatMap { match ->
            if (match.value.codePoints().noneMatch { Character.UnicodeScript.of(it) in unspaced }) return@flatMap listOf(match.range)
            val breaks = BreakIterator.getWordInstance().apply { setText(match.value) }
            generateSequence(breaks.first() to breaks.next()) { (_, end) -> end to breaks.next() }
                .takeWhile { (_, end) -> end != BreakIterator.DONE }
                .map { (start, end) -> match.range.first + start until match.range.first + end }
                .toList()
        }.filter { range -> text.substring(range).codePoints().anyMatch(Character::isLetterOrDigit) }.toList()
    }
}
