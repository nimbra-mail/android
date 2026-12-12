package com.riangle.nimbra.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Drafts show only what was written, as the Mac's `own_part` cuts it (iOS: DraftPreviewTests). */
class DraftPreviewTest {
    @Test fun aReplyShowsWhatWasWrittenNotItsQuote() {
        val text = "Sounds good, see you then.\nLuan\n\nOn Fri, 27 Nov 2026 at 11:54, Kristina <kristina@example.com> wrote:\n> Lunch on Friday?"
        assertEquals("Sounds good, see you then.\nLuan", DraftPreview.ownPart(text))
        // Without a date the attribution has no "On ": the quote under it gives it away.
        assertEquals("Yes.", DraftPreview.ownPart("Yes.\nKristina wrote:\n> Lunch?"))
    }

    @Test fun aForwardOrAnOutlookQuoteIsCutToo() {
        assertEquals("FYI", DraftPreview.ownPart("FYI\n---------- Forwarded message ---------\nFrom: Ana"))
        assertEquals("See below.", DraftPreview.ownPart("See below.\n-----Original Message-----\nFrom: Jonah"))
    }

    @Test fun aPreviewOnOneLineIsCutAtTheSameMarks() {
        assertEquals("Sounds good.", DraftPreview.ownPart("Sounds good. On Fri, 27 Nov 2026 at 11:54, Kristina wrote: > Lunch?"))
        assertEquals("Yes.", DraftPreview.ownPart("Yes. Kristina wrote: > Lunch?"))
    }

    @Test fun aDraftWithNoQuoteIsUnchanged() {
        assertEquals("Hi Mira,\nThe deck is attached.", DraftPreview.ownPart("Hi Mira,\nThe deck is attached."))
        assertEquals("I wrote: three ideas", DraftPreview.ownPart("I wrote: three ideas"))
        assertEquals("", DraftPreview.ownPart(""))
    }
}
