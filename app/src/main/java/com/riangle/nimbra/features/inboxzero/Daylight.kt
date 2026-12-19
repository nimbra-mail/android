package com.riangle.nimbra.features.inboxzero

import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * The sun or the moon over Inbox zero, where the clock puts it, as on the Mac (`daylight.rs`;
 * iOS: `Daylight`): the sun from six in the morning to six in the evening, the moon through the
 * night, each rising from the horizon, highest halfway through, and setting on it again. Fixed
 * hours, so no place is needed to work it out. Each time Inbox zero comes up, it rises into
 * its place.
 */
object Daylight {
    /** When the sun comes up and goes down, in hours of the local day. */
    const val SUNRISE = 6.0
    const val SUNSET = 18.0

    /** How long it takes to rise into its place, in milliseconds. */
    const val RISE_MILLIS = 1800

    enum class Body { Sun, Moon }

    /** Which one is up at [time], and how high: 0 on the horizon, 1 at its highest. */
    fun place(time: LocalTime): Pair<Body, Double> {
        val hours = time.hour + time.minute / 60.0 + time.second / 3600.0
        val (body, up, length) = if (hours >= SUNRISE && hours < SUNSET) {
            Triple(Body.Sun, SUNRISE, SUNSET - SUNRISE)
        } else {
            Triple(Body.Moon, SUNSET, 24 - (SUNSET - SUNRISE))
        }
        val since = (hours - up).mod(24.0)
        return body to sin(PI * since / length).coerceIn(0.0, 1.0)
    }

    /** How much of the night shows: all of it under the moon, fading out as the sun climbs. */
    fun stars(body: Body, height: Double): Double = if (body == Body.Moon) 1.0 else 1 - height

    /** How far up it is at [progress] (0 to 1 through its rise), 0 under the horizon to 1 in its place: quick at first, then slowing gently into place. */
    fun up(progress: Float): Float = 1 - (1 - progress.coerceIn(0f, 1f)).pow(5)

    /** How bright its glow is at [progress]: it swells a little past full as it arrives, then settles. */
    fun glow(progress: Float): Float {
        val p = ((progress.coerceIn(0f, 1f) - 0.15f) / 0.85f).coerceIn(0f, 1f)
        val ease = 1 - (1 - p).pow(3)
        return ease * (1 + 0.35f * sin(PI.toFloat() * p))
    }

    /**
     * How a disc of [radius] blurred by [blur] (a shadow's blur, twice its spread) fades from
     * its middle: its strength at each distance, half at the rim, out to nothing three spreads
     * past it (the normal curve, by its logistic likeness).
     */
    fun falloff(radius: Float, blur: Float): List<Pair<Float, Float>> {
        val sigma = maxOf(blur / 2, 0.5f)
        val distances = listOf(0f) + (-2..3).map { radius + it * sigma }.filter { it > 0 }
        return distances.mapIndexed { index, distance ->
            val strength = if (index == distances.lastIndex) 0f else (1 / (1 + exp(-1.702 * (radius - distance) / sigma))).toFloat()
            distance to strength
        }
    }
}
