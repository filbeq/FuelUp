package io.github.filbeq.fuelup.ui.map

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.map.AreaInsets
import io.github.filbeq.fuelup.map.CircleFrame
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

/** Room between the "near me" circle and what surrounds it: the edges of the free map, the credits, the my-location button, the compass. */
const val CIRCLE_MARGIN_DP = 16

/** Near me opens with its list on the header where the circle above two stations would be smaller than this across (issue #48). */
val SMALLEST_CIRCLE = 100.dp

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

    /**
     * Whether near me opens with its list on the header instead of the first two
     * stations, for the circle's sake: with the sheet at [two] the circle would be
     * under [SMALLEST_CIRCLE] across, or have no room at all. [header], [two]: the
     * sheet's heights at those stops, the same when nothing is listed; [mapWidth]:
     * the map's. Never in the side panel, which doesn't cover the circle.
     */
    fun opensOnHeader(mapWidth: Int, header: Int, two: Int, compass: Boolean): Boolean {
        if (wide || two <= header) return false
        val insets = circleInsets(two)
        // No room: CircleFrame would take the whole map, list included.
        if (insets.top + insets.bottom >= mapHeight) return true
        val margin = with(density) { CIRCLE_MARGIN_DP.dp.toPx() }
        val square = CircleFrame.place(mapWidth, mapHeight, insets, cornerButtons(two, compass), margin)
        return mapWidth - square.left - square.right < with(density) { SMALLEST_CIRCLE.toPx() }
    }
}
