package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.data.DataOrigin
import io.github.filbeq.fuelup.data.Snapshot
import io.github.filbeq.fuelup.data.StationDataJson
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When Settings says the Ministry only answers from Italy (issue #15). */
class MimitNoteTest {
    private fun snapshot(origin: DataOrigin): Snapshot {
        fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))
        return Snapshot(
            fixture("meta.json").use(StationDataJson::parseMeta),
            fixture("stations.json").use(StationDataJson::parseStations),
            origin,
        )
    }

    @Test
    fun shownWhenMimitAloneWasSilentAndThePricesAreTheCopy() {
        assertTrue(MapUiState(snapshot = snapshot(DataOrigin.PAGES), onlyMimitSilent = true).showMimitNote)
    }

    @Test
    fun hiddenWhenThePricesCameFromMimit() {
        assertFalse(MapUiState(snapshot = snapshot(DataOrigin.MIMIT), onlyMimitSilent = true).showMimitNote)
    }

    @Test
    fun hiddenWithNoPricesOnScreen() {
        assertFalse(MapUiState(snapshot = null, onlyMimitSilent = true).showMimitNote)
    }

    @Test
    fun hiddenWhenMimitWasNotTheOnlyOneSilent() {
        assertFalse(MapUiState(snapshot = snapshot(DataOrigin.PAGES), onlyMimitSilent = false).showMimitNote)
    }
}
