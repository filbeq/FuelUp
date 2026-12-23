package io.github.filbeq.fuelup.ui.map

import androidx.compose.runtime.saveable.Saver

/** What to do with the camera when the "near me" circle changes or its list is measured. */
enum class CircleMove {
    /** The circle is already framed as well as it can be. */
    NONE,
    /** Frame it. */
    FIT,
    /** It should be framed, but the user has taken the map elsewhere since asking: leave the camera alone. */
    LEAVE,
}

/** What is known of the space for the "near me" circle, see [circleSpace]. */
enum class CircleSpace {
    /** Known in a moment: frame the circle then, once. */
    WAIT,
    /** Not known before a download ends: frame it on an estimate, and again then. */
    ESTIMATE,
    KNOWN,
}

/**
 * How well the space for the circle is known (issue #26). [located]: the position
 * has been found; until then only an earlier one is known, which isn't framed
 * (issue #36). [readingCache]: the
 * prices saved on the phone are still being read (~1 s at start-up);
 * [hasPrices]: there are prices, so the list is shown; [wide]: the list is in
 * the side panel, whose width is fixed; [listMeasured]: the sheet's height is
 * that of the list now shown, not of an earlier one.
 *
 * The wait always ends: a position is found (or not, and there is no circle),
 * the saved prices are read or found missing (then
 * [CircleSpace.ESTIMATE]), and a list shown is measured a frame or two later. If
 * something else is shown instead (a station), the user asked for it, and
 * [AutoCamera] drops the circle.
 */
fun circleSpace(located: Boolean, readingCache: Boolean, hasPrices: Boolean, wide: Boolean, listMeasured: Boolean): CircleSpace = when {
    !located -> CircleSpace.WAIT
    hasPrices -> if (wide || listMeasured) CircleSpace.KNOWN else CircleSpace.WAIT
    readingCache -> CircleSpace.WAIT
    else -> CircleSpace.ESTIMATE
}

/**
 * Decides whether the app may still move the map (issue #17). The latest user
 * action wins: a camera move made some time after it was asked for (a position
 * was awaited, prices downloaded, the sheet had to settle) happens only if
 * the user hasn't moved the map, or asked for another place, since.
 *
 * Every user action gets a number; a request is still good while its number is
 * the latest. Opening near me at launch counts as asked before any action.
 */
class AutoCamera private constructor(
    private var latest: Long,
    /** The action that asked for the "near me" circle; [DROPPED] = no longer wanted. */
    private var circleAsked: Long,
    /** The circle last framed (or left alone); fix 0 = none. */
    private var fix: Long,
    private var radiusKm: Int,
    /** Framed with the list's real height, not an estimate. */
    private var measured: Boolean,
    /** A circle is still to be framed, or framed again (after an estimate). */
    private var waiting: Boolean,
) {
    constructor() : this(latest = 0, circleAsked = 0, fix = 0, radiusKm = 0, measured = false, waiting = true)

    /** The user moved the map (drag, pinch, cluster tap) or picked a station on it. */
    fun userMoved() {
        latest++
    }

    /** The user asked to be shown a place: the request, for [stillWanted] once the move is ready. */
    fun ask(): Long = ++latest

    fun stillWanted(request: Long): Boolean = request == latest

    /**
     * For a move the app decides on its own, not asked for by the user (the
     * selected station kept in view after a rotation): the request, for
     * [stillWanted]. Not a user action, so it cancels nothing already asked for.
     */
    fun mark(): Long = latest

    /** The user asked for the "near me" circle (the location button, another radius): framed again, whatever was there. */
    fun askCircle() {
        circleAsked = ++latest
        fix = 0
        waiting = true
    }

    /**
     * The user turned to something else (opened the search or an area list,
     * closed near me): a circle still waiting to be framed never is, until asked
     * for again. A circle already framed isn't affected, and nor are other moves.
     */
    fun dropWaitingCircle() {
        if (waiting) circleAsked = DROPPED
    }

    /**
     * The circle for position number [fix] (from 1) and [radiusKm] is to be shown;
     * [space] tells how well the room for it is known. While that is
     * [CircleSpace.WAIT] nothing moves; called again when it changes.
     */
    fun circleMove(fix: Long, radiusKm: Int, space: CircleSpace): CircleMove {
        val sameCircle = fix == this.fix && radiusKm == this.radiusKm
        val known = space == CircleSpace.KNOWN
        // Same circle: only refine an estimated fit, once the list is measured.
        if (sameCircle && (measured || !known)) return CircleMove.NONE
        // Already dropped: nothing to wait for.
        val wanted = stillWanted(circleAsked)
        if (wanted && space == CircleSpace.WAIT) {
            waiting = true
            return CircleMove.NONE
        }
        this.fix = fix
        this.radiusKm = radiusKm
        measured = known || !wanted
        waiting = wanted && !known
        return if (wanted) CircleMove.FIT else CircleMove.LEAVE
    }

    fun toArray() = longArrayOf(latest, circleAsked, fix, radiusKm.toLong(), if (measured) 1 else 0, if (waiting) 1 else 0)

    companion object {
        /** [circleAsked] of a dropped circle: matches no action. */
        private const val DROPPED = -1L

        // Five values: saved by a version that didn't wait.
        fun fromArray(a: LongArray) = AutoCamera(a[0], a[1], a[2], a[3].toInt(), a[4] == 1L, a.getOrElse(5) { 0 } == 1L)

        /** Kept across rotation: a rebuilt screen must not move the camera back either. */
        val Saver = Saver<AutoCamera, LongArray>(save = { it.toArray() }, restore = { fromArray(it) })
    }
}
