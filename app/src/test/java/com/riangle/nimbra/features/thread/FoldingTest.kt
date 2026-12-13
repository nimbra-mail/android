package com.riangle.nimbra.features.thread

import com.riangle.nimbra.model.FakeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a conversation folds when it opens (iOS: ParityDesignTests' folding). */
class FoldingTest {
    @Test fun aConversationOpensOnItsUnreadMessages() {
        var messages = listOf("a", "b", "c", "d").map { FakeEngine.message(it) }
        // Nothing new: the latest alone, as before.
        assertTrue(Folding.opening(messages).isEmpty())
        assertEquals(setOf("d"), Folding.open(messages, Folding.opening(messages), latestFolded = false))
        // B and C came since it was read: they open with the latest; A stays a line.
        messages = messages.mapIndexed { index, message -> if (index > 0) message.copy(unread = true) else message }
        assertEquals(setOf("b", "c"), Folding.opening(messages))
        assertEquals(setOf("b", "c", "d"), Folding.open(messages, Folding.opening(messages), latestFolded = false))
        // Each still folds by hand, the latest too.
        assertEquals(setOf("c"), Folding.open(messages, setOf("c"), latestFolded = true))
        // A message alone has nothing to fold.
        assertTrue(Folding.opening(listOf(messages[1])).isEmpty())
    }

    @Test fun unreadMessagesStayOutOfTheHiddenMiddle() {
        val ids = listOf("a", "b", "c", "d", "e", "f", "g")
        val read = ids.map { FakeEngine.message(it) }
        // Nothing new: all but the oldest and the last two hide.
        val nothingNew = Folding.open(read, Folding.opening(read), latestFolded = false)
        assertEquals(1..4, Folding.hidden(read, nothingNew, revealed = false))
        // D and on came since: only B and C hide, and D opens below the line.
        val messages = read.mapIndexed { index, message -> if (index >= 3) message.copy(unread = true) else message }
        val open = Folding.open(messages, Folding.opening(messages), latestFolded = false)
        assertEquals(1..2, Folding.hidden(messages, open, revealed = false))
        assertTrue("d" in open)
        // C new too: one message left would not fold, so nothing hides.
        val more = read.mapIndexed { index, message -> if (index >= 2) message.copy(unread = true) else message }
        assertTrue(Folding.hidden(more, Folding.open(more, Folding.opening(more), latestFolded = false), revealed = false).isEmpty())
    }

    @Test fun theSampleLaunchPlanOpensOnWhatIsNew() {
        val launch = com.riangle.nimbra.model.SampleData.mail().first { it.row.id == "launch" }.thread.messages
        assertEquals(setOf(launch[1].messageId), Folding.opening(launch))
    }
}
