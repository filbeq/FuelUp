package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.ui.map.SheetStop.Collapsed
import io.github.filbeq.fuelup.ui.map.SheetStop.Expanded
import io.github.filbeq.fuelup.ui.map.SheetStop.Hidden
import org.junit.Assert.assertEquals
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
}
