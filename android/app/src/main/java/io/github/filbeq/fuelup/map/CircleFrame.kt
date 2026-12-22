package io.github.filbeq.fuelup.map

import kotlin.math.hypot
import kotlin.math.roundToInt

/** A square button floating over the map: its size and how far its edges are from the map's right and bottom edges, in pixels. */
data class CornerButton(val right: Int, val bottom: Int, val size: Int)

/**
 * Where the "near me" circle goes on screen, in pixels of the map view: centred
 * in the free part of the map, as large as fits clear of its edges and of the
 * buttons floating in it. Plain Kotlin (no MapLibre types), like [KeepInView];
 * MapLibre then finds the zoom that puts the circle there.
 */
object CircleFrame {
    /**
     * The square around the circle, as distances from the edges of a [width] ×
     * [height] view. The circle is centred in the part [insets] leave free, and
     * stays [marginPx] clear of its edges and of every one of [buttons].
     *
     * Where little is free the margin shrinks (at most a sixth of the shorter
     * side) and the circle never gets smaller than a sixth of that side in
     * radius. With nothing free at all, the whole view counts as free.
     */
    fun place(width: Int, height: Int, insets: AreaInsets, buttons: List<CornerButton>, marginPx: Float): AreaInsets {
        val free = if (insets.left + insets.right < width && insets.top + insets.bottom < height) insets else AreaInsets(0, 0, 0, 0)
        val centreX = (free.left + width - free.right) / 2f
        val centreY = (free.top + height - free.bottom) / 2f
        val shorter = minOf(width - free.left - free.right, height - free.top - free.bottom).toFloat()
        val margin = minOf(marginPx, shorter / 6)
        val toButton = buttons.minOfOrNull { distance(centreX, centreY, width, height, it) } ?: Float.MAX_VALUE
        val radius = (minOf(shorter / 2, toButton) - margin).coerceAtLeast(shorter / 6)
        return AreaInsets(
            left = (centreX - radius).roundToInt(),
            top = (centreY - radius).roundToInt(),
            right = (width - centreX - radius).roundToInt(),
            bottom = (height - centreY - radius).roundToInt(),
        )
    }

    /** From a point to the nearest point of the button's square (0 inside it). */
    private fun distance(x: Float, y: Float, width: Int, height: Int, button: CornerButton): Float {
        val right = (width - button.right).toFloat()
        val bottom = (height - button.bottom).toFloat()
        return hypot(x - x.coerceIn(right - button.size, right), y - y.coerceIn(bottom - button.size, bottom))
    }
}
