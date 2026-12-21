package io.github.filbeq.fuelup.map

import io.github.filbeq.fuelup.map.KeepInView.shiftInto
import org.junit.Assert.assertEquals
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
}
