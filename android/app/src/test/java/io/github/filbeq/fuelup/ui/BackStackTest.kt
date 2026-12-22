package io.github.filbeq.fuelup.ui

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackTest {
    private val settings = listOf(MapRoute, SettingsRoute)
    private val replay = listOf(MapRoute, SettingsRoute, TutorialRoute)

    private fun stack(screens: List<NavKey>) = screens.toMutableList()

    @Test
    fun aDoubleTapOpensTheTutorialOnce() {
        val stack = stack(settings)
        stack.openTutorial()
        assertEquals(replay, stack)
        stack.openTutorial()
        assertEquals(replay, stack)
    }

    @Test
    fun aDoubleTapOnCloseKeepsSettings() {
        val stack = stack(replay)
        stack.closeTutorial()
        assertEquals(settings, stack)
        stack.closeTutorial()
        assertEquals(settings, stack)
    }

    @Test
    fun nearMeLeavesOnlyTheMapAndCountsOnce() {
        val stack = stack(replay)
        assertTrue(stack.leaveTutorialForMap())
        assertEquals(listOf(MapRoute), stack)
        assertFalse(stack.leaveTutorialForMap())
        assertEquals(listOf(MapRoute), stack)
    }

    @Test
    fun nothingHappensFromAnotherScreen() {
        for (screens in listOf(listOf(MapRoute), listOf(MapRoute, AboutRoute), settings + AboutRoute)) {
            val stack = stack(screens)
            stack.openTutorial()
            stack.closeTutorial()
            assertFalse(stack.leaveTutorialForMap())
            assertEquals(screens, stack)
        }
    }
}
