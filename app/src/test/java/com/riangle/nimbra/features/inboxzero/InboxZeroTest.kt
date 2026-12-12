package com.riangle.nimbra.features.inboxzero

import java.io.File
import java.time.LocalDate
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Inbox zero's night ([Sky]) and the day's line ([DailyLine]), as the Mac's (iOS: SkyTests, ParityTests). */
class InboxZeroTest {
    private val sky = Sky()

    /** When each star starts to fall in the first [seconds]. */
    private fun starts(seconds: Double): List<Double> {
        val starts = mutableListOf<Double>()
        var time = 0.0
        while (time < seconds) {
            sky.fall(time)?.let { if (starts.lastOrNull() != it.start) starts += it.start }
            time += 0.05
        }
        return starts
    }

    @Test fun starsFallNowAndThenNeverTwoAtOnce() {
        val starts = starts(120.0)
        assertTrue(starts.first() < 4)
        assertTrue(starts.size in 5..15)
        for ((earlier, later) in starts.zipWithNext()) assertTrue(later - earlier in 7.9..22.1)
    }

    @Test fun aFallGoesDownFadesInAndOutAndEnds() {
        val start = starts(10.0).first()
        val heads = mutableListOf<Pair<Double, Double>>()
        var time = start
        while (time < start + Sky.FALL) {
            val (fall, streak) = sky.streak(time)!!
            assertTrue(fall.x in 0.15..0.85 && fall.y in 0.03..0.23)
            assertTrue(fall.dy > 0)
            heads += streak.headY to streak.opacity
            time += 1.0 / 120
        }
        assertNull(sky.streak(start + Sky.FALL + 0.01))
        assertTrue(heads.zipWithNext().all { (a, b) -> b.first >= a.first })
        assertTrue(heads.first().second < 0.2 && heads.last().second < 0.2)
        assertTrue(heads.any { it.second > 0.9 })
    }

    @Test fun nothingFallsBeforeTheFirstOrBetweenFalls() {
        assertNull(sky.fall(0.0))
        assertNull(sky.fall(Sky.FIRST - 0.01))
        assertNull(sky.fall(Sky.FIRST + Sky.FALL + 1))
    }

    @Test fun starsGlintOneAtATimeOnTheArtworksStars() {
        val glinted = mutableSetOf<Int>()
        var time = 0.0
        while (time < 60) {
            val glints = sky.glints(time)
            assertTrue(glints.size <= 2)
            assertEquals(glints.size, glints.map { it.star }.toSet().size)
            for (glint in glints) {
                assertTrue(glint.star in Sky.stars.indices)
                assertTrue(glint.strength in 0.0..1.0)
                glinted += glint.star
            }
            time += 0.1
        }
        assertTrue(glinted.size > 10)
        assertTrue(Sky.stars.all { (x, y) -> x in 0.0..1.0 && y in 0.0..1.0 })
    }

    @Test fun everyNightIsTheSame() {
        assertEquals(Sky().fall(30.0), Sky().fall(30.0))
        assertEquals(Sky().glints(30.0), Sky().glints(30.0))
    }

    /** The lines as the string array has them (the JVM has no resources). */
    private fun lines(): List<String> {
        val file = File("src/main/res/values/strings_inbox_zero.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val items = document.getElementsByTagName("item")
        return (0 until items.length).map { items.item(it).textContent.replace("\\'", "'").replace("\\\"", "\"") }
    }

    @Test fun everyDayHasItsLineBeforeAnyComesBack() {
        val lines = lines()
        assertEquals(DailyLine.COUNT, lines.size)
        val first = LocalDate.of(2026, 12, 25)
        val indices = (0 until 365).map { DailyLine.index(first.plusDays(it.toLong())) }
        assertEquals(365, indices.toSet().size)
        assertEquals(indices[0], DailyLine.index(first.plusDays(365)))
        // The Mac's day for each date (chrono's days from the common era, round the year).
        assertEquals(719_163, DailyLine.daysFromCommonEra(1970, 1, 1))
        assertEquals(1, DailyLine.daysFromCommonEra(1, 1, 1))
        assertEquals(120, indices[0])
        assertEquals("Look closely at a leaf.", lines[120])
    }

    @Test fun aQuoteAndItsAuthorComeApart() {
        val quote = DailyLine.split("“Less is more.” Ludwig Mies van der Rohe")
        assertEquals("“Less is more.”", quote.line)
        assertEquals("Ludwig Mies van der Rohe", quote.author)
        val plain = DailyLine.split("Learn the name of one tree on your street.")
        assertEquals("Learn the name of one tree on your street.", plain.line)
        assertNull(plain.author)
        // A line that only uses quotation marks is not a quote with an author.
        assertNull(DailyLine.split("“Be curious.”").author)
        for (line in lines()) assertFalse(line.contains('\u2014') || line.contains('\u2013'))
    }
}
