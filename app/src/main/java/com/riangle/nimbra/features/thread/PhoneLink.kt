package com.riangle.nimbra.features.thread

import java.net.URLDecoder

/**
 * A phone number a mail links to (`tel:` or `sms:`), checked before it is shown (iOS:
 * PhoneLink). What it opens is made again from the number alone, so it calls what the person
 * was shown and nothing more: a text's words and an extension written beside the number are
 * left out.
 */
data class PhoneLink(
    val action: Action,
    /** As the link writes it, percent-decoded, with the spaces and dashes it has. */
    val number: String,
    /** The number alone, as it is dialled. */
    val dialled: String,
) {
    enum class Action { Call, Message }

    companion object {
        /**
         * Null for anything but a plain number: a code with `*` or `#` can change the phone's
         * settings (call forwarding), and letters or invisible characters can hide what is called.
         */
        fun of(link: String): PhoneLink? {
            val action = when (link.substringBefore(':', "").lowercase()) {
                "tel" -> Action.Call
                "sms" -> Action.Message
                else -> return null
            }
            // What follows is not the number: `;ext=`, `?body=`, and `&body=` as older links have it.
            val written = link.substringAfter(':').removePrefix("//").takeWhile { it !in ";?&" }
            // A form's decoding, which would read a plus as a space.
            val number = runCatching { URLDecoder.decode(written.replace("+", "%2B"), "UTF-8") }.getOrNull()?.trim() ?: return null
            val dialled = StringBuilder()
            for (character in number) {
                when (character) {
                    in '0'..'9' -> dialled.append(character)
                    '+' -> if (dialled.isEmpty()) dialled.append(character) else return null
                    // A pause before a conference's code. In a text it would be a second person.
                    ',' -> if (action == Action.Call && dialled.isNotEmpty()) dialled.append(character) else return null
                    ' ', '\u00A0', '-', '.', '(', ')', '/' -> Unit
                    else -> return null
                }
            }
            // Longer than any number with its code: it would not be shown whole.
            if (dialled.count { it in '0'..'9' } < 3 || number.length > 40) return null
            return PhoneLink(action, number, dialled.toString())
        }
    }
}
