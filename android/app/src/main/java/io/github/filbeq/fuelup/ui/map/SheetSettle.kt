package io.github.filbeq.fuelup.ui.map

import kotlin.math.abs

/** Where the [MapSheet] can rest, from the bottom of the screen up. */
enum class SheetStop {
    /** Closed. */
    Hidden,
    /** Only a list's title, order and radius. Not every content has it. */
    Header,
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
     * A list closes when let go below this share of its header-only height, from
     * the bottom of the screen: the strip in which a long drag closes it.
     */
    const val CLOSE_SHARE = 0.5f

    /**
     * The rule for a list, which can also rest on its header ([SheetStop.Header];
     * missing when nothing is listed). Dragged [stepPx] or let go at [swipePx]
     * per second, it goes one stop on from [start], or further, to the stop
     * nearest to where it is let go; a flick back returns it to [start].
     *
     * From above its lowest stop it closes only by where it is let go, never by
     * speed: with its top edge in the strip of [CLOSE_SHARE], or with the
     * [finger] there after moving it as far as from the collapsed position to
     * the strip (a long drag that began on a row, far below the top edge).
     */
    fun list(
        positions: Map<SheetStop, Float>,
        start: SheetStop,
        released: Float,
        velocity: Float,
        finger: Float,
        stepPx: Float,
        swipePx: Float,
    ): SheetStop {
        val from = positions[start] ?: return start
        val bottom = positions[SheetStop.Hidden] ?: return start
        val open = positions - SheetStop.Hidden
        val moved = released - from
        if (moved == 0f || open.isEmpty()) return start
        val down = moved > 0
        val strip = bottom - (bottom - open.values.max()) * CLOSE_SHARE
        val long = strip - (positions[SheetStop.Collapsed] ?: from)
        if (down && (released > strip || (finger > strip && moved >= long))) return SheetStop.Hidden
        val along = if (down) velocity else -velocity
        if (along <= -swipePx || (abs(moved) < stepPx && along < swipePx)) return start
        val nearest = open.minBy { abs(it.value - released) }
        val next = if (down) {
            open.filterValues { it > from }.minByOrNull { it.value } ?: return SheetStop.Hidden
        } else {
            open.filterValues { it < from }.maxByOrNull { it.value } ?: return start
        }
        return if ((nearest.value > next.value) == down) nearest.key else next.key
    }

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
