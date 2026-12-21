package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.ui.map.CircleMove.FIT
import io.github.filbeq.fuelup.ui.map.CircleMove.LEAVE
import io.github.filbeq.fuelup.ui.map.CircleMove.NONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCameraTest {
    private val camera = AutoCamera()

    private fun AutoCamera.rotated() = AutoCamera.fromArray(toArray())

    @Test
    fun secondFitLeavesAMapMovedDuringTheDownload() {
        // Issue #17: located without data (list height estimated), dragged, then the data arrives.
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 10, measured = false))
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 10, measured = true))
        assertEquals(NONE, camera.circleMove(1, 10, measured = true))
    }

    @Test
    fun secondFitRefinesAnUntouchedMapOnce() {
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 10, measured = false))
        assertEquals(NONE, camera.circleMove(1, 10, measured = false))
        assertEquals(FIT, camera.circleMove(1, 10, measured = true))
        assertEquals(NONE, camera.circleMove(1, 10, measured = true))
    }

    @Test
    fun launchPositionFramesAnUntouchedMap() {
        assertEquals(FIT, camera.circleMove(1, 5, measured = true))
        // A fresher position, far enough to count as a new one.
        assertEquals(FIT, camera.circleMove(2, 5, measured = true))
    }

    @Test
    fun launchPositionLeavesAMapMovedBeforeIt() {
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 5, measured = true))
    }

    @Test
    fun fresherLaunchPositionLeavesAMovedMap() {
        assertEquals(FIT, camera.circleMove(1, 5, measured = true))
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(2, 5, measured = true))
    }

    @Test
    fun fresherLaunchPositionLeavesASearchResult() {
        assertEquals(FIT, camera.circleMove(1, 5, measured = true))
        val search = camera.ask()
        assertEquals(LEAVE, camera.circleMove(2, 5, measured = true))
        assertTrue(camera.stillWanted(search))
    }

    @Test
    fun locationButtonMovesAMapMovedBefore() {
        assertEquals(FIT, camera.circleMove(1, 10, measured = true))
        camera.userMoved()
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(2, 10, measured = true))
    }

    @Test
    fun mapMovedWhileLocatingStaysUntilTheButtonIsTappedAgain() {
        camera.askCircle()
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 10, measured = true))
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(2, 10, measured = true))
    }

    @Test
    fun anotherRadiusMovesAMovedMap() {
        assertEquals(FIT, camera.circleMove(1, 10, measured = true))
        camera.userMoved()
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 20, measured = true))
    }

    @Test
    fun requestIsDroppedAfterAMoveOrANewerRequest() {
        val first = camera.ask()
        assertTrue(camera.stillWanted(first))
        val second = camera.ask()
        assertFalse(camera.stillWanted(first))
        assertTrue(camera.stillWanted(second))
        camera.userMoved()
        assertFalse(camera.stillWanted(second))
        val third = camera.ask()
        camera.askCircle()
        assertFalse(camera.stillWanted(third))
    }

    @Test
    fun rotationDuringTheDownloadLeavesAMovedMap() {
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 10, measured = false))
        camera.userMoved()
        // The side panel's width is known at once: measured, still without data.
        assertEquals(LEAVE, camera.rotated().circleMove(1, 10, measured = true))
    }

    @Test
    fun rotationKeepsWhatWasFramed() {
        assertEquals(FIT, camera.circleMove(1, 10, measured = false))
        // Untouched: the side panel's space is known, frame it there.
        val landscape = camera.rotated()
        assertEquals(FIT, landscape.circleMove(1, 10, measured = true))
        assertEquals(NONE, landscape.rotated().circleMove(1, 10, measured = true))
    }

    @Test
    fun locationButtonWorksWhenPositionsCountFromOneAgain() {
        // Android ended the app in the background: this state is restored, the position count isn't.
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 10, measured = true))
        val restored = camera.rotated()
        restored.askCircle()
        assertEquals(FIT, restored.circleMove(1, 10, measured = true))
    }

    @Test
    fun rotationMarkCancelsNoPendingRequest() {
        // Issue #16: keeping the selected station in view isn't a user action.
        camera.askCircle()
        val search = camera.ask()
        val rotated = camera.rotated()
        val keep = rotated.mark()
        assertTrue(rotated.stillWanted(search))
        assertTrue(rotated.stillWanted(keep))
    }

    @Test
    fun rotationMarkLeavesALaterCircleToBeFramed() {
        // A fresher launch fix arriving just after a rotation still frames an untouched map.
        assertEquals(FIT, camera.circleMove(1, 5, measured = true))
        val rotated = camera.rotated()
        rotated.mark()
        assertEquals(FIT, rotated.circleMove(2, 5, measured = true))
    }

    @Test
    fun userMoveAfterTheRotationCancelsTheKeepInView() {
        val dragged = camera.rotated()
        val keep = dragged.mark()
        dragged.userMoved()
        assertFalse(dragged.stillWanted(keep))
        // A search result picked while the layout settles wins too.
        val searched = camera.rotated()
        val mark = searched.mark()
        searched.ask()
        assertFalse(searched.stillWanted(mark))
    }
}
