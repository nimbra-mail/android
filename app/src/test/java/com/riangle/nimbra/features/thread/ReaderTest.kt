package com.riangle.nimbra.features.thread

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import com.riangle.nimbra.core.BlockKind
import com.riangle.nimbra.core.TextBlock
import com.riangle.nimbra.core.TextSpan
import com.riangle.nimbra.model.FakeEngine.Companion.message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reader's spans and the conversation's folding (iOS: ReadingTests). */
class ReaderTest {
    @Test fun spansAreUtf8OffsetsAndLinksStayWebOrMail() {
        // "Kovač" has a two-byte letter: "wrote" starts at byte 12, not character 11.
        val text = "Mira Kovač wrote here"
        val block = TextBlock(BlockKind.Paragraph, 0u, text, listOf(
            TextSpan(12u, 17u, true, false, false, null),
            TextSpan(18u, 22u, false, false, false, "https://example.com"),
            TextSpan(0u, 4u, false, false, false, "javascript:alert(1)"),
            TextSpan(5u, 200u, true, false, false, null),
            // Inside "č": left out.
            TextSpan(9u, 10u, true, false, false, null),
        ))
        val annotated = ReaderText.annotated(block, Color.Blue)
        assertEquals(text, annotated.text)
        val bold = annotated.spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }.map { text.substring(it.start, it.end) }
        assertEquals(listOf("wrote"), bold)
        val links = annotated.getLinkAnnotations(0, text.length)
        assertEquals(1, links.size)
        assertEquals("https://example.com", (links.first().item as LinkAnnotation.Clickable).tag)
        assertEquals("here", text.substring(links.first().start, links.first().end))
    }

    @Test fun earlierMessagesFoldAndOpenOneByOne() {
        val messages = listOf("a", "b", "c", "d").map { message(it) }
        assertTrue(Folding.open(messages, emptySet(), latestFolded = true).isEmpty())
        assertEquals(setOf("b"), Folding.open(messages, setOf("b"), latestFolded = true))
        assertEquals(setOf("b", "d"), Folding.open(messages, setOf("b"), latestFolded = false))
        assertTrue(Folding.open(emptyList(), emptySet(), latestFolded = false).isEmpty())
        // A message alone does not fold.
        assertEquals(setOf("a"), Folding.open(messages.take(1), emptySet(), latestFolded = true))
        assertEquals(listOf("d", "c", "b", "a"), Folding.ordered(messages, newestFirst = true).map { it.messageId })
    }
}
