package com.riangle.nimbra.model

import com.riangle.nimbra.model.FilterField.Attachment
import com.riangle.nimbra.model.FilterField.From
import com.riangle.nimbra.model.FilterField.Subject
import com.riangle.nimbra.model.FilterField.To
import com.riangle.nimbra.model.FilterField.Without
import com.riangle.nimbra.model.FilterField.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A filter's search as lines and back, and a subject's words to tap (iOS: FilterSearchTests). */
class FilterSearchTest {
    private fun line(field: FilterField, vararg values: String) = FilterLine(field, values.toList())

    /** [query] reads as [lines], which write it back the same. */
    private fun same(query: String, vararg lines: FilterLine) {
        assertEquals(query, lines.toList(), FilterSearch.read(query))
        assertEquals(query, FilterSearch.write(lines.toList()))
    }

    @Test fun whatASearchSaysIsReadAndWrittenBackTheSame() {
        same("from:ana@example.com", line(From, "ana@example.com"))
        same("from:@example.com OR from:ana@example.org", line(From, "@example.com", "ana@example.org"))
        same("to:team@example.com subject:invoice", line(To, "team@example.com"), line(Subject, "invoice"))
        same("subject:invoice OR subject:receipt subject:december", line(Subject, "invoice", "receipt"), line(Subject, "december"))
        same("from:\"Mira Kovač\" OR from:example.org", line(From, "Mira Kovač", "example.org"))
        same("subject:\"été à la mer\" réunion", line(Subject, "été à la mer"), line(Words, "réunion"))
        same("invoice OR \"order 2041\" has:attachment", line(Words, "invoice", "order 2041"), line(Attachment))
        same("parcel -late -\"no signature\"", line(Words, "parcel"), line(Without, "late", "no signature"))
        same("newer_than:7d in:work from:ana", line(Words, "newer_than:7d"), line(Words, "in:work"), line(From, "ana"))
        same("from:a OR subject:b", line(Words, "from:a", "subject:b"))
        same("-from:ana invoice", line(Words, "-from:ana"), line(Words, "invoice"))
        same("-a OR -\"b c\"", line(Words, "-a", "-\"b c\""))
        same("in:\"Work/Old mail\" OR subject:\"a b\"", line(Words, "in:\"Work/Old mail\"", "subject:\"a b\""))
        same("is:unread http://example.com 10:30", line(Words, "is:unread"), line(Words, "http://example.com"), line(Words, "10:30"))
        same("category:promotions list:news", line(Words, "category:promotions"), line(Words, "list:news"))
    }

    @Test fun wordsInQuotesThatWouldReadAsSomethingElseStayInQuotes() {
        same("\"-5\" \"OR\" \"from:ana\"", line(Words, "\"-5\""), line(Words, "\"OR\""), line(Words, "\"from:ana\""))
        same("from:\"-x\" subject:re:x subject:\"to:x\"", line(From, "-x"), line(Subject, "re:x"), line(Subject, "to:x"))
        same("\"from:ana lee\" x", line(Words, "\"from:ana lee\""), line(Words, "x"))
        same("-\"from:ana\"", line(Without, "from:ana"))
    }

    @Test fun oddSpellingsKeepTheirMeaning() {
        // Each with the same meaning, written the one way.
        for ((query, written) in listOf(
            "  FROM:Ana   from:\"bo\" " to "from:Ana from:bo",
            "a AND b" to "a b",
            "OR a OR OR b OR" to "a OR b",
            "from: a" to "a",
            "a OR from: b" to "a OR b",
            "\"\" a" to "a",
            "-a b -\"c\"" to "-a -c b",
            "has:attachments has:attachment" to "has:attachment",
            "from:a OR from:a" to "from:a",
            "from:\"never closed" to "from:\"never closed\"",
            "\"a\"b" to "a b",
            "from:\" a\"" to "from:\" a\"",
            "ab\"c d" to "ab\"c d",
            "- a" to "\"-\" a",
            "--a" to "-\"-a\"",
        )) {
            assertEquals(query, written, FilterSearch.write(FilterSearch.read(query)))
            assertEquals(query, FilterSearch.read(query), FilterSearch.read(written))
        }
        assertTrue(FilterSearch.read("").isEmpty())
    }

    @Test fun aDateInWordsIsOneValue() {
        assertEquals(listOf(line(Words, "since:\"15 March 2026\""), line(Words, "x")), FilterSearch.read("since:15 March 2026 x"))
        assertEquals(listOf(line(Words, "after:\"Mar 2026\"")), FilterSearch.read("after:Mar 2026"))
        same("after:2026 march", line(Words, "after:2026"), line(Words, "march"))
    }

