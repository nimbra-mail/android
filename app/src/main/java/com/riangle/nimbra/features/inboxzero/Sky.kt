package com.riangle.nimbra.features.inboxzero

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The night over Inbox zero, as on the Mac (`sky.rs`) and iOS (`Sky.swift`): now and then a
 * star falls, and the artwork's stars glint one at a time. Both follow the sky's seconds
 * alone, from fixed random numbers, so every night is the same and the tests can follow it.
 */
class Sky {
    /**
     * A falling star: when it started, where (as shares of the night's width and height), and
     * which way it goes (a unit vector, always downwards).
     */
    data class Fall(val start: Double, val x: Double, val y: Double, val dx: Double, val dy: Double)

    /** A falling star's head and tail at one moment, from where it started (dp). [opacity]: 0 to 1, fading in at first and out at the end. */
    data class Streak(val headX: Double, val headY: Double, val tailX: Double, val tailY: Double, val opacity: Double)

    /** One of the artwork's stars glinting: which (an index in [stars]) and how bright now (0 to 1, up and down again). */
    data class Glint(val star: Int, val strength: Double)

    /** The star falling at [time], if one is. */
    fun fall(time: Double): Fall? {
        val random = Random(0x2545_F491u)
        var next = FIRST
        while (next <= time) {
            val x = 0.15 + random.next() * 0.7
            val y = 0.03 + random.next() * 0.2
            // 18 to 38 degrees below level, away from the nearer side.
            val angle = (18 + random.next() * 20) * PI / 180
            val side = if (x < 0.5) 1.0 else -1.0
            val fall = Fall(next, x, y, side * cos(angle), sin(angle))
            next += 8 + random.next() * 14
            if (time < fall.start + FALL) return fall
        }
        return null
    }

    /** The falling star's streak at [time], from where it started. */
    fun streak(time: Double): Pair<Fall, Streak>? {
        val fall = fall(time) ?: return null
        val age = ((time - fall.start) / FALL).coerceIn(0.0, 1.0)
        // Quick, then slowing a little as it burns out.
        val gone = 1 - (1 - age) * (1 - age)
        val head = TRAVEL * gone
        val tail = minOf(head, TAIL * (1 - 0.4 * age))
        val opacity = minOf(age / 0.12, 1.0) * minOf((1 - age) / 0.35, 1.0)
        return fall to Streak(fall.dx * head, fall.dy * head, fall.dx * (head - tail), fall.dy * (head - tail), opacity)
    }

    /** The stars glinting at [time]: a new one every 1 to 3 seconds, never two at once on the same star. */
    fun glints(time: Double): List<Glint> {
        val random = Random(0x9E37_79B9u)
        var start = 1.0
        val glints = mutableListOf<Glint>()
        while (start <= time) {
            val star = (random.next() * stars.size).toInt() % stars.size
            val age = (time - start) / GLINT
            if (age < 1 && glints.none { it.star == star }) glints += Glint(star, sin(age * PI))
            start += 1 + random.next() * 2
        }
        return glints
    }

    /** xorshift, as the Mac's sky: fixed, so every night is the same. */
    private class Random(private var seed: UInt) {
        fun next(): Double {
            seed = seed xor (seed shl 13)
            seed = seed xor (seed shr 17)
            seed = seed xor (seed shl 5)
            return (seed % 10_000u).toDouble() / 10_000
        }
    }

    companion object {
        /** How long a falling star takes to cross, in seconds. */
        const val FALL = 1.1
        /** How far it goes, and its longest tail, in dp. */
        const val TRAVEL = 260.0
        const val TAIL = 120.0
        /** The first comes soon after the sky is up, so it is seen. */
        const val FIRST = 3.5
        /** How long a star glints, in seconds. */
        const val GLINT = 1.4

        /** The artwork's stars (`aurora`), as shares of its width and height. */
        val stars: List<Pair<Double, Double>> = listOf(
            0.4407 to 0.0031, 0.8186 to 0.0031, 0.3633 to 0.0109, 0.5045 to 0.0271, 0.3957 to 0.0279,
            0.1772 to 0.0287, 0.7661 to 0.0295, 0.4590 to 0.0310, 0.5424 to 0.0403, 0.4454 to 0.0419,
            0.3816 to 0.0535, 0.2466 to 0.0574, 0.3999 to 0.0798, 0.7581 to 0.0798, 0.5973 to 0.0930,
            0.1875 to 0.0969, 0.4379 to 0.0984, 0.1683 to 0.1124, 0.6667 to 0.1171, 0.2114 to 0.1395,
            0.3779 to 0.1519, 0.8387 to 0.1543, 0.3075 to 0.1566, 0.7361 to 0.1566, 0.7679 to 0.1636,
            0.2049 to 0.1729, 0.4144 to 0.1868, 0.2616 to 0.1946, 0.7600 to 0.2039, 0.8420 to 0.2202,
            0.5354 to 0.2326, 0.4388 to 0.2364, 0.4257 to 0.2380, 0.2593 to 0.2450, 0.3165 to 0.2574,
            0.7515 to 0.2589, 0.4318 to 0.2628, 0.6418 to 0.2729, 0.7309 to 0.2922, 0.6864 to 0.2977,
            0.8261 to 0.3070, 0.7046 to 0.3109, 0.7051 to 0.3109, 0.4993 to 0.3140, 0.1861 to 0.3256,
            0.4613 to 0.3318, 0.2039 to 0.3372,
        )
    }
}
