package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.FuelChoiceStore
import io.github.filbeq.fuelup.data.FuelKind
import io.github.filbeq.fuelup.data.ReadOnlyPrefs
import io.github.filbeq.fuelup.data.ServiceMode
import org.junit.Assert.assertEquals
import org.junit.Test

class MapViewModelTest {
    /**
     * Issue #11: the fuel button shows the very first value of
     * [MapViewModel.state]. If that value were the default ("Benzina · Self")
     * and the saved choice arrived with the data, the button would show the
     * wrong fuel until the cache was ready.
     *
     * Tests [MapViewModel.startState], the ViewModel's first state, not the
     * ViewModel itself: its `init` starts a coroutine on `viewModelScope`,
     * which throws in a JVM test (no Main dispatcher). Testing the ViewModel
     * would need kotlinx-coroutines-test or a different start-up (issue #10).
     */
    @Test
    fun firstStateHasTheSavedChoice() {
        val store = FuelChoiceStore(ReadOnlyPrefs(mapOf("fuel" to "DIESEL", "mode" to "SERVED")))
        assertEquals(FuelChoice(FuelKind.DIESEL, ServiceMode.SERVED), MapViewModel.startState(store).choice)
    }

    /** Before any data the app is reading its cache, not downloading: the date pill must not say "Download". */
    @Test
    fun startsByReadingTheCache() {
        val store = FuelChoiceStore(ReadOnlyPrefs(emptyMap()))
        assertEquals(DataStatus.ReadingCache, MapViewModel.startState(store).status)
    }
}
