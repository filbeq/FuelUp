package io.github.filbeq.fuelup.ui.settings

import io.github.filbeq.fuelup.data.AppSettings
import io.github.filbeq.fuelup.data.AppSettingsStore
import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.ReadOnlyPrefs
import io.github.filbeq.fuelup.data.SlowFirstSave
import io.github.filbeq.fuelup.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsViewModelTest {
    /**
     * Issue #9: the map picks its first style from the very first value of
     * [SettingsViewModel.settings]. If that value were the default (automatic
     * map style) and the saved one arrived later from a coroutine, the map
     * would load the light style and then switch to the dark one (a flash).
     * No coroutine runs here (no Main dispatcher in a JVM test), so this only
     * passes if the saved settings are read when the ViewModel is created.
     */
    @Test
    fun firstValueIsTheSavedSetting() {
        val store = AppSettingsStore(ReadOnlyPrefs(mapOf("theme" to "LIGHT", "mapStyle" to "DARK")))
        val viewModel = SettingsViewModel(store)
        assertEquals(AppSettings(ThemeMode.LIGHT, MapStyleMode.DARK), viewModel.settings.value)
    }

    /** Two quick taps: the last choice is the one saved, even if the first save is slow (issue #38). */
    @Test
    fun theLastOfTwoQuickChoicesIsSaved() {
        val prefs = SlowFirstSave()
        val viewModel = SettingsViewModel(AppSettingsStore(prefs))
        viewModel.setMapStyle(MapStyleMode.LIGHT)
        prefs.awaitFirst()
        viewModel.setMapStyle(MapStyleMode.DARK)
        prefs.awaitBoth()
        assertEquals(MapStyleMode.DARK, AppSettingsStore(prefs).load().mapStyle)
    }
}
