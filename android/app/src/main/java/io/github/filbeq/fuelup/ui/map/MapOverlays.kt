package io.github.filbeq.fuelup.ui.map

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.map.AreaInsets
import io.github.filbeq.fuelup.map.CornerButton
import kotlin.math.roundToInt

/** The my-location button (Material's regular size) above the credits line, at the right edge. */
val FAB_SIZE = 56.dp
val FAB_END = 16.dp
val FAB_BOTTOM = 40.dp

/** Around the credits line: its measured height includes it. */
val CREDITS_MARGIN = 4.dp

/** The compass: centred over the my-location button, 12 dp above it. */
val COMPASS_END = FAB_END + (FAB_SIZE - COMPASS_SIZE) / 2
val COMPASS_BOTTOM = FAB_BOTTOM + FAB_SIZE + 12.dp

/** Room the credits, the my-location button and the compass (and margins) need below the top controls. */
private val LIFT_CLEARANCE = 200.dp

/**
 * Where the things floating over the map are, in pixels, from the measured sizes:
 * what the screen draws and what the "near me" circle must keep clear of come
 * from here, so they can't differ. Plain Kotlin, unit-tested.
 *
 * [top]: the controls, status bar included. [left]: the side panel, or the
 * camera cutout; [right]: the cutout or a navigation bar at the side. [navBar]:
 * a navigation bar at the bottom. [credits]: the credits line with its margins,
 * one or two lines of text. [wide]: the list is in the side panel, else in
 * the sheet, whose height is given to each function ([navBar] included, 0 when wide).
 */
class MapOverlays(
    private val density: Density,
    private val mapHeight: Int,
    private val top: Int,
    private val left: Int,
    private val right: Int,
    private val navBar: Int,
    private val credits: Int,
    private val wide: Boolean,
) {
    /**
     * How far the credits and the buttons at the bottom right are lifted: above
     * the navigation bar, and above a sheet covering [sheet], so it doesn't cover
     * them. A tall sheet does cover them, instead of pushing them up into the top
     * controls and status bar. An open sheet covers more than the navigation bar,
     * so they start to move only when a rising sheet reaches them.
     */
    fun lift(sheet: Float): Int {
        if (wide) return navBar
        val highest = (mapHeight - top - with(density) { LIFT_CLEARANCE.toPx() }).coerceAtLeast(0f)
        return maxOf(sheet.coerceIn(0f, highest).roundToInt(), navBar)
    }

    /**
     * What is covered at each edge of the map, for the circle: at the bottom up
     * to the credits as seen (issue #46), or the sheet where it hides them.
     */
    fun circleInsets(sheet: Int): AreaInsets {
        val creditsTop = lift(sheet.toFloat()) + credits - with(density) { CREDITS_MARGIN.roundToPx() }
        return AreaInsets(left = left, top = top, right = right, bottom = maxOf(sheet, creditsTop))
    }

    /** The my-location button, and the compass if it shows ([compass]). */
    fun cornerButtons(sheet: Int, compass: Boolean): List<CornerButton> = with(density) {
        val end = if (wide) right else 0
        val bottom = lift(sheet.toFloat())
        listOfNotNull(
            CornerButton(end + FAB_END.roundToPx(), bottom + FAB_BOTTOM.roundToPx(), FAB_SIZE.roundToPx()),
            CornerButton(end + COMPASS_END.roundToPx(), bottom + COMPASS_BOTTOM.roundToPx(), COMPASS_SIZE.roundToPx()).takeIf { compass },
        )
    }
}
