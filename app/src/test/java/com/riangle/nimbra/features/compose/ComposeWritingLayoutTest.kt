package com.riangle.nimbra.features.compose

import org.junit.Assert.assertEquals
import org.junit.Test

/** How the composer shares its room between the address rows and the message (iOS: ComposeTests' layout tests). */
class ComposeWritingLayoutTest {
    @Test fun addressRowsTakeTheirNaturalHeightWhenThereIsRoom() {
        assertEquals(138f, ComposeWritingLayout(availableHeight = 600f, naturalFieldsHeight = 138f).fieldsHeight)
    }

    @Test fun addressRowsScrollToLeaveTheMessageRoomWithTheKeyboardUp() {
        val layout = ComposeWritingLayout(availableHeight = 260f, naturalFieldsHeight = 400f)
        assertEquals(100f, layout.fieldsHeight)
        assertEquals(160f, layout.availableHeight - layout.fieldsHeight)
    }

    @Test fun aShortScreenKeepsMostOfItsRoomForTheMessage() {
        assertEquals(56f, ComposeWritingLayout(availableHeight = 160f, naturalFieldsHeight = 400f).fieldsHeight, 0.001f)
        assertEquals(0f, ComposeWritingLayout(availableHeight = 0f).fieldsHeight)
    }

    /** Unmeasured, the rows may take all the room the message leaves them. */
    @Test fun withoutANaturalHeightTheRowsGetWhatTheMessageLeaves() {
        assertEquals(440f, ComposeWritingLayout(availableHeight = 600f).fieldsHeight)
    }
}
