package io.github.filbeq.fuelup.ui.map

import androidx.compose.ui.unit.Density
import io.github.filbeq.fuelup.map.CircleFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * The near-me circle: whole, and 16 dp clear of the controls,
 * the list, the credits, the my-location button and the compass (issues #46,
 * #47). Where these are drawn is worked out here on its own, not with
 * [MapOverlays], so a wrong sum there fails.
 */
class MapOverlaysTest {
    /** Issue #46: 393 x 785 dp, three buttons; and the Redmi, 393 x 873 dp, no bar. */
    @Test
    fun clearOfTheCredits() {
        val small = place(393, 785, 165, navBar = 48, list = 319, credits = 28)
        assertTrue("$small", small.fits)
        assertEquals(197f, small.radius * 2, 2f)
        val redmi = place(393, 873, 165, navBar = 0, list = 319, credits = 28)
        assertTrue("$redmi", redmi.fits)
        assertEquals(301f, redmi.radius * 2, 2f)
        // Beside the side panel.
        assertTrue(place(873, 393, 88, sideBar = 48, credits = 28, wide = true).fits)
    }

    /** Issue #47: the buttons stand on a gesture bar, beside the side panel too. */
    @Test
    fun clearOfTheButtonsAboveAGestureBar() {
        for (compass in COMPASS) {
            val circle = place(640, 360, 152, navBar = 24, credits = 28, wide = true, compass = compass)
            assertTrue("compass $compass: $circle", circle.fits)
        }
    }

    /** The circle's radius, and how far it is from the nearest thing it must keep clear of (negative: over it). */
    private data class Circle(val radius: Float, val clearance: Float) {
        /** 16 dp clear; up to 1 dp less from rounding to pixels. */
        val fits get() = clearance >= 15f
    }

    /** All in dp; [list] is the sheet without the [navBar] under it, 0 when [wide]. */
    private fun place(
        width: Int,
        height: Int,
        top: Int,
        navBar: Int = 0,
        sideBar: Int = 0,
        list: Int = 0,
        credits: Int,
        wide: Boolean = false,
        compass: Boolean = false,
    ): Circle {
        val density = 2.75f
        fun px(dp: Int) = Math.round(dp * density)
        val left = if (wide) 376 else 0
        val sheet = if (wide) 0 else list + navBar
        val overlays = MapOverlays(Density(density), px(height), px(top), px(left), px(sideBar), px(navBar), px(credits), wide)
        val square = CircleFrame.place(px(width), px(height), overlays.circleInsets(px(sheet)), overlays.cornerButtons(px(sheet), compass), 16 * density)
        val r = (px(width) - square.left - square.right) / 2f / density
        val x = square.left / density + r
        val y = square.top / density + r

        // As drawn: the credits and the buttons stand on the sheet or on the navigation bar, at most 200 dp under the controls.
        val floor = height - if (wide) navBar else maxOf(navBar, minOf(sheet, maxOf(height - top - 200, 0)))
        val sheetTop = height - sheet
        val gaps = mutableListOf(x - r - left, width - sideBar - (x + r), y - r - top, sheetTop - (y + r))
        // The credits line: its whole row, from its visible top edge (4 dp of margin).
        if (floor - credits + 4 < sheetTop) gaps += floor - credits + 4 - (y + r)
        fun button(end: Int, bottom: Int, size: Int) {
            val lower = minOf(floor - bottom, sheetTop)
            val upper = floor - bottom - size
            if (upper >= lower) return // under the sheet
            val right = width - sideBar - end
            gaps += hypot(x - x.coerceIn((right - size).toFloat(), right.toFloat()), y - y.coerceIn(upper.toFloat(), lower.toFloat())) - r
        }
        button(end = 16, bottom = 40, size = 56)
        if (compass) button(end = 24, bottom = 108, size = 40)
        return Circle(r, gaps.min())
    }

    private companion object {
        val COMPASS = listOf(false, true)
    }
}
