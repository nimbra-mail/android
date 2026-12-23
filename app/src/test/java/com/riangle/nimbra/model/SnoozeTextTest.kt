package com.riangle.nimbra.model

import com.riangle.nimbra.core.CalendarDay
import com.riangle.nimbra.core.SnoozeGuess
import com.riangle.nimbra.core.SnoozeLabel
import com.riangle.nimbra.engine.EngineFunctions
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A time typed in words: which way its dates read, and the exact time shown for it. */
class SnoozeTextTest {
    /** Records what was asked, and understands everything. */
    private class Asked : EngineFunctions by FakeFunctions() {
        val months = mutableListOf<Boolean>()
        val examples = mutableListOf<Boolean>()

        override fun parseSnoozeText(text: String, nowMs: Long, monthFirst: Boolean): SnoozeGuess {
            months += monthFirst
            return SnoozeGuess(nowMs + 1, SnoozeLabel.Tonight)
        }

        override fun snoozeTextExamples(english: Boolean, brief: Boolean): String {
            examples += english
            return "7d"
        }
    }

    @Test fun slashDatesPutTheMonthFirstWhereTheLanguageDoes() {
        for (language in listOf("en", "ja", "ko", "zh", "hu")) assertTrue(language, SnoozeText.monthFirst(language))
        for (language in listOf("de", "fr", "pt", "nb", "ru", "sq", "cs")) assertFalse(language, SnoozeText.monthFirst(language))
        // A language the app does not have is shown in English.
        assertTrue(SnoozeText.monthFirst("ar"))
        assertTrue(SnoozeText.isEnglish("ar"))
        assertFalse(SnoozeText.isEnglish("ja"))
    }

    @Test fun theEngineReadsWhatIsTypedInTheAppsLanguage() {
        val functions = Asked()
        assertNull(SnoozeText(functions, "de").read("  ", nowMs = 5))
        assertTrue(functions.months.isEmpty())
        assertEquals(6L, SnoozeText(functions, "de").read("3/4", nowMs = 5)?.atMs)
        SnoozeText(functions, "en").read("3/4", nowMs = 5)
        assertEquals(listOf(false, true), functions.months)
        SnoozeText(functions, "ja").examples(brief = true)
        assertEquals(listOf(false), functions.examples)
    }

    @Test fun aDayReadsWithItsYearOnlyWhenItIsAnother() {
        val day = CalendarDay(2027, 1u, 15u)
        assertEquals("Friday", SnoozeText.weekday(day, Locale.US))
        assertEquals("Friday, January 15", SnoozeText.date(day, withYear = false, Locale.US))
        assertEquals("Jan 15, 2027", SnoozeText.date(day, withYear = true, Locale.US))
    }
}
