package com.riangle.nimbra.model

import android.content.res.Resources
import android.icu.text.ListFormatter
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Words the model hands a screen to show: a string resource (with its arguments), or text
 * as it came (the engine's words, which are made to be shown). The screen resolves them, so
 * the model never needs a context and every string the app writes stays a resource.
 */
sealed interface Words {
    data class Resource(@param:StringRes val id: Int, val args: List<String> = emptyList()) : Words

    data class Verbatim(val text: String) : Words

    /**
     * A string resource whose last argument is a list, joined as the language joins one
     * ("a.net and b.net"): the names a server's certificate is for.
     */
    data class Listing(@param:StringRes val id: Int, val args: List<String>, val list: List<String>) : Words

    /** A plural whose argument is a list, joined as in [Listing], and its count how many it has. */
    data class Counted(@param:PluralsRes val id: Int, val list: List<String>) : Words

    /** A plural whose argument is how many. */
    data class Number(@param:PluralsRes val id: Int, val count: Int) : Words

    /** A string resource whose argument is other words ("The draft isn't saved: …"). */
    data class Because(@param:StringRes val id: Int, val why: Words) : Words

    /** A string resource whose argument is a day and time, as the phone writes one. */
    data class At(@param:StringRes val id: Int, val atMs: Long) : Words

    /** The text, for what is said outside a screen (an announcement). */
    fun resolve(resources: Resources): String = when (this) {
        is Resource -> resources.getString(id, *args.toTypedArray())
        is Verbatim -> text
        is Counted -> resources.getQuantityString(id, list.size, joined(list, resources.configuration.locales[0]))
        is Number -> resources.getQuantityString(id, count, count)
        is At -> resources.getString(id, time(atMs))
        is Because -> resources.getString(id, why.resolve(resources))
        is Listing -> resources.getString(id, *(args + joined(list, resources.configuration.locales[0])).toTypedArray())
    }

    companion object {
        /** A day and time in full: "Dec 26, 2026, 6:00 PM". */
        fun time(atMs: Long): String =
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()))

        /** A list as the language joins it: "a, b and c". */
        fun joined(list: List<String>, locale: java.util.Locale): String = ListFormatter.getInstance(locale).format(list)
    }
}
