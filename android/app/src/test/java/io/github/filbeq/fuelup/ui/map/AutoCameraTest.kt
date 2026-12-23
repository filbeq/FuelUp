package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.ui.map.CircleMove.FIT
import io.github.filbeq.fuelup.ui.map.CircleMove.LEAVE
import io.github.filbeq.fuelup.ui.map.CircleMove.NONE
import io.github.filbeq.fuelup.ui.map.CircleSpace.ESTIMATE
import io.github.filbeq.fuelup.ui.map.CircleSpace.KNOWN
import io.github.filbeq.fuelup.ui.map.CircleSpace.WAIT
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
        assertEquals(FIT, camera.circleMove(1, 10, ESTIMATE))
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 10, KNOWN))
        assertEquals(NONE, camera.circleMove(1, 10, KNOWN))
    }

    @Test
    fun secondFitRefinesAnUntouchedMapOnce() {
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 10, ESTIMATE))
        assertEquals(NONE, camera.circleMove(1, 10, ESTIMATE))
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        assertEquals(NONE, camera.circleMove(1, 10, KNOWN))
    }

    @Test
    fun launchPositionFramesAnUntouchedMap() {
        assertEquals(FIT, camera.circleMove(1, 5, KNOWN))
        // A fresher position, far enough to count as a new one.
        assertEquals(FIT, camera.circleMove(2, 5, KNOWN))
    }

    @Test
    fun launchPositionLeavesAMapMovedBeforeIt() {
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 5, KNOWN))
    }

    /** The location button with an earlier position known: the map waits for the new one, whatever the layout (issue #36). */
    @Test
    fun whileLocatingTheOldPositionIsntFramed() {
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        camera.askCircle()
        for (wide in listOf(true, false)) for (hasPrices in listOf(true, false)) {
            val space = circleSpace(located = false, readingCache = false, hasPrices = hasPrices, wide = wide, listMeasured = true)
            assertEquals("wide $wide, prices $hasPrices", WAIT, space)
            assertEquals(NONE, camera.circleMove(1, 10, space))
        }
        assertEquals(FIT, camera.circleMove(2, 10, circleSpace(located = true, readingCache = false, hasPrices = true, wide = true, listMeasured = false)))
    }

    @Test
    fun fresherLaunchPositionLeavesAMovedMap() {
        assertEquals(FIT, camera.circleMove(1, 5, KNOWN))
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(2, 5, KNOWN))
    }

    @Test
    fun fresherLaunchPositionLeavesASearchResult() {
        assertEquals(FIT, camera.circleMove(1, 5, KNOWN))
        val search = camera.ask()
        assertEquals(LEAVE, camera.circleMove(2, 5, KNOWN))
        assertTrue(camera.stillWanted(search))
    }

    @Test
    fun locationButtonMovesAMapMovedBefore() {
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        camera.userMoved()
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(2, 10, KNOWN))
    }

    @Test
    fun mapMovedWhileLocatingStaysUntilTheButtonIsTappedAgain() {
        camera.askCircle()
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 10, KNOWN))
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(2, 10, KNOWN))
    }

    @Test
    fun anotherRadiusMovesAMovedMap() {
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        camera.userMoved()
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 20, KNOWN))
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
        assertEquals(FIT, camera.circleMove(1, 10, ESTIMATE))
        camera.userMoved()
        // The side panel's width is known at once: measured, still without data.
        assertEquals(LEAVE, camera.rotated().circleMove(1, 10, KNOWN))
    }

    @Test
    fun rotationKeepsWhatWasFramed() {
        assertEquals(FIT, camera.circleMove(1, 10, ESTIMATE))
        // Untouched: the side panel's space is known, frame it there.
        val landscape = camera.rotated()
        assertEquals(FIT, landscape.circleMove(1, 10, KNOWN))
        assertEquals(NONE, landscape.rotated().circleMove(1, 10, KNOWN))
    }

    @Test
    fun locationButtonWorksWhenPositionsCountFromOneAgain() {
        // Android ended the app in the background: this state is restored, the position count isn't.
        camera.askCircle()
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        val restored = camera.rotated()
        restored.askCircle()
        assertEquals(FIT, restored.circleMove(1, 10, KNOWN))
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
        assertEquals(FIT, camera.circleMove(1, 5, KNOWN))
        val rotated = camera.rotated()
        rotated.mark()
        assertEquals(FIT, rotated.circleMove(2, 5, KNOWN))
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

    // Issue #26: the circle waits for the list it goes with, and is framed once.

    @Test
    fun spaceIsKnownOnceTheShownListIsMeasured() {
        assertEquals(WAIT, circleSpace(located = true, readingCache = true, hasPrices = false, wide = false, listMeasured = false))
        assertEquals(WAIT, circleSpace(located = true, readingCache = false, hasPrices = true, wide = false, listMeasured = false))
        assertEquals(KNOWN, circleSpace(located = true, readingCache = false, hasPrices = true, wide = false, listMeasured = true))
    }

    @Test
    fun sidePanelNeedsNoMeasuredList() {
        assertEquals(WAIT, circleSpace(located = true, readingCache = true, hasPrices = false, wide = true, listMeasured = false))
        assertEquals(KNOWN, circleSpace(located = true, readingCache = false, hasPrices = true, wide = true, listMeasured = false))
        assertEquals(ESTIMATE, circleSpace(located = true, readingCache = false, hasPrices = false, wide = true, listMeasured = false))
    }

    @Test
    fun savedPricesThatCannotBeReadEndTheWait() {
        val space = circleSpace(located = true, readingCache = false, hasPrices = false, wide = false, listMeasured = false)
        assertEquals(ESTIMATE, space)
        assertEquals(NONE, camera.circleMove(1, 5, WAIT))
        assertEquals(FIT, camera.circleMove(1, 5, space))
    }

    @Test
    fun launchFramesOnceAfterWaiting() {
        assertEquals(NONE, camera.circleMove(1, 5, WAIT))
        // A fresher position meanwhile: still one move, to it.
        assertEquals(NONE, camera.circleMove(2, 5, WAIT))
        assertEquals(FIT, camera.circleMove(2, 5, KNOWN))
        assertEquals(NONE, camera.circleMove(2, 5, KNOWN))
    }

    @Test
    fun anotherRadiusOrPositionWaitsForItsOwnList() {
        assertEquals(FIT, camera.circleMove(1, 5, KNOWN))
        camera.askCircle()
        assertEquals(NONE, camera.circleMove(1, 10, WAIT))
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        assertEquals(NONE, camera.circleMove(2, 10, WAIT))
        assertEquals(FIT, camera.circleMove(2, 10, KNOWN))
    }

    @Test
    fun listChangingLaterFramesNothing() {
        // Another fuel: the list is measured again, the circle is the same.
        assertEquals(FIT, camera.circleMove(1, 10, KNOWN))
        assertEquals(NONE, camera.circleMove(1, 10, WAIT))
        assertEquals(NONE, camera.circleMove(1, 10, KNOWN))
    }

    /** What the user does while the circle waits; the circle must not be framed then, or ever after. */
    private fun droppedForGood(userDoes: AutoCamera.() -> Unit) {
        for (rotate in listOf(false, true)) {
            var waiting = AutoCamera()
            waiting.askCircle()
            assertEquals(NONE, waiting.circleMove(1, 10, WAIT))
            waiting.userDoes()
            if (rotate) waiting = waiting.rotated()
            assertEquals(LEAVE, waiting.circleMove(1, 10, KNOWN))
            // E.g. the station's sheet is closed and the list measured again.
            assertEquals(NONE, waiting.circleMove(1, 10, WAIT))
            assertEquals(NONE, waiting.circleMove(1, 10, KNOWN))
            // Until asked for again.
            waiting.askCircle()
            assertEquals(FIT, waiting.circleMove(2, 10, KNOWN))
        }
    }

    @Test
    fun mapMovedOrStationTappedWhileWaitingDropsTheCircle() = droppedForGood { userMoved() }

    @Test
    fun searchResultPickedWhileWaitingDropsTheCircle() = droppedForGood { ask() }

    @Test
    fun searchAreaListOrClosingWhileWaitingDropsTheCircle() = droppedForGood { dropWaitingCircle() }

    @Test
    fun droppedCircleIsSettledEvenBeforeItsListIsMeasured() {
        // A station is selected: the list isn't on screen, so it is never measured.
        camera.askCircle()
        camera.userMoved()
        assertEquals(LEAVE, camera.circleMove(1, 10, WAIT))
        assertEquals(NONE, camera.circleMove(1, 10, KNOWN))
    }

    @Test
    fun searchOpenedBeforeTheLaunchPositionDropsTheCircle() {
        camera.dropWaitingCircle()
        assertEquals(LEAVE, camera.circleMove(1, 5, KNOWN))
    }

    @Test
    fun searchOpenedDuringTheFirstDownloadLeavesTheSecondFit() {
        assertEquals(FIT, camera.circleMove(1, 5, ESTIMATE))
        camera.dropWaitingCircle()
        assertEquals(LEAVE, camera.circleMove(1, 5, KNOWN))
    }

    @Test
    fun searchOpenedAfterTheCircleWasFramedChangesNothing() {
        assertEquals(FIT, camera.circleMove(1, 5, KNOWN))
        val station = camera.ask()
        camera.dropWaitingCircle()
        assertTrue(camera.stillWanted(station))
        // Without another place picked, a fresher launch position still frames.
        val untouched = AutoCamera()
        assertEquals(FIT, untouched.circleMove(1, 5, KNOWN))
        untouched.dropWaitingCircle()
        assertEquals(FIT, untouched.circleMove(2, 5, KNOWN))
    }
}
