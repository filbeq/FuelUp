package io.github.filbeq.fuelup.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class CircleFrameTest {
    /** Sizes in dp here (1 px = 1 dp): the buttons as the map screen places them above a sheet of [sheet]. */
    private fun fab(sheet: Int, right: Int = 0) = CornerButton(right = right + 16, bottom = sheet + 40, size = 56)
    private fun compass(sheet: Int, right: Int = 0) = CornerButton(right = right + 24, bottom = sheet + 108, size = 40)

    /** Places the circle, checks what always holds, and returns its radius. */
    private fun radius(width: Int, height: Int, insets: AreaInsets, buttons: List<CornerButton>, margin: Float): Float {
        val square = CircleFrame.place(width, height, insets, buttons, margin)
        val across = width - square.left - square.right
        assertEquals("a square", across.toFloat(), (height - square.top - square.bottom).toFloat(), 2f)
        val r = across / 2f
        val x = square.left + r
        val y = square.top + r
        assertEquals("centred across", (insets.left + width - insets.right) / 2f, x, 1f)
        assertEquals("centred down", (insets.top + height - insets.bottom) / 2f, y, 1f)
        assertTrue("clear of the edges", minOf(square.left - insets.left, square.right - insets.right, square.top - insets.top, square.bottom - insets.bottom) >= margin - 1)
        for (b in buttons) {
            val dx = x - x.coerceIn((width - b.right - b.size).toFloat(), (width - b.right).toFloat())
            val dy = y - y.coerceIn((height - b.bottom - b.size).toFloat(), (height - b.bottom).toFloat())
            assertTrue("clear of the button", hypot(dx, dy) >= r + margin - 1)
        }
        return r
    }

    @Test
    fun portraitPhoneIsLimitedByTheLocationButton() {
        val insets = AreaInsets(left = 0, top = 165, right = 0, bottom = 319)
        val alone = radius(393, 873, insets, emptyList(), 16f)
        val withButton = radius(393, 873, insets, listOf(fab(319)), 16f)
        assertTrue(withButton < alone)
    }

    @Test
    fun compassMakesTheCircleSmaller() {
        val insets = AreaInsets(left = 0, top = 165, right = 0, bottom = 319)
        val without = radius(393, 873, insets, listOf(fab(319)), 24f)
        val with = radius(393, 873, insets, listOf(fab(319), compass(319)), 24f)
        assertTrue(with < without)
    }

    @Test
    fun aLargerMarginMakesTheCircleSmaller() {
        val insets = AreaInsets(left = 0, top = 165, right = 0, bottom = 319)
        val radii = listOf(16f, 24f, 32f).map { radius(393, 873, insets, listOf(fab(319)), it) }
        assertEquals(radii.sortedDescending(), radii)
        assertEquals(3, radii.toSet().size)
    }

    @Test
    fun besideTheSidePanel() {
        // A phone in landscape: panel on the left, navigation bar on the right.
        radius(873, 393, AreaInsets(left = 406, top = 88, right = 48, bottom = 0), listOf(fab(0, 48), compass(0, 48)), 32f)
    }

    @Test
    fun smallLandscapePhone() {
        radius(640, 360, AreaInsets(left = 376, top = 88, right = 0, bottom = 0), listOf(fab(0)), 16f)
    }

    @Test
    fun littleFreeSpaceKeepsAVisibleCircle() {
        // A small phone with large text: 60 dp free, less than twice the margin.
        val square = CircleFrame.place(360, 640, AreaInsets(0, 180, 0, 400), listOf(fab(260)), 32f)
        val r = (360 - square.left - square.right) / 2f
        assertEquals(20f, r, 1f)
        assertTrue(square.top >= 180 && square.bottom >= 400)
    }

    @Test
    fun nothingFreeUsesTheWholeView() {
        val square = CircleFrame.place(360, 640, AreaInsets(0, 300, 0, 400), emptyList(), 16f)
        assertEquals(16, square.left)
        assertEquals(16, square.right)
    }
}
