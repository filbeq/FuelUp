package io.github.filbeq.fuelup.ui.update

import android.app.Application
import android.os.StrictMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.filbeq.fuelup.BuildConfig
import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.data.AppReleases
import io.github.filbeq.fuelup.data.AppSettingsStore
import io.github.filbeq.fuelup.data.AppVersion
import io.github.filbeq.fuelup.data.HttpFetcher
import io.github.filbeq.fuelup.data.ServerException
import io.github.filbeq.fuelup.data.UpdatePolicy
import io.github.filbeq.fuelup.data.UpdateStore
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

data class UpdateState(
    /** The newest version out, if newer than the installed one: the row in Settings. */
    val available: AppVersion? = null,
    /** No notice was shown yet for [available]: it waits for a quiet moment on the map. */
    val noticeDue: Boolean = false,
    /** The notice is on screen; kept across rotation. */
    val noticeOpen: Boolean = false,
)

/**
 * Whether a newer version of the app is out (issue #7). It knows nothing about
 * the prices, so it works also when they are current, or can't be downloaded.
 * Every failure is silent: what was found before stays.
 *
 * [fetchReleases] asks GitHub (on [ioDispatcher]); null in builds without the
 * check, which then never find anything.
 */
class UpdateViewModel(
    private val store: UpdateStore,
    private val installed: AppVersion?,
    private val fetchReleases: (() -> String)?,
    private val clock: () -> Instant = Instant::now,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    // Found on an earlier day and not installed yet: known at once, without asking again.
    private val _state = MutableStateFlow(if (fetchReleases == null) UpdateState() else UpdateState().withNewest(store.newest))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checkJob: Job? = null

    /**
     * Asks GitHub, if it hasn't answered yet today. Any answer counts, also an
     * error or the limit on requests, which phones behind one mobile network
     * address share: no more requests until tomorrow. No answer (offline,
     * timeout) doesn't count: the next call asks again.
     */
    fun checkIfDue() {
        val fetch = fetchReleases ?: return
        val installed = installed ?: return
        if (checkJob?.isActive == true || !UpdatePolicy.isDue(store.checkedOn, clock())) return
        checkJob = viewModelScope.launch {
            try {
                val newest = withContext(ioDispatcher) { AppReleases.newest(fetch(), installed) }
                PerfLog.log("update check: newest release to install: $newest")
                store.newest = newest
                _state.update { it.withNewest(newest) }
            } catch (e: ServerException) {
                PerfLog.log("update check: HTTP ${e.code}")
            } catch (e: SerializationException) {
                PerfLog.log("update check: unreadable answer")
            } catch (e: IOException) {
                PerfLog.log("update check: no answer (${e.javaClass.simpleName})")
                return@launch
            }
            store.checkedOn = UpdatePolicy.today(clock())
        }
    }

    /** The moment is right: shows the notice, and never again for this version. */
    fun showNotice() {
        val state = _state.value
        if (!state.noticeDue) return
        store.noticeShown = state.available
        _state.update { it.copy(noticeDue = false, noticeOpen = true) }
    }

    fun closeNotice() = _state.update { it.copy(noticeOpen = false) }

    private fun UpdateState.withNewest(newest: AppVersion?): UpdateState {
        val available = newest?.takeIf { installed != null && it > installed }
        val shown = store.noticeShown
        return copy(
            available = available,
            // Only above the last one shown: a release withdrawn since doesn't bring back an older notice.
            noticeDue = available != null && (shown == null || available > shown),
            noticeOpen = noticeOpen && available != null,
        )
    }

    companion object {
        /** Builds the ViewModel with the app's settings file (`viewModel(factory = UpdateViewModel.Factory)`). */
        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                val store = UpdateStore(application.getSharedPreferences(AppSettingsStore.PREFS_NAME, Application.MODE_PRIVATE))
                // Written so that R8 drops the request from builds without the check (Play Store).
                val fetchReleases: (() -> String)? = if (BuildConfig.UPDATE_CHECK) {
                    {
                        HttpFetcher(userAgent = "FuelUp/${BuildConfig.VERSION_NAME} (Android)")
                            .open(AppReleases.API_URL).use { it.readBytes().decodeToString() }
                    }
                } else {
                    null
                }
                // Read at once, like the settings: one tiny file, already in memory.
                val oldPolicy = StrictMode.allowThreadDiskReads()
                try {
                    UpdateViewModel(
                        store = store,
                        installed = AppVersion.parse(BuildConfig.TEST_APP_VERSION.ifEmpty { BuildConfig.VERSION_NAME }),
                        fetchReleases = fetchReleases,
                    )
                } finally {
                    StrictMode.setThreadPolicy(oldPolicy)
                }
            }
        }
    }
}
