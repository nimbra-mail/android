package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The desktop features brought over: Find related, Search's Trash and Spam, where a search
 * result is, and Add to Calendar's reading of an invitation (iOS: DesktopParityTests).
 */
class DesktopParityTest {
    private val own = { address: String -> address.lowercase() == "me@example.com" }

    // Find related (desktop `finder::related_query`)

    @Test fun relatedMailIsFoundByTheSender() {
        val person = RelatedMail.person("ana@example.com", listOf("me@example.com"), own)
        assertEquals("ana@example.com", person)
        assertEquals("from:ana@example.com", RelatedMail.From.query(person, "Lunch"))
        assertEquals("with:ana@example.com", RelatedMail.With.query(person, "Lunch"))
    }

    @Test fun aThreadTheUserWroteLastIsAboutWhomItWentTo() {
        assertEquals("bo@example.com", RelatedMail.person("Me@Example.com", listOf("me@example.com", "bo@example.com"), own))
        val alone = RelatedMail.person("me@example.com", listOf("me@example.com"), own)
        assertNull(alone)
        assertNull(RelatedMail.From.query(alone, "Note to self"))
        assertNull(RelatedMail.With.query(" ", ""))
    }

    @Test fun aSubjectSearchLeavesOutReplyMarksAndTakesEachWord() {
        assertEquals(
            "subject:Q4 subject:launch subject:plan subject:final",
            RelatedMail.Subject.query(null, "RE: Fwd: AW: Q4 launch plan, \"final\""),
        )
        assertEquals("Plan: Q3/Q4", RelatedMail.topic("Re[2]: Plan: Q3/Q4"))
        assertEquals("Meeting: Tuesday", RelatedMail.topic("Meeting: Tuesday"))
        assertNull(RelatedMail.Subject.query(null, "Re: "))
        // At most eight words.
        val long = (1..12).joinToString(" ") { "w$it" }
        assertEquals(8, RelatedMail.Subject.query(null, long)?.split(" ")?.size)
    }

    @Test fun aLongAddressIsCutInItsNameAndKeepsItsDomain() {
        assertEquals("ana@example.com", RelatedMail.shown("ana@example.com"))
        val shown = RelatedMail.shown("notifications+very-long-tracking-tag@github.com")
        assertEquals("notifications+very-l…@github.com", shown)
        assertEquals(RelatedMail.SHOWN_LENGTH, shown.length)
        val domain = "a@mail.an-extraordinarily-long-company-domain.example"
        assertEquals(RelatedMail.SHOWN_LENGTH, RelatedMail.shown(domain).length)
        assertTrue(RelatedMail.shown(domain).endsWith("…"))
    }

