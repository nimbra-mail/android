package com.riangle.nimbra.features.inboxzero

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sun and the moon over Inbox zero ([Daylight]), as the Mac's (`daylight.rs`; iOS: DaylightTests). */
class DaylightTest {
    private fun at(hour: Int, minute: Int) = Daylight.place(LocalTime.of(hour, minute))

    @Test fun theSunByDayAndTheMoonByNight() {
        assertEquals(Daylight.Body.Sun, at(6, 0).first)
        assertEquals(Daylight.Body.Sun, at(12, 0).first)
        assertEquals(1.0, at(12, 0).second, 1e-9)
        assertEquals(Daylight.Body.Sun, at(17, 59).first)
        assertEquals(Daylight.Body.Moon, at(18, 0).first)
        assertEquals(Daylight.Body.Moon, at(0, 0).first)
        assertEquals(1.0, at(0, 0).second, 1e-9)
        assertEquals(Daylight.Body.Moon, at(5, 59).first)
    }

    @Test fun eachRisesFromTheHorizonAndSetsOnIt() {
        for (time in listOf(at(6, 0), at(17, 59), at(18, 0), at(5, 59))) assertTrue(time.second < 0.01)
        assertTrue(at(9, 0).second in 0.6..0.8)
        // Climbing all morning, coming down all afternoon.
        assertTrue(at(8, 0).second < at(10, 0).second && at(14, 0).second > at(16, 0).second)
    }

    @Test fun theStarsGoAsTheSunClimbs() {
        assertEquals(1.0, Daylight.stars(Daylight.Body.Moon, 0.3), 0.0)
        assertEquals(0.0, Daylight.stars(Daylight.Body.Sun, 1.0), 0.0)
        assertTrue(Daylight.stars(Daylight.Body.Sun, 0.2) > 0.7)
    }

    @Test fun aRiseEndsInPlaceWithItsGlowSettled() {
        assertEquals(0f, Daylight.up(0f), 0f)
        assertEquals(0f, Daylight.glow(0f), 0f)
        assertEquals(1f, Daylight.up(1f), 0f)
        assertEquals(1f, Daylight.glow(1f), 1e-4f)
        assertEquals(0f, Daylight.up(-1f), 0f)
        assertEquals(1f, Daylight.up(2f), 0f)
        // Rising all the way, and its glow swelling past full on the way.
        val steps = (0..20).map { it / 20f }
        val ups = steps.map(Daylight::up)
        assertTrue(ups.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(steps.any { Daylight.glow(it) > 1.1f })
    }

    @Test fun theGlowFadesFromTheRimToNothing() {
        val stops = Daylight.falloff(46f, 24f)
        assertEquals(0f, stops.first().first, 0f)
        assertEquals(0f, stops.last().second, 0f)
        assertTrue(stops.zipWithNext().all { (a, b) -> b.first > a.first && b.second <= a.second })
        assertTrue(stops.any { it.first == 46f && it.second == 0.5f })
    }
}