    @Test fun whatIsTypedBecomesValues() {
        assertEquals(listOf("a@example.com", "b"), FilterSearch.values(From, " a@example.com ,b, ,b"))
        assertEquals(listOf("invoice", "order 2041"), FilterSearch.values(Subject, "invoice OR \"order  2041\""))
        assertEquals(listOf("one, two", "three"), FilterSearch.values(Words, "\"one, two\", three"))
        assertEquals(listOf("\"-5\""), FilterSearch.values(Words, "\"-5\""))
        // A quote never closed is left out, and does not hide the comma.
        assertEquals(listOf("5 inch", "b"), FilterSearch.values(Subject, "5\" inch, b"))
        assertEquals(listOf("ORder"), FilterSearch.values(Subject, "ORder"))
        assertEquals(listOf("newer_than:7d", "-from:ana"), FilterSearch.values(Words, "newer_than:7d, -from:ana"))
        assertEquals(listOf("@example.com"), FilterSearch.values(From, "@example.com"))
        // Several words are one value only where a name or a subject goes.
        for (key in listOf("from", "to", "cc", "bcc", "subject")) assertEquals(listOf("$key:\"Mira Lee\""), FilterSearch.values(Words, "$key:Mira Lee"))
        assertEquals(listOf("is:unread invoice"), FilterSearch.values(Words, "is:unread invoice"))
        same("is:unread invoice", line(Words, "is:unread"), line(Words, "invoice"))
        assertEquals("is:unread invoice", FilterSearch.write(listOf(line(Words, "is:unread invoice"))))
        assertTrue(FilterSearch.values(Words, " , \"\" ").isEmpty())
    }

    @Test fun whatIsTypedIsQuotedWhenItMustBe() {
        assertEquals("subject:\"to:do\" subject:re:do subject:\"-5\" \"two words\"", FilterSearch.write(listOf(
            line(Subject, "to:do"), line(Subject, "re:do"), line(Subject, "-5"), line(Words, "two words"), line(From), line(Without),
        )))
    }

    @Test fun theLengthIsTheEnginesInBytes() {
        assertFalse(FilterSearch.isTooLong("a".repeat(500)))
        assertTrue(FilterSearch.isTooLong("é".repeat(251)))
    }

    // A subject's words

    private fun SubjectWords.after(vararg taps: Int): String? =
        taps.fold(null as IntRange?) { picked, word -> tapped(word, picked) }?.let(::phrase)

    @Test fun wordsTappedStaySideBySide() {
        val subject = SubjectWords("Re: Fwd: Q4 launch plan, final review!")
        assertEquals(listOf("Q4", "launch", "plan,", "final", "review!"), subject.words)
        assertEquals("plan", subject.after(2))
        assertEquals("plan, final", subject.after(2, 3))
        assertEquals("Q4 launch plan, final", subject.after(3, 0))
        assertEquals("launch plan, final review", subject.after(0, 4, 0))
        assertEquals("Q4 launch plan, final", subject.after(0, 4, 4))
        assertEquals("plan", subject.after(0, 4, 2))
        assertNull(subject.after(1, 1))
    }

    @Test fun thePhraseTakenIsFoundBackInTheSubject() {
        val subject = SubjectWords("Your parcel: your parcel (2)")
        assertEquals(1..1, subject.picked(listOf("other", "PARCEL")))
        // The same word twice: the one that was tapped.
        assertEquals(3..3, subject.picked(listOf("parcel"), last = 3..3))
        assertEquals(0..1, subject.picked(listOf("your parcel")))
        assertNull(subject.picked(listOf("your letter")))
        assertNull(subject.picked(listOf("your letter"), last = 9..9))
    }

    @Test fun quotesInASubjectAreNeverInAPhrase() {
        val subject = SubjectWords("The \"big one\" is here")
        assertEquals(listOf("The", "big", "one", "is", "here"), subject.words)
        assertEquals("big one", subject.after(1, 2))
        assertEquals("is", subject.after(1, 3))
    }

    @Test fun aSubjectWithoutSpacesIsSplitInWords() {
        val subject = SubjectWords("Re: 請求書のお知らせ 2041")
        assertTrue(subject.words.toString(), subject.words.size > 2)
        assertEquals("請求書のお知らせ 2041", subject.phrase(subject.words.indices))
        val two = subject.tapped(1, 0..0)!!
        assertTrue("請求書のお知らせ".startsWith(subject.phrase(two)))
    }

    @Test fun aSubjectWithNothingToTapHasNoWords() {
        assertTrue(SubjectWords("").words.isEmpty())
        assertTrue(SubjectWords("Re: ...").words.isEmpty())
    }
}
