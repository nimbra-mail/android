package com.riangle.nimbra.features.inbox

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.model.GroupAsk
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.SenderGroupRef
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the question of a group's menu says. */
class SenderGroupDialogTest {
    private val ref = SenderGroupRef(ListingKey("g1", Mailbox.Trash), "news@shop.example.com")

    private fun saying(starred: Int) =
        GroupAsk.Kind.entries.filter { GroupAsk(it, ref, emptyList(), starred, more = false).saysStarred }

    @Test
    fun everyQuestionSaysHowManyAreStarred() {
        assertEquals(GroupAsk.Kind.entries.toList(), saying(starred = 2))
        assertEquals(emptyList<GroupAsk.Kind>(), saying(starred = 0))
    }
}
