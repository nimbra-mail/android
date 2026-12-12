package com.riangle.nimbra.model

/**
 * What a draft in Drafts shows: only what the user wrote, without the message it quotes, as
 * the Mac's `own_part` cuts it. The text kept, edited and sent never changes; this is only
 * what its row says. (iOS: DraftPreview.swift.)
 */
object DraftPreview {
    /**
     * [text] up to its quote: the first line that starts with ">", is "On … wrote:", is
     * "X wrote:" followed by a quoted line, mentions "Forwarded message", or starts with
     * "-----Original Message". A preview flattened to one line is cut at the same marks.
     * Unchanged when no quote is found.
     */
    fun ownPart(text: String): String {
        val lines = text.split("\r\n", "\n", "\r")
        if (lines.size > 1) {
            for ((index, raw) in lines.withIndex()) {
                val line = raw.trim()
                val next = lines.getOrNull(index + 1)?.trim().orEmpty()
                if (line.startsWith(">") ||
                    (line.endsWith("wrote:") && (line.startsWith("On ") || next.startsWith(">"))) ||
                    line.contains("Forwarded message") ||
                    line.startsWith("-----Original Message")
                ) {
                    return lines.take(index).joinToString("\n").trim()
                }
            }
            return text
        }
        // One line, as a list's preview usually is: the earliest mark wins.
        val cut = marks.mapNotNull { it.find(text)?.range?.first }.minOrNull() ?: return text
        return text.substring(0, cut).trim()
    }

    private val marks = listOf(
        Regex("""(^|\s)On\s.{1,300}?\swrote:"""),
        // "Kristina wrote: >": a name of up to four capitalised words, then the quote.
        Regex("""(^|\s)\p{Lu}[^\s.!?]*(\s\p{Lu}[^\s.!?]*){0,3}\swrote:\s*>"""),
        Regex("""-*\s*Forwarded message"""),
        Regex("""-----Original Message"""),
        Regex("""(^|\s)>\s"""),
    )
}
