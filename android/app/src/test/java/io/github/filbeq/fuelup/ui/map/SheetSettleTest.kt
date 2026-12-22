package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.ui.map.SheetStop.Collapsed
import io.github.filbeq.fuelup.ui.map.SheetStop.Expanded
import io.github.filbeq.fuelup.ui.map.SheetStop.Header
import io.github.filbeq.fuelup.ui.map.SheetStop.Hidden
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.math.abs

/** Positions and speeds in dp here (1 px = 1 dp), on a screen 873 dp tall. */
class SheetSettleTest {
    private val step = SheetSettle.STEP_DP
    private val swipe = SheetSettle.SWIPE_DP_PER_SECOND

    /** Material 3 1.4.0's `AnchoredDraggableState.computeTarget`, with the bottom sheet's thresholds. */
    private fun material(anchors: Map<SheetStop, Float>, current: SheetStop, offset: Float, velocity: Float): SheetStop {
        fun closest(up: Boolean) = anchors.minByOrNull { (_, y) ->
            val delta = if (up) y - offset else offset - y
            if (delta < 0) Float.POSITIVE_INFINITY else delta
        }!!.key
        val at = anchors[current] ?: return current
        return when {
            at == offset -> current
            at < offset -> if (velocity >= swipe || offset >= abs(at + step)) closest(true) else current
            else -> if (velocity <= -swipe || offset <= abs(at - step)) closest(false) else current
        }
    }

    @Test
    fun stationSheetSettlesLikeMaterials() {
        for (anchors in listOf(
            mapOf(Hidden to 873f, Collapsed to 636f, Expanded to 400f),
            mapOf(Hidden to 873f, Collapsed to 636f, Expanded to 32f),
            mapOf(Hidden to 873f, Collapsed to 636f),
        )) {
            val top = anchors.values.min().toInt()
            for (start in anchors.keys) for (released in top..873 step 3) for (velocity in listOf(-3000f, -125f, -124f, 0f, 124f, 125f, 3000f)) {
                assertEquals(
                    "$start $released $velocity",
                    material(anchors, start, released.toFloat(), velocity),
                    SheetSettle.station(anchors, start, released.toFloat(), velocity, step, swipe),
                )
            }
        }
    }

    // A list: header only 172 dp tall, two stations 319 dp, all of it up to 8 dp under the status bar.
    private val stops = mapOf(Hidden to 873f, Header to 701f, Collapsed to 554f, Expanded to 32f)
    /** Half the header-only height from the bottom. */
    private val strip = 787f

    /** Let go after moving the top edge by [moved]; the finger on the top edge unless told otherwise. */
    private fun list(
        start: SheetStop,
        moved: Float,
        velocity: Float = 0f,
        stops: Map<SheetStop, Float> = this.stops,
        finger: Float = stops.getValue(start) + moved,
    ) = SheetSettle.list(stops, start, stops.getValue(start) + moved, velocity, finger, step, swipe)

    @Test
    fun aSlowDragMovesOneStep() {
        assertEquals(Collapsed, list(Expanded, 60f))
        assertEquals(Header, list(Collapsed, 60f))
        assertEquals(Hidden, list(Header, 60f))
        assertEquals(Collapsed, list(Header, -60f))
        assertEquals(Expanded, list(Collapsed, -60f))
    }

    @Test
    fun aQuickSwipeMovesOneStep() {
        assertEquals(Collapsed, list(Expanded, 15f, 2000f))
        assertEquals(Header, list(Collapsed, 15f, 2000f))
        assertEquals(Hidden, list(Header, 15f, 2000f))
        assertEquals(Collapsed, list(Header, -15f, -2000f))
        assertEquals(Expanded, list(Collapsed, -15f, -2000f))
    }

    @Test
    fun aSmallSlowMoveGoesBack() {
        for (start in listOf(Header, Collapsed)) for (moved in listOf(-50f, -1f, 0f, 1f, 50f)) assertEquals(start, list(start, moved))
        assertEquals(Expanded, list(Expanded, 50f))
    }

    @Test
    fun speedNeverClosesFromAboveTheHeader() {
        for (start in listOf(Collapsed, Expanded)) for (velocity in listOf(125f, 2000f, 20_000f)) {
            var y = stops.getValue(start) + 1
            while (y <= strip) {
                assertNotEquals(Hidden, list(start, y - stops.getValue(start), velocity))
                y += 5
            }
        }
    }

    @Test
    fun releasedInTheBottomStripItCloses() {
        for (start in listOf(Header, Collapsed, Expanded)) assertEquals(Hidden, list(start, strip + 1 - stops.getValue(start)))
        assertEquals(Header, list(Collapsed, strip - 1 - 554f))
        assertEquals(Header, list(Expanded, strip - 1 - 32f))
    }

    @Test
    fun aLongDragBegunOnARowClosesTheFullList() {
        // The finger went from 400 to 860 dp: the top edge is only at 492 dp.
        assertEquals(Hidden, list(Expanded, 460f, finger = 860f))
        // Not when it just began near the bottom.
        assertEquals(Collapsed, list(Expanded, 60f, finger = 860f))
        assertEquals(Header, list(Collapsed, 100f, 500f, finger = 870f))
    }

    @Test
    fun aLongDragStopsNearestToItsRelease() {
        assertEquals(Header, list(Expanded, 650f))
        assertEquals(Collapsed, list(Expanded, 520f))
        assertEquals(Expanded, list(Header, -600f))
    }

    @Test
    fun aFlickBackReturnsToTheStart() {
        assertEquals(Expanded, list(Expanded, 300f, -500f))
        assertEquals(Collapsed, list(Collapsed, 100f, -500f))
        assertEquals(Header, list(Header, -100f, 500f))
    }

    @Test
    fun oneOrNoStation() {
        // One row: the full list is no taller than the collapsed one.
        val one = mapOf(Hidden to 873f, Header to 701f, Collapsed to 628f)
        assertEquals(Header, list(Collapsed, 60f, stops = one))
        assertEquals(Collapsed, list(Header, -60f, stops = one))
        // None: only the header, which closes.
        val none = mapOf(Hidden to 873f, Collapsed to 593f)
        assertEquals(Hidden, list(Collapsed, 60f, stops = none))
        assertEquals(Hidden, list(Collapsed, 15f, 2000f, stops = none))
        assertEquals(Collapsed, list(Collapsed, 40f, stops = none))
    }

    @Test
    fun largeTextMovesTheStripUp() {
        val large = mapOf(Hidden to 873f, Header to 645f, Collapsed to 460f, Expanded to 32f)
        assertEquals(Header, list(Collapsed, 755f - 460f, stops = large))
        assertEquals(Hidden, list(Collapsed, 765f - 460f, stops = large))
    }
}
