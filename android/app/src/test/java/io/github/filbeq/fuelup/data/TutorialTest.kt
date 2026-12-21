package io.github.filbeq.fuelup.data

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialTest {
    @Test
    fun firstRunShowsIt() {
        assertTrue(Tutorial.shouldShow(TutorialState.NONE, hasCache = false))
    }

    @Test
    fun existingUsersWithPricesDontGetIt() {
        assertFalse(Tutorial.shouldShow(TutorialState.NONE, hasCache = true))
    }

    @Test
    fun closedHalfwayShowsAgainEvenIfTheDownloadFinished() {
        assertTrue(Tutorial.shouldShow(TutorialState.STARTED, hasCache = false))
        assertTrue(Tutorial.shouldShow(TutorialState.STARTED, hasCache = true))
    }

    @Test
    fun onceSeenNeverAgainNotEvenAfterAFailedDownload() {
        assertFalse(Tutorial.shouldShow(TutorialState.SEEN, hasCache = true))
        assertFalse(Tutorial.shouldShow(TutorialState.SEEN, hasCache = false))
    }

    @Test
    fun storedValues() {
        assertEquals(TutorialState.NONE, TutorialState.decode(null))
        assertEquals(TutorialState.NONE, TutorialState.decode("DONE")) // unknown
        assertEquals(TutorialState.NONE, TutorialState.decode("seen")) // case matters
        TutorialState.entries.forEach { assertEquals(it, TutorialState.decode(it.name)) }
    }

    @Test
    fun storeSavesAndLoads() {
        val prefs = MemoryPrefs(mapOf("theme" to "DARK"))
        val store = TutorialStore(prefs)
        assertEquals(TutorialState.NONE, store.load())
        store.save(TutorialState.STARTED)
        assertEquals(TutorialState.STARTED, store.load())
        store.save(TutorialState.SEEN)
        assertEquals(TutorialState.SEEN, TutorialStore(prefs).load())
        assertEquals("DARK", prefs.getString("theme", null)) // other settings untouched
    }

    @Test
    fun hasCacheNeedsBothFiles() {
        val dir = Files.createTempDirectory("cache").toFile()
        try {
            assertFalse(StationRepository.hasCache(File(dir, "missing")))
            assertFalse(StationRepository.hasCache(dir))
            File(dir, DataSource.META_FILE).writeText("{}")
            assertFalse(StationRepository.hasCache(dir))
            File(dir, DataSource.STATIONS_FILE).writeText("{}")
            assertTrue(StationRepository.hasCache(dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
