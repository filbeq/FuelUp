package io.github.filbeq.fuelup.ui.map

import androidx.compose.ui.unit.Density
import io.github.filbeq.fuelup.map.CircleFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * The near-me circle on many screens: whole, and 16 dp clear of the controls,
 * the list, the credits, the my-location button and the compass (issues #46,
 * #47); and when the list opens on its header for it (#48). Where these are drawn is worked out here on its own, not with
 * [MapOverlays], so a wrong sum there fails.
 *
 * The heights are measured, in dp, on an Android 16 emulator (23 Dec 2026):
 * petrol, Self and Served, Italian and English; equal ones listed once.
 */
class MapOverlaysTest {
    /**
     * The top controls (status bar included), the list on its header and on two
     * stations (drag handle included), the credits line with its margins.
     * [noRoom]: up to which screen height the circle doesn't fit above two
     * stations, with no bar / a gesture bar / three buttons (0 = it always fits).
     * [onHeader]: the same for near me opening on the header (issue #48).
     */
    private data class Portrait(
        val width: Int,
        val font: Int,
        val top: Int,
        val header: Int,
        val two: Int,
        val credits: Int,
        val onHeader: List<Int>,
        val noRoom: List<Int> = listOf(0, 0, 0),
    )

    private val portrait = listOf(
        Portrait(360, 100, 152, 172, 318, 28, onHeader = listOf(0, 0, 650)), // English
        Portrait(360, 100, 152, 172, 318, 44, onHeader = listOf(0, 0, 650)), // Italian, Self: the credits take two lines
        Portrait(360, 100, 152, 192, 338, 44, onHeader = listOf(0, 645, 670)), // Italian, Served
        Portrait(375, 100, 152, 172, 318, 28, onHeader = listOf(0, 0, 645)),
        Portrait(393, 100, 152, 172, 318, 28, onHeader = listOf(0, 0, 645)),
        Portrait(393, 100, 165, 172, 319, 28, onHeader = listOf(0, 0, 660)), // a Xiaomi phone's taller status bar
        Portrait(411, 100, 152, 172, 318, 28, onHeader = listOf(0, 0, 650)),
        Portrait(430, 100, 152, 172, 318, 28, onHeader = listOf(0, 0, 645)),
        Portrait(360, 130, 180, 276, 497, 54, onHeader = listOf(805, 830, 855), noRoom = listOf(765, 790, 815)),
        Portrait(360, 130, 209, 276, 497, 54, onHeader = listOf(835, 860, 885), noRoom = listOf(790, 815, 840)),
        Portrait(360, 130, 209, 303, 524, 54, onHeader = listOf(865, 885, 910), noRoom = listOf(820, 845, 870)),
        Portrait(375, 130, 180, 276, 455, 54, onHeader = listOf(765, 790, 810), noRoom = listOf(725, 745, 770)),
        Portrait(375, 130, 209, 276, 455, 54, onHeader = listOf(795, 815, 840), noRoom = listOf(755, 775, 800)),
        Portrait(375, 130, 158, 276, 497, 54, onHeader = listOf(785, 810, 835), noRoom = listOf(745, 770, 790)),
        Portrait(375, 130, 209, 276, 497, 54, onHeader = listOf(835, 860, 885), noRoom = listOf(795, 815, 845)),
        Portrait(393, 130, 158, 217, 396, 54, onHeader = listOf(685, 705, 730), noRoom = listOf(645, 665, 690)),
        Portrait(393, 130, 180, 244, 423, 54, onHeader = listOf(730, 755, 780), noRoom = listOf(690, 715, 740)),
        Portrait(393, 130, 158, 276, 497, 54, onHeader = listOf(785, 810, 835), noRoom = listOf(745, 770, 790)),
        Portrait(393, 130, 209, 276, 497, 54, onHeader = listOf(835, 860, 885), noRoom = listOf(795, 815, 845)),
        Portrait(411, 130, 158, 217, 396, 54, onHeader = listOf(685, 710, 730), noRoom = listOf(640, 665, 690)),
        Portrait(411, 130, 158, 244, 423, 54, onHeader = listOf(710, 735, 760), noRoom = listOf(670, 690, 715)),
        Portrait(411, 130, 158, 217, 438, 54, onHeader = listOf(725, 750, 775), noRoom = listOf(680, 705, 730)),
        Portrait(411, 130, 158, 244, 465, 54, onHeader = listOf(755, 775, 800), noRoom = listOf(710, 735, 755)),
        Portrait(430, 130, 158, 190, 369, 54, onHeader = listOf(655, 680, 705), noRoom = listOf(0, 640, 665)),
        Portrait(430, 130, 158, 217, 396, 54, onHeader = listOf(685, 705, 730), noRoom = listOf(645, 665, 690)),
    )

    /** Side panel layout: [top] from [width] up to the next one measured. [sideBar]: three buttons at the side, else a gesture bar or none. */
    private data class Landscape(val width: Int, val upTo: Int, val font: Int, val sideBar: Int, val top: Int)

    private val landscape = listOf(
        Landscape(640, 780, 100, 48, 152),
        Landscape(785, 870, 100, 48, 136),
        Landscape(785, 870, 100, 48, 152),
        Landscape(873, 930, 100, 48, 88),
        Landscape(640, 780, 100, 0, 152),
        Landscape(785, 930, 100, 0, 88),
        Landscape(640, 780, 130, 48, 158),
        Landscape(785, 870, 130, 48, 158),
        Landscape(873, 925, 130, 48, 94),
        Landscape(873, 925, 130, 48, 139),
        Landscape(873, 925, 130, 48, 158),
        Landscape(930, 930, 130, 48, 94),
        Landscape(640, 780, 130, 0, 158),
        Landscape(785, 870, 130, 0, 139),
        Landscape(785, 870, 130, 0, 158),
        Landscape(873, 930, 130, 0, 94),
    )

    @Test
    fun portraitTwoStations() {
        for (p in portrait) for ((i, bar) in BARS.withIndex()) for (compass in COMPASS) for (h in 640..930 step 5) {
            val circle = place(p.width, h, p.top, navBar = bar, list = p.two, credits = p.credits, compass = compass)
            assertEquals("$p, height $h, bar $bar, compass $compass: $circle", h > p.noRoom[i], circle.fits)
        }
    }

    @Test
    fun portraitHeader() {
        for (p in portrait) for (bar in BARS) for (compass in COMPASS) for (h in 640..930 step 5) {
            val circle = place(p.width, h, p.top, navBar = bar, list = p.header, credits = p.credits, compass = compass)
            // The only header that is too tall: smallest phone, three buttons, large text, "Benzina · Servito".
            val noRoom = p.width == 360 && p.header == 303 && bar == 48 && h <= 650
            assertEquals("$p, height $h, bar $bar, compass $compass: $circle", !noRoom, circle.fits)
        }
    }

    @Test
    fun besideTheSidePanel() {
        for (l in landscape) for (bar in if (l.sideBar > 0) listOf(0) else listOf(0, 24)) for (compass in COMPASS) for (w in l.width..l.upTo step 5) for (h in 360..430 step 5) {
            val circle = place(w, h, l.top, navBar = bar, sideBar = l.sideBar, credits = if (l.font == 100) 28 else 33, wide = true, compass = compass)
            // Three buttons at the side of the narrowest screens: the buttons over the map leave less than 16 dp, never less than 8.
            val narrow = l.sideBar > 0 && w <= if (compass) 660 else 650
            if (narrow) assertTrue("$l, $w x $h, compass $compass: $circle", circle.clearance >= 7f)
            else assertTrue("$l, $w x $h, bar $bar, compass $compass: $circle", circle.fits)
        }
    }

    /** Issue #48: near me opens on the header where the circle above two stations is under 100 dp across or has no room, and only there. */
    @Test
    fun opensOnTheHeaderWhereTheCircleIsTooSmall() {
        for (p in portrait) for ((i, bar) in BARS.withIndex()) for (compass in COMPASS) for (h in 640..930 step 5) {
            val onHeader = opensOnHeader(p.width, h, p.top, bar, p.header, p.two, p.credits, compass)
            assertEquals("$p, height $h, bar $bar, compass $compass", h <= p.onHeader[i], onHeader)
            val room = h - p.top - p.two - bar
            val two = place(p.width, h, p.top, navBar = bar, list = p.two, credits = p.credits, compass = compass)
            // The same, from the circle itself (1 dp for rounding).
            if (room > 0 && two.radius * 2 > 101) assertFalse("$p, height $h, bar $bar: $two", onHeader)
            if (room <= 0 || two.radius * 2 < 99) assertTrue("$p, height $h, bar $bar: $two", onHeader)
            // It is worth it: the circle gets larger.
            if (onHeader && room > 0) {
                val header = place(p.width, h, p.top, navBar = bar, list = p.header, credits = p.credits, compass = compass)
                assertTrue("$p, height $h, bar $bar: $two, on the header $header", header.radius > two.radius)
            }
        }
    }

    @Test
    fun neverOnTheHeaderBesideTheSidePanelOrWithNothingListed() {
        for (l in landscape) for (h in 360..430 step 5) {
            assertFalse("$l, height $h", opensOnHeader(l.width, h, l.top, 0, header = 160, two = 306, credits = 28, wide = true))
        }
        // No station in the radius: the header is all there is.
        assertFalse(opensOnHeader(360, 640, 209, 48, header = 400, two = 400, credits = 54))
    }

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

    /** The app's decision; [header] and [two] without the [navBar] under them. */
    private fun opensOnHeader(
        width: Int,
        height: Int,
        top: Int,
        navBar: Int,
        header: Int,
        two: Int,
        credits: Int,
        compass: Boolean = false,
        wide: Boolean = false,
    ): Boolean {
        val density = 2.75f
        fun px(dp: Int) = Math.round(dp * density)
        val overlays = MapOverlays(Density(density), px(height), px(top), px(if (wide) 376 else 0), 0, px(navBar), px(credits), wide)
        return overlays.opensOnHeader(px(width), px(header + navBar), px(two + navBar), compass)
    }

    private companion object {
        /** No bar, a gesture bar, three buttons. */
        val BARS = listOf(0, 24, 48)
        val COMPASS = listOf(false, true)
    }
}
