package com.riangle.nimbra.model

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * A signature's HTML read as text (iOS: `SignatureHTML.swift`): what the text editor keeps
 * (bold, italic, underline and links, line by line), whether it keeps all of it, and the text
 * the preview shows. Anything more (images, tables, lists) is edited as HTML. The engine cleans
 * what is kept, so this only has to be faithful, not safe.
 */
object SignatureHTML {
    /** Text read from HTML, and whether the text editor keeps all of it. */
    data class Parsed(val text: AnnotatedString, val isComplete: Boolean)

    private val blockLike = setOf("ul", "ol", "li", "table", "tr", "blockquote", "h1", "h2", "h3", "pre", "hr")

    /**
     * The HTML's text with its bold, italic, underline and links ([link] styles a link). For the
     * preview ([preview]), lists get bullets and images a placeholder ([image] words it, with the
     * picture's description when it has one), as on the Mac.
     */
    fun text(
        html: String,
        preview: Boolean = false,
        link: SpanStyle = SpanStyle(textDecoration = TextDecoration.Underline),
        image: (alt: String) -> String = { if (it.isEmpty()) "Image" else "Image: $it" },
    ): Parsed {
        var isComplete = true
        var bold = 0
        var italic = 0
        var underline = 0
        val links = mutableListOf<String?>()
        // A line ends before the next text, not at once: `<div>a</div><div>b</div>` is two lines.
        var pendingBreak = false
        val text = buildAnnotatedString {
            fun add(string: String) {
                if (string.isEmpty()) return
                if (pendingBreak && length > 0) append("\n")
                pendingBreak = false
                val style = SpanStyle(
                    fontWeight = if (bold > 0) FontWeight.Bold else null,
                    fontStyle = if (italic > 0) FontStyle.Italic else null,
                    textDecoration = if (underline > 0) TextDecoration.Underline else null,
                )
                val href = links.lastOrNull { it != null }
                if (href != null) {
                    withLink(LinkAnnotation.Url(href, TextLinkStyles(style.merge(link)))) { append(string) }
                } else {
                    pushStyle(style)
                    append(string)
                    pop()
                }
            }

            fun lineBreak() {
                if (pendingBreak) append("\n")
                pendingBreak = true
            }

            for (token in tokens(html)) {
                when (token) {
                    is Token.Text -> add(collapsingSpace(decode(token.text)))
                    is Token.Open -> when (token.name) {
                        "b", "strong" -> bold++
                        "i", "em" -> italic++
                        "u" -> underline++
                        "a" -> links += token.attributes["href"]?.let(::safeUrl)
                        "br" -> lineBreak()
                        "div", "p" -> if (length > 0) pendingBreak = true
                        "span", "font" -> Unit
                        "li" -> {
                            isComplete = false
                            if (length > 0) pendingBreak = true
                            if (preview) add("• ")
                        }
                        "img" -> {
                            isComplete = false
                            if (preview) add(image(decode(token.attributes["alt"].orEmpty())))
                        }
                        else -> {
                            isComplete = false
                            if (token.name in blockLike && length > 0) pendingBreak = true
                        }
                    }
                    is Token.Close -> when (token.name) {
                        "b", "strong" -> bold = maxOf(0, bold - 1)
                        "i", "em" -> italic = maxOf(0, italic - 1)
                        "u" -> underline = maxOf(0, underline - 1)
                        "a" -> links.removeLastOrNull()
                        "div", "p" -> pendingBreak = true
                        else -> if (token.name in blockLike) pendingBreak = true
                    }
                }
            }
        }
        return Parsed(text, isComplete)
    }

    /**
     * A link as typed: an address becomes `mailto:`, anything without a scheme `https://`. Only
     * http, https and mailto, as the engine keeps.
     */
    fun link(typed: String): String? {
        val trimmed = typed.trim()
        if (trimmed.isEmpty()) return null
        if ('@' in trimmed && '/' !in trimmed && !trimmed.lowercase().startsWith("mailto:")) return safeUrl("mailto:$trimmed")
        if (!Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(trimmed)) return safeUrl("https://$trimmed")
        return safeUrl(trimmed)
    }

    private fun safeUrl(string: String): String? {
        val trimmed = string.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val scheme = trimmed.substringBefore(':', "").lowercase()
        return trimmed.takeIf { scheme in setOf("http", "https", "mailto") }
    }

    // Tokens

    private sealed interface Token {
        data class Text(val text: String) : Token
        data class Open(val name: String, val attributes: Map<String, String>) : Token
        data class Close(val name: String) : Token
    }

    /** Splits HTML into text and tags, dropping comments and what scripts and styles hold. */
    private fun tokens(html: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var rest = html
        var skipping: String? = null
        while (rest.isNotEmpty()) {
            val start = rest.indexOf('<')
            if (start < 0) {
                if (skipping == null) tokens += Token.Text(rest)
                break
            }
            if (start > 0 && skipping == null) tokens += Token.Text(rest.substring(0, start))
            rest = rest.substring(start)
            if (rest.startsWith("<!--")) {
                val end = rest.indexOf("-->")
                rest = if (end < 0) "" else rest.substring(end + 3)
                continue
            }
            val end = rest.indexOf('>')
            if (end < 0) break
            val inside = rest.substring(1, end).trim()
            rest = rest.substring(end + 1)
            if (inside.startsWith("/")) {
                val name = inside.drop(1).trim().lowercase()
                if (skipping == name) {
                    skipping = null
                    continue
                }
                if (skipping == null) tokens += Token.Close(name)
                continue
            }
            if (skipping != null || inside.startsWith("!")) continue
            val name = inside.takeWhile { !it.isWhitespace() && it != '/' }.lowercase()
            if (name == "script" || name == "style") {
                skipping = name
                continue
            }
            tokens += Token.Open(name, attributes(inside.drop(name.length)))
        }
        return tokens
    }

    private val attribute = Regex("""([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")

    /** A tag's attributes, names in lower case and values decoded. */
    private fun attributes(string: String): Map<String, String> =
        attribute.findAll(string).associate { match ->
            val (name, double, single, bare) = match.destructured
            name.lowercase() to decode(double.ifEmpty { single.ifEmpty { bare } })
        }

    private fun collapsingSpace(string: String) = string.replace(Regex("\\s+"), " ")

    // Entities

    private val named = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "#39" to "'", "nbsp" to " ")

    fun decode(string: String): String {
        if ('&' !in string) return string
        return Regex("&(#[0-9]+|#[xX][0-9A-Fa-f]+|[A-Za-z]+);").replace(string) { match ->
            val entity = match.groupValues[1]
            named[entity] ?: run {
                val number = when {
                    entity.startsWith("#x") || entity.startsWith("#X") -> entity.drop(2).toIntOrNull(16)
                    entity.startsWith("#") -> entity.drop(1).toIntOrNull()
                    else -> null
                }
                number?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: match.value
            }
        }
    }

    fun escape(string: String, quotes: Boolean = false): String {
        val escaped = string.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return if (quotes) escaped.replace("\"", "&quot;") else escaped
    }
}
