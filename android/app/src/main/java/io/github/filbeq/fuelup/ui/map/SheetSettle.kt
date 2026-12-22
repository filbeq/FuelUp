package io.github.filbeq.fuelup.ui.map

import kotlin.math.abs

/** Where the [MapSheet] can rest, from the bottom of the screen up. */
enum class SheetStop {
    /** Closed. */
    Hidden,
    /** The first lines: a station's name and prices, a list's header and first rows. */
    Collapsed,
    /** Everything. */
    Expanded,
}

/**
 * Where a [MapSheet] goes when the finger lets it go. Plain Kotlin, in pixels:
 * a position is that of the sheet's top edge, so a larger one is lower on the
 * screen, and speeds are positive downwards. All the values to tune the
 * gestures with are here.
 */
object SheetSettle {
    /** A drag this long moves the sheet to another stop, however slow (Material's value). */
    const val STEP_DP = 56f

    /** So does one released at this speed or more, however short (Material's value). */
    const val SWIPE_DP_PER_SECOND = 125f

    /**
     * The rule of Material's own bottom sheet: the next stop past where the
     * sheet is let go, in the direction it was dragged from [start], if it was
     * dragged [stepPx] or let go at [swipePx] per second; else back to [start].
     */
    fun station(
        positions: Map<SheetStop, Float>,
        start: SheetStop,
        released: Float,
        velocity: Float,
        stepPx: Float,
        swipePx: Float,
    ): SheetStop {
        val from = positions[start] ?: return start
        if (released == from) return start
        val down = released > from
        val moved = abs(released - from) >= stepPx || (if (down) velocity >= swipePx else velocity <= -swipePx)
        if (!moved) return start
        val next = if (down) {
            positions.filterValues { it >= released }.minByOrNull { it.value }
        } else {
            positions.filterValues { it <= released }.maxByOrNull { it.value }
        }
        return next?.key ?: start
    }
}
