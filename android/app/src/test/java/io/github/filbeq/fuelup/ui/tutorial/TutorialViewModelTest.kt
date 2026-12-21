package io.github.filbeq.fuelup.ui.tutorial

import io.github.filbeq.fuelup.data.MemoryPrefs
import io.github.filbeq.fuelup.data.TutorialState
import io.github.filbeq.fuelup.data.TutorialStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialViewModelTest {
    @Test
    fun shownOnAFirstRunAndCountedAsStarted() {
        val store = TutorialStore(MemoryPrefs())
        assertTrue(TutorialViewModel(store, hasCache = false).showAtStart)
        assertEquals(TutorialState.STARTED, store.load())
    }

    @Test
    fun leftHalfwayShowsAgainAfterTheDownload() {
        val store = TutorialStore(MemoryPrefs())
        TutorialViewModel(store, hasCache = false)
        assertTrue(TutorialViewModel(store, hasCache = true).showAtStart)
    }

    @Test
    fun finishedNeverAgain() {
        val store = TutorialStore(MemoryPrefs())
        TutorialViewModel(store, hasCache = false).finish()
        assertEquals(TutorialState.SEEN, store.load())
        assertFalse(TutorialViewModel(store, hasCache = false).showAtStart)
        assertEquals(TutorialState.SEEN, store.load())
    }

    @Test
    fun notShownToUsersWithPricesAndNothingSaved() {
        val prefs = MemoryPrefs()
        assertFalse(TutorialViewModel(TutorialStore(prefs), hasCache = true).showAtStart)
        assertFalse(prefs.contains("tutorial"))
    }
}
