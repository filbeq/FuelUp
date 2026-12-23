package io.github.filbeq.fuelup.ui.settings

import android.app.Application
import android.os.StrictMode
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.filbeq.fuelup.data.AppSettings
import io.github.filbeq.fuelup.data.AppSettingsStore
import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** App languages offered in Settings. SYSTEM = follow the phone's language. */
enum class AppLanguage(val tag: String) { SYSTEM(""), ITALIAN("it"), ENGLISH("en") }

/**
 * Theme, map style and language. Theme and map style are saved by us; the
 * language by AppCompat (Android < 13) or the system (13+), which also keeps
 * it in sync with the system's per-app language setting.
 */
class SettingsViewModel(private val store: AppSettingsStore) : ViewModel() {
    // Read at once, not in a background coroutine: the map picks its first
    // style from the first value, and a default first ("automatic") made it
    // load the light style and then switch to a saved dark one (issue #9).
    private val _settings = MutableStateFlow(store.load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    // One save at a time, in order: a quick second choice must not be overwritten by the first (issue #38).
    private val saveDispatcher = Dispatchers.IO.limitedParallelism(1)

    fun setTheme(theme: ThemeMode) {
        update { it.copy(theme = theme) }
        // Recreates the screen in the new mode.
        AppCompatDelegate.setDefaultNightMode(theme.nightMode())
    }

    fun setMapStyle(mapStyle: MapStyleMode) {
        update { it.copy(mapStyle = mapStyle) }
    }

    /** The language currently applied to the app. */
    fun language(): AppLanguage {
        val tag = AppCompatDelegate.getApplicationLocales().get(0)?.language.orEmpty()
        return AppLanguage.entries.firstOrNull { it.tag == tag && it != AppLanguage.SYSTEM } ?: AppLanguage.SYSTEM
    }

    /** Switches the app language (recreates the screen); AppCompat/the system remember it. */
    fun setLanguage(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }

    private fun update(change: (AppSettings) -> AppSettings) {
        _settings.update(change)
        val saved = _settings.value
        viewModelScope.launch(saveDispatcher) { store.save(saved) }
    }

    companion object {
        /** Builds the ViewModel with the app's settings file (`viewModel(factory = SettingsViewModel.Factory)`). */
        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                val store = AppSettingsStore(application.getSharedPreferences(AppSettingsStore.PREFS_NAME, Application.MODE_PRIVATE))
                // The ViewModel reads the settings as it is created (see there). One
                // tiny file, normally already in memory (MainActivity read it just
                // before): allowed on the main thread on purpose.
                val oldPolicy = StrictMode.allowThreadDiskReads()
                try {
                    SettingsViewModel(store)
                } finally {
                    StrictMode.setThreadPolicy(oldPolicy)
                }
            }
        }
    }
}

fun ThemeMode.nightMode(): Int = when (this) {
    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
}
