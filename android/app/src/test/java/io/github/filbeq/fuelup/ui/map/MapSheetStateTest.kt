package io.github.filbeq.fuelup.ui.map

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sheet's slide ends when it has arrived: while it runs, a touch goes to the sheet and not to the list (issue #40). */
class MapSheetStateTest {
    private val open = 100f
    private val sheet = MapSheetState(SheetStop.Expanded).apply {
        place(mapOf(SheetStop.Hidden to 2400f, SheetStop.Collapsed to 1500f, SheetStop.Expanded to open), minimised = false)
    }

    /** The sheet's place at each frame of a slide, 60 a second. */
    private val frames = mutableListOf<Float>()
    private val clock = object : MonotonicFrameClock {
        private var now = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            yield()
            now += 16_666_667
            return onFrame(now).also { frames += sheet.top }
        }
    }

    private fun slide(stop: SheetStop, velocity: Float) = runBlocking(clock) { sheet.release(stop, velocity) }

    /** Frames drawn after the sheet had already arrived at [y]. */
    private fun framesAfterArriving(y: Float) = frames.size - 1 - frames.indexOfFirst { kotlin.math.abs(it - y) <= 0.5f }

    @Test
    fun letGoWhereItAlreadyIsItDoesntSlide() {
        slide(SheetStop.Expanded, velocity = -1750f)
        assertTrue("${frames.size} frames", frames.size <= 1)
        assertEquals(open, sheet.top)
        assertFalse(sheet.animating)
    }

    @Test
    fun aFastFlickNearTheTopEndsThere() {
        sheet.moveBy(40f)
        slide(SheetStop.Expanded, velocity = -7000f)
        assertEquals(0, framesAfterArriving(open))
        assertEquals(open, sheet.top)
    }

    @Test
    fun aSlideUpEndsAsItArrives() {
        sheet.moveBy(600f)
        slide(SheetStop.Expanded, velocity = -4500f)
        assertTrue("it slid", frames.size > 5)
        assertEquals(0, framesAfterArriving(open))
        assertEquals(open, sheet.top)
        assertEquals(SheetStop.Expanded, sheet.settled)
    }

    @Test
    fun aSlideDownEndsAsItArrives() {
        slide(SheetStop.Collapsed, velocity = 3000f)
        assertTrue("it slid", frames.size > 5)
        assertEquals(0, framesAfterArriving(1500f))
        assertEquals(1500f, sheet.top)
        assertEquals(SheetStop.Collapsed, sheet.settled)
    }

    /** Let go moving away from its stop: it turns round, and doesn't stop at once. */
    @Test
    fun aSlideAgainstTheFingerStillGetsThere() {
        sheet.moveBy(30f)
        slide(SheetStop.Expanded, velocity = 2000f)
        assertTrue("it went on down first", frames.max() > open + 30f)
        assertEquals(open, sheet.top)
        assertEquals(SheetStop.Expanded, sheet.settled)
    }
}
