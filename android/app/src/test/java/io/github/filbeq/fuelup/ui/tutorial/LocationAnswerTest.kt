package io.github.filbeq.fuelup.ui.tutorial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the system's permission result means for the tutorial's last page. */
class LocationAnswerTest {
    /** A second tap asks again while the dialog is open: Android answers that request at once, with nothing (issue #32). */
    @Test
    fun anEmptyResultIsNoAnswer() {
        assertNull(locationAnswer(emptyMap()))
    }

    @Test
    fun approximateAloneIsEnough() {
        assertEquals(true, locationAnswer(mapOf("coarse" to true, "fine" to false)))
        assertEquals(true, locationAnswer(mapOf("coarse" to true, "fine" to true)))
    }

    @Test
    fun refused() {
        assertEquals(false, locationAnswer(mapOf("coarse" to false, "fine" to false)))
    }
}
