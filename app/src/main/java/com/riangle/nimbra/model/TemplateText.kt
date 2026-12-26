package com.riangle.nimbra.model

/** A template's or a message's HTML as text on one line, without a web view: a row's preview, a name to offer. */
object TemplateText {
    /** The longest name the engine keeps. */
    const val NAME_LENGTH = 100

    private val listEnd = Regex("</li>\\s*</[uo]l>", RegexOption.IGNORE_CASE)
    private val item = Regex("</li>", RegexOption.IGNORE_CASE)
    private val line = Regex("<br\\s*/?>|</(div|p|h[1-6]|blockquote|pre|tr)>|<(ul|ol)[ >]", RegexOption.IGNORE_CASE)
    private val tag = Regex("<[^>]*>")
    private val space = Regex("[\\s\u00A0]+")
    private val twice = Regex("([.,:;!?…])[.,](?= |$)")
    private val entity = Regex("&(#x[0-9a-f]+|#[0-9]+|[a-z]+);", RegexOption.IGNORE_CASE)
    private val names = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")

    /** All of it, a list's items after commas. */
    fun of(html: String): String {
        val lists = html.replace(listEnd, ". ").replace(item, ", ")
        return decoded(lists.replace(line, " $0").replace(tag, "")).replace(space, " ").replace(twice, "$1").trim()
    }

    /** Its first line with something in it. */
    fun firstLine(html: String): String = html.replace(item, "\n").replace(line, "\n$0").split('\n')
        .firstNotNullOfOrNull { part -> of(part).ifEmpty { null } }.orEmpty()

    /** Nothing is written in it; a picture is something. */
    fun isBlank(html: String): Boolean = !html.contains("<img", ignoreCase = true) && of(html).isEmpty()

    private fun decoded(text: String): String = text.replace(entity) { match ->
        val code = match.groupValues[1].lowercase()
        val point = when {
            code.startsWith("#x") -> code.drop(2).toIntOrNull(16)
            code.startsWith("#") -> code.drop(1).toIntOrNull()
            else -> return@replace names[code] ?: match.value
        }
        if (point != null && Character.isValidCodePoint(point)) String(Character.toChars(point)) else match.value
    }
}