    @Test fun findRelatedOpensSearchInTheThreadsAccount() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail, imap)))
        val ben = row("t1").copy(sender = "Ben", senderAddress = "ben@example.com")
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(ben)
        val model = AreaEngine.model(engine, this)
        model.start()
        model._state.value = model.state.value.copy(
            accountId = "g1",
            listings = model.state.value.listings + (ListingKey("i1", Mailbox.Inbox) to Listing(listOf(ben))),
        )
        model.findRelated(RelatedMail.From, ThreadKey("i1", "t1"))
        assertEquals("from:ben@example.com", model.state.value.search.request?.query)
        assertEquals("i1", model.state.value.searchedAccount)

        model.find("from:ben@example.com")
        assertTrue("search from:ben@example.com" in engine.base.calls)
        // Search took it in; closed, it goes back to the account shown.
        model.takeSearchRequest()
        assertNull(model.state.value.search.request)
        model.endRelatedSearch()
        assertEquals("g1", model.state.value.searchedAccount)
    }

    @Test fun findRelatedInTheAccountShownKeepsIt() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = AreaEngine.model(engine, this)
        model.start()
        model.findRelated(RelatedMail.Subject, ThreadKey("i1", "t1"))
        assertEquals("subject:t1", model.state.value.search.request?.query)
        assertNull(model.state.value.search.account)
        // The same search asked for again runs again.
        val first = model.state.value.search.request
        model.findRelated(RelatedMail.Subject, ThreadKey("i1", "t1"))
        assertFalse(first == model.state.value.search.request)
    }

    // Trash and Spam (`in:anywhere`)

    @Test fun theTrashAndSpamSwitchAddsInAnywhereOnce() {
        assertEquals("x11 in:anywhere", SearchAnywhere.query("x11", anywhere = true))
        assertEquals("x11 IN:anywhere", SearchAnywhere.query("x11 IN:anywhere", anywhere = true))
        assertEquals("x11", SearchAnywhere.query("x11", anywhere = false))
        assertTrue(SearchAnywhere.isIn("from:ana In:Anywhere"))
        assertFalse(SearchAnywhere.isIn("anywhere"))
    }

    @Test fun searchAsksTheServerWithInAnywhereWhenTheSwitchIsOn() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        val model = AreaEngine.model(engine, this)
        model.start()
        model.find("launch", SearchFilters(anywhere = true))
        assertTrue("search launch in:anywhere" in engine.base.calls)
        model.find("launch")
        assertTrue("search launch" in engine.base.calls)
    }

    // Where a search result is (desktop `list::mailbox_of`)

    @Test fun aResultSaysWhereItIs() {
        assertNull(foundMailbox(emptyList()))
        assertEquals(Mailbox.Trash, foundMailbox(listOf("INBOX", "TRASH")))
        assertEquals(Mailbox.Spam, foundMailbox(listOf("SPAM")))
        assertEquals(Mailbox.Inbox, foundMailbox(listOf("INBOX", "Label_1")))
        assertEquals(Mailbox.Drafts, foundMailbox(listOf("DRAFT")))
        assertEquals(Mailbox.Sent, foundMailbox(listOf("SENT", "Label_1")))
        assertEquals(Mailbox.Done, foundMailbox(listOf("Label_1")))
        assertEquals(Mailbox.Trash, row("t", labels = listOf("TRASH")).place)
    }

    // Add to Calendar

    @Test fun anInvitationIsReadForItsEvent() {
        val ics = listOf(
            "BEGIN:VCALENDAR", "METHOD:REQUEST", "BEGIN:VEVENT",
            "DTSTART:20261214T200000Z", "DTEND:20261214T220000Z",
            "SUMMARY:Offsite dinner\\, team", "LOCATION:Alfama\\; Lisbon",
            "DESCRIPTION:Dinner at eight.\\nBring", "  a jacket.",
            "URL:https://example.com/dinner",
            "BEGIN:VALARM", "DESCRIPTION:Reminder", "END:VALARM",
            "END:VEVENT", "END:VCALENDAR",
        ).joinToString("\r\n")
        val invite = CalendarInvite.parse(ics)
        assertNotNull(invite)
        invite!!
        assertEquals("Offsite dinner, team", invite.title)
        assertEquals("Alfama; Lisbon", invite.location)
        assertEquals("Dinner at eight.\nBring a jacket.", invite.notes)
        assertEquals("https://example.com/dinner", invite.url)
        assertEquals(1_797_278_400_000L, invite.startMs)
        assertEquals(2 * 60 * 60 * 1000L, invite.endMs - invite.startMs)
        assertFalse(invite.isAllDay)
    }

    @Test fun anInvitationForWholeDaysEndsOnItsLastDay() {
        val zone = ZoneId.of("Europe/Lisbon")
        val ics = "BEGIN:VEVENT\nDTSTART;VALUE=DATE:20261224\nDTEND;VALUE=DATE:20261226\nSUMMARY:Holidays\nEND:VEVENT"
        val invite = CalendarInvite.parse(ics, zone)!!
        assertTrue(invite.isAllDay)
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 24), day(invite.startMs))
        assertEquals(1L, ChronoUnit.DAYS.between(day(invite.startMs), day(invite.endMs)))
    }

    @Test fun anInvitationInAZoneOrWithADurationIsRead() {
        val ics = "BEGIN:VEVENT\nDTSTART;TZID=\"Europe/Lisbon\":20260701T090000\nDURATION:PT1H30M\nSUMMARY:Standup\nEND:VEVENT"
        val invite = CalendarInvite.parse(ics)!!
        // 9:00 in Lisbon in July is 8:00 UTC.
        assertEquals(1_782_892_800_000L, invite.startMs)
        assertEquals(90 * 60 * 1000L, invite.endMs - invite.startMs)
        // A link that is not the web's is left out.
        assertNull(CalendarInvite.parse("BEGIN:VEVENT\nDTSTART:20260701T090000Z\nURL:javascript:alert(1)\nEND:VEVENT")?.url)
    }

    @Test fun aFileWithoutAnEventIsNoInvitation() {
        assertNull(CalendarInvite.parse("BEGIN:VCALENDAR\nEND:VCALENDAR"))
        assertNull(CalendarInvite.parse("not a calendar"))
        assertNull(CalendarInvite.parse("BEGIN:VEVENT\nDTSTART:soon\nEND:VEVENT"))
        assertTrue(CalendarInvite.isInvite("invite.ics", "application/octet-stream"))
        assertTrue(CalendarInvite.isInvite("invite", "text/calendar; method=REQUEST"))
        assertFalse(CalendarInvite.isInvite("plan.pdf", "application/pdf"))
    }

    @Test fun anInvitationThatIsNotUtf8IsReadAsLatin1() {
        val bytes = "BEGIN:VEVENT\nDTSTART:20260701T090000Z\nSUMMARY:Café\nEND:VEVENT".toByteArray(Charsets.ISO_8859_1)
        assertEquals("Café", CalendarInvite.parse(CalendarInvite.decoded(bytes))?.title)
    }

    @Test fun theSampleInviteIsReadForTheOffsiteDinner() {
        val engine = SampleEngine()
        val bytes = engine.downloadAttachment(SampleData.work.id, "m", "Offsite-dinner.ics")
        val invite = CalendarInvite.parse(CalendarInvite.decoded(bytes))!!
        assertEquals("Offsite dinner", invite.title)
        assertEquals("Alfama, Lisbon", invite.location)
        assertEquals(2 * 60 * 60 * 1000L, invite.endMs - invite.startMs)
    }
}
