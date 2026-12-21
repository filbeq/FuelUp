package io.github.filbeq.fuelup.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadProgressTest {
    private val reports = mutableListOf<Int?>()

    @Test
    fun nothingIsReportedUntilEverySizeIsKnown() {
        val progress = DownloadProgress(2) { reports += it }
        progress.setTotal(0, 100)
        progress.add(0, 50)
        assertEquals(emptyList<Int?>(), reports)

        progress.setTotal(1, 100)
        assertEquals(listOf<Int?>(25), reports)
    }

    @Test
    fun bothSizesKnownGiveOnePercentageOverBothFiles() {
        val progress = DownloadProgress(2) { reports += it }
        progress.setTotal(0, 300)
        progress.setTotal(1, 100)
        progress.add(0, 100) // 100 of 400
        progress.add(1, 100) // 200 of 400
        progress.add(0, 199) // 399 of 400: still 99, rounded down
        progress.add(0, 1)
        assertEquals(listOf<Int?>(0, 25, 50, 99, 100), reports)
    }

    @Test
    fun onlyChangesOfTheWholePercentageAreReported() {
        val progress = DownloadProgress(1) { reports += it }
        progress.setTotal(0, 1000)
        repeat(30) { progress.add(0, 1) } // 3 per cent, 30 reads
        assertEquals(listOf<Int?>(0, 1, 2, 3), reports)
    }

    @Test
    fun anUnknownSizeMakesItIndeterminate() {
        val progress = DownloadProgress(2) { reports += it }
        progress.setTotal(0, 100)
        progress.setTotal(1, -1)
        progress.add(0, 50)
        progress.add(1, 50)
        assertEquals(listOf<Int?>(null), reports)
    }

    @Test
    fun zeroTotalIsComplete() {
        val progress = DownloadProgress(1) { reports += it }
        progress.setTotal(0, 0)
        assertEquals(listOf<Int?>(100), reports)
    }

    @Test
    fun moreBytesThanAnnouncedStopAt100() {
        val progress = DownloadProgress(1) { reports += it }
        progress.setTotal(0, 10)
        progress.add(0, 25)
        progress.add(0, 25)
        assertEquals(listOf<Int?>(0, 100), reports)
    }

    @Test
    fun neverGoesBack() {
        // A second file's size arriving late, larger than expected, would lower the share read.
        val progress = DownloadProgress(2) { reports += it }
        progress.setTotal(0, 100)
        progress.setTotal(1, 100)
        progress.add(0, 100) // 50 %
        progress.setTotal(1, 900) // 100 of 1000 would be 10 %
        progress.add(1, 900)
        assertEquals(listOf<Int?>(0, 50, 100), reports)
    }
}
