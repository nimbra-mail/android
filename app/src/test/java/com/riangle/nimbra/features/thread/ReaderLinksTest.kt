package com.riangle.nimbra.features.thread

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import com.riangle.nimbra.core.BlockKind
import com.riangle.nimbra.core.TextBlock
import com.riangle.nimbra.core.TextSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Links in the reader, which shows plain text mail too: what the engine found is what is tapped. */
class ReaderLinksTest {
    private fun links(link: String, opened: MutableList<String> = mutableListOf()): List<LinkAnnotation.Clickable> {
        val text = "é see $link"
        val start = "é see ".toByteArray().size
        val span = TextSpan(start.toUInt(), text.toByteArray().size.toUInt(), false, false, false, link)
        val block = TextBlock(BlockKind.Paragraph, 0u, text, listOf(span))
        val shown = ReaderText.annotated(block, Color.Red) { opened += it }
        return shown.getLinkAnnotations(0, shown.length).map {
            assertEquals(link, shown.text.substring(it.start, it.end))
            it.item as LinkAnnotation.Clickable
        }
    }

    @Test fun aLinkToAnEmailIsTappedWithItsWholeAddress() {
        for (link in listOf("nimbra://message/%3Ca@x.test%3E", "nimbra:message/a@x.test", "https://nimbra.me")) {
            val opened = mutableListOf<String>()
            val found = links(link, opened).single()
            found.linkInteractionListener!!.onClick(found)
            assertEquals(listOf(link), opened)
        }
    }

    @Test fun otherSchemesAreOnlyText() {
        for (link in listOf("javascript:alert(1)", "file:///etc/hosts", "intent://x", "nimbra-sig:a")) assertTrue(link, links(link).isEmpty())
    }

    @Test fun filesAboveTheTextFoldPastTheFirstFew() {
        assertEquals(5, shownFiles(5, above = false, all = false))
        assertEquals(2, shownFiles(5, above = true, all = false))
        assertEquals(5, shownFiles(5, above = true, all = true))
        assertEquals(2, shownFiles(2, above = true, all = false))
    }
}
