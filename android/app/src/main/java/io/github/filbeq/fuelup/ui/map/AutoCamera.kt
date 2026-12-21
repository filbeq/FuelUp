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
    /** The action that asked for the "near me" circle. */
    private var circleAsked: Long,
    /** The circle last framed (or left alone); fix 0 = none. */
    private var fix: Long,
    private var radiusKm: Int,
    /** Framed with the list's real height, not an estimate. */
    private var measured: Boolean,
) {
    constructor() : this(latest = 0, circleAsked = 0, fix = 0, radiusKm = 0, measured = false)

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
    }

    /**
     * The circle for position number [fix] (from 1) and [radiusKm] is to be shown;
     * [measured] when the space beside or above the list is known, not estimated.
     */
    fun circleMove(fix: Long, radiusKm: Int, measured: Boolean): CircleMove {
        val sameCircle = fix == this.fix && radiusKm == this.radiusKm
        // Same circle: only refine an estimated fit, once the list is measured.
        if (sameCircle && (this.measured || !measured)) return CircleMove.NONE
        this.fix = fix
        this.radiusKm = radiusKm
        this.measured = measured
        return if (stillWanted(circleAsked)) CircleMove.FIT else CircleMove.LEAVE
    }

    fun toArray() = longArrayOf(latest, circleAsked, fix, radiusKm.toLong(), if (measured) 1 else 0)

    companion object {
        fun fromArray(a: LongArray) = AutoCamera(a[0], a[1], a[2], a[3].toInt(), a[4] == 1L)

        /** Kept across rotation: a rebuilt screen must not move the camera back either. */
        val Saver = Saver<AutoCamera, LongArray>(save = { it.toArray() }, restore = { fromArray(it) })
    }
}
