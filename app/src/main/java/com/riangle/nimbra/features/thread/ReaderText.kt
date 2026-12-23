package com.riangle.nimbra.features.thread

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.riangle.nimbra.core.TextBlock
import com.riangle.nimbra.features.thread.web.MailNavigation
import com.riangle.nimbra.model.isNimbraLink

/**
 * A reader block's text with its spans: bold, italic, code and links (iOS: ReaderText). The
 * engine gives spans as UTF-8 byte offsets into the text; offsets outside it, or inside a
 * character, are left out rather than guessed. A tapped link goes to [open].
 */
object ReaderText {
    fun annotated(block: TextBlock, linkColor: Color, codeFamily: FontFamily? = null, open: (String) -> Unit = {}): AnnotatedString {
        val text = block.text
        val indexOfByte = byteIndex(text)
        val builder = AnnotatedString.Builder(text)
        for (span in block.spans) {
            if (span.start >= span.end) continue
            val start = indexOfByte[span.start.toInt()] ?: continue
            val end = indexOfByte[span.end.toInt()] ?: continue
            val style = SpanStyle(
                fontWeight = if (span.bold) FontWeight.SemiBold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                fontFamily = if (span.code) codeFamily ?: FontFamily.Monospace else null,
            )
            if (span.bold || span.italic || span.code) builder.addStyle(style, start, end)
            // Already limited to http, https and mailto by the engine; checked again here.
            val link = span.link
            if (link != null && (MailNavigation.leavesApp(link) || isNimbraLink(link))) {
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = link,
                        styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                        linkInteractionListener = { open(link) },
                    ),
                    start,
                    end,
                )
            }
        }
        return builder.toAnnotatedString()
    }

    /** The character index at each UTF-8 byte offset that starts a character (and at the end). */
    private fun byteIndex(text: String): Map<Int, Int> {
        val map = HashMap<Int, Int>(text.length + 1)
        var bytes = 0
        var index = 0
        while (index < text.length) {
            map[bytes] = index
            val code = text.codePointAt(index)
            bytes += when {
                code < 0x80 -> 1
                code < 0x800 -> 2
                code < 0x10000 -> 3
                else -> 4
            }
            index += Character.charCount(code)
        }
        map[bytes] = text.length
        return map
    }
}
