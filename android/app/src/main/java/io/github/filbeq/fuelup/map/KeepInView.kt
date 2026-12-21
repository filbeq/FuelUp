package io.github.filbeq.fuelup.map

/**
 * Screen maths for keeping a point in view, in pixels of the map view.
 * Plain Kotlin (no MapLibre types), so it is unit-tested on the JVM.
 */
object KeepInView {
    /**
     * True if the point ([x], [y]) is at least [marginPx] inside the part of a
     * [width] × [height] view that [insets] leave free.
     */
    fun inside(x: Float, y: Float, width: Int, height: Int, insets: AreaInsets, marginPx: Float): Boolean =
        x >= insets.left + marginPx && x <= width - insets.right - marginPx &&
            y >= insets.top + marginPx && y <= height - insets.bottom - marginPx

    /**
     * How far a point at [pos] on one axis must move to lie between [low] and
     * [high]: 0 if it already does; to the middle of them if there's no room
     * between them ([low] > [high]).
     */
    fun shiftInto(pos: Float, low: Float, high: Float): Float = when {
        low > high -> (low + high) / 2 - pos
        pos < low -> low - pos
        pos > high -> high - pos
        else -> 0f
    }
}
