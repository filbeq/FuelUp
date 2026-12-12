package io.github.filbeq.fuelup.ui.settings

import android.content.SharedPreferences
import io.github.filbeq.fuelup.data.AppSettings
import io.github.filbeq.fuelup.data.AppSettingsStore
import io.github.filbeq.fuelup.data.MapStyleMode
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
}

/** SharedPreferences holding fixed strings; enough for [AppSettingsStore.load]. */
private class ReadOnlyPrefs(private val values: Map<String, String>) : SharedPreferences {
    override fun getString(key: String, defValue: String?): String? = values[key] ?: defValue
    override fun contains(key: String): Boolean = key in values
    override fun getAll(): Map<String, *> = values
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = defValues
    override fun getInt(key: String, defValue: Int): Int = defValue
    override fun getLong(key: String, defValue: Long): Long = defValue
    override fun getFloat(key: String, defValue: Float): Float = defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
    override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException("read-only")
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
}
