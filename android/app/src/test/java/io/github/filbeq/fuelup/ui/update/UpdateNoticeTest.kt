package io.github.filbeq.fuelup.ui.update

import io.github.filbeq.fuelup.data.DataOrigin
import io.github.filbeq.fuelup.data.DataSource
import io.github.filbeq.fuelup.data.Snapshot
import io.github.filbeq.fuelup.data.StationDataJson
import io.github.filbeq.fuelup.ui.map.DataStatus
import io.github.filbeq.fuelup.ui.map.MapUiState
import io.github.filbeq.fuelup.ui.map.NearMeState
import io.github.filbeq.fuelup.ui.map.NearMeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNoticeTest {
    private val prices = Snapshot(
        meta = resource(DataSource.META_FILE).use(StationDataJson::parseMeta),
        stations = resource(DataSource.STATIONS_FILE).use(StationDataJson::parseStations),
        origin = DataOrigin.PAGES,
    )

    private fun resource(name: String) = checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))

    private fun may(
        data: MapUiState = MapUiState(snapshot = prices, status = DataStatus.Ready),
        nearMe: NearMeState = NearMeState(),
        covered: Boolean = false,
        searchOpen: Boolean = false,
        fuelPanelOpen: Boolean = false,
        stationSelected: Boolean = false,
    ) = mayShowUpdateNotice(data, nearMe, covered, searchOpen, fuelPanelOpen, stationSelected)

    @Test
    fun overAQuietMap() {
        assertTrue(may())
    }

    @Test
    fun eachThingOpenHoldsItBack() {
        assertFalse(may(covered = true))
        assertFalse(may(searchOpen = true))
        assertFalse(may(fuelPanelOpen = true))
        assertFalse(may(stationSelected = true))
    }

    /** Without prices: only while the first download may still end well. An error never holds it back. */
    @Test
    fun withoutPricesItWaitsOnlyForTheFirstDownload() {
        val waits = setOf(DataStatus.ReadingCache, DataStatus.Loading)
        for (status in DataStatus.entries) assertEquals("$status", status !in waits, may(MapUiState(status = status)))
    }

    /** With saved prices: also when their refresh is running, failed, or needs a newer app. */
    @Test
    fun withPricesItNeverWaitsForTheRefresh() {
        for (status in DataStatus.entries) assertTrue("$status", may(MapUiState(snapshot = prices, status = status)))
    }

    @Test
    fun nearMeListIsFineItsMessagesAreNot() {
        for (status in NearMeStatus.entries) {
            assertEquals("$status", status == NearMeStatus.Located, may(nearMe = NearMeState(open = true, status = status)))
            assertTrue("$status, closed", may(nearMe = NearMeState(open = false, status = status)))
        }
    }
}
