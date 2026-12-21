package io.github.filbeq.fuelup.map

import io.github.filbeq.fuelup.map.KeepInView.inside
import io.github.filbeq.fuelup.map.KeepInView.shiftInto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepInViewTest {
    @Test
    fun pointInsideStays() {
        assertEquals(0f, shiftInto(500f, 100f, 900f))
        assertEquals(0f, shiftInto(100f, 100f, 900f))
        assertEquals(0f, shiftInto(900f, 100f, 900f))
    }

    @Test
    fun pointBeforeTheRangeMovesJustToItsStart() {
        assertEquals(60f, shiftInto(40f, 100f, 900f))
    }

    @Test
    fun pointAfterTheRangeMovesJustToItsEnd() {
        assertEquals(-157f, shiftInto(1057f, 100f, 900f))
    }

    @Test
    fun noUpperLimitOnlyPushesForward() {
        // Reveal: clear of the side panel, whatever is on the right.
        assertEquals(0f, shiftInto(5000f, 1166f, Float.POSITIVE_INFINITY))
        assertEquals(366f, shiftInto(800f, 1166f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun noRoomCentresBetweenTheLimits() {
        assertEquals(-50f, shiftInto(600f, 600f, 500f))
    }

    // A portrait phone: 1080 × 2400 px, top controls 432 px, collapsed sheet 560 px.
    private val portrait = AreaInsets(left = 0, top = 432, right = 0, bottom = 560)

    // The same phone in landscape: side panel 1034 px, top controls 267 px, navigation bar 102 px on the right.
    private val landscape = AreaInsets(left = 1034, top = 267, right = 102, bottom = 0)

    @Test
    fun insideTheFreeArea() {
        assertTrue(inside(540f, 1200f, 1080, 2400, portrait, RING))
        // Within a ring's radius of an edge counts as not visible.
        assertFalse(inside(1070f, 1200f, 1080, 2400, portrait, RING))
        assertFalse(inside(540f, 440f, 1080, 2400, portrait, RING))
        assertFalse(inside(540f, 1850f, 1080, 2400, portrait, RING))
        assertTrue(inside(1100f, 600f, 2400, 1080, landscape, RING))
        // Under the side panel.
        assertFalse(inside(900f, 600f, 2400, 1080, landscape, RING))
        assertFalse(inside(2290f, 600f, 2400, 1080, landscape, RING))
    }

    @Test
    fun landscapeToPortraitBringsTheStationInFromTheRight() {
        // Issue #16: centred beside the panel in landscape, 517 px right of the
        // view's centre; the same offset in portrait is x = 540 + 517.
        assertTrue(inside(1717f, 640f, 2400, 1080, landscape, RING))
        val x = 1057f
        assertFalse(inside(x, 1300f, 1080, 2400, portrait, RING))
        // To 48 dp (132 px) from the right edge: a pan of 109 px.
        assertEquals(-109f, shiftInto(x, MARGIN, 1080 - MARGIN))
    }

    @Test
    fun portraitToLandscapeBringsTheStationOutFromUnderThePanel() {
        // 315 px left of the centre in portrait, under the panel in landscape.
        val x = 1200f - 315f
        assertFalse(inside(x, 470f, 2400, 1080, landscape, RING))
        assertEquals(1034 + MARGIN - x, shiftInto(x, 1034 + MARGIN, 2400 - 102 - MARGIN))
    }

    private companion object {
        /** The selection ring's radius, 13 dp at 2.75 px per dp. */
        const val RING = 36f

        /** 48 dp. */
        const val MARGIN = 132f
    }
}
