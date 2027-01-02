package com.riangle.nimbra.features.spaces

import org.junit.Assert.assertEquals
import org.junit.Test

/** The sidebar's row of Spaces: the phone's open row with no tabs beside it. */
class OpenRowTest {
    private val geometry = SpacesBarGeometry.ofRow(296f)
    private val row = SpacesRow(listOf(120f, 100f, 90f), geometry.view, addAtEnd = true) { if (it == 0) 1f else 0f }

    private fun at(x: Float, y: Float = 31f) = geometry.target(SpacesBarGeometry.rowStart + x, y, row, scroll = 0f)

    @Test
    fun itFillsTheBandUpToAdd() {
        assertEquals(296f, geometry.wide, 0.01f)
        assertEquals(248f, geometry.view, 0.01f)
        assertEquals(SpacesBarGeometry.rowStart, geometry.spaces(1f).start, 0.01f)
    }

    @Test
    fun aFingerIsOnWhatIsUnderIt() {
        assertEquals(BarTarget.Space(0), at(20f))
        assertEquals(BarTarget.Space(1), at(140f))
        assertEquals(BarTarget.Space(2), at(240f))
        assertEquals(BarTarget.Add, at(270f))
        assertEquals(BarTarget.Away, at(20f, -71f))
    }

    @Test
    fun aFewSpacesDoNotScroll() {
        assertEquals(0f, row.maxScroll, 0.01f)
    }
}
