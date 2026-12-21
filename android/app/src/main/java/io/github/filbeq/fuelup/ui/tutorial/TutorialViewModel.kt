package io.github.filbeq.fuelup.ui.tutorial

import android.app.Application
import android.os.StrictMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.filbeq.fuelup.data.AppSettingsStore
import io.github.filbeq.fuelup.data.StationRepository
import io.github.filbeq.fuelup.data.Tutorial
import io.github.filbeq.fuelup.data.TutorialState
import io.github.filbeq.fuelup.data.TutorialStore
import java.io.File

/**
 * Whether the app opens on the first-run tutorial ([Tutorial.shouldShow]), and
 * remembers how far the user got: started when shown, seen when finished or
 * skipped.
 */
class TutorialViewModel(private val store: TutorialStore, hasCache: Boolean) : ViewModel() {
    /** Decided as the ViewModel is created, so the first frame is already the tutorial (no map flash). */
    val showAtStart: Boolean = Tutorial.shouldShow(store.load(), hasCache)

    init {
        // Closed before the end (swiped away, Back on the first page), it shows again.
        if (showAtStart) store.save(TutorialState.STARTED)
    }

    /** Finished or skipped: never shown again. */
    fun finish() {
        store.save(TutorialState.SEEN)
    }

    companion object {
        /** Builds the ViewModel with the app's files (`viewModel(factory = TutorialViewModel.Factory)`). */
        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                val store = TutorialStore(application.getSharedPreferences(AppSettingsStore.PREFS_NAME, Application.MODE_PRIVATE))
                // Read at once, like the settings (see SettingsViewModel): one tiny
                // file, already in memory, and two file-exists checks. Saving uses
                // SharedPreferences.apply(), which writes in the background.
                val oldPolicy = StrictMode.allowThreadDiskReads()
                try {
                    TutorialViewModel(store, StationRepository.hasCache(File(application.filesDir, "data")))
                } finally {
                    StrictMode.setThreadPolicy(oldPolicy)
                }
            }
        }
    }
}
