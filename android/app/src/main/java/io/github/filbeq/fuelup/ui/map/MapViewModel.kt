package io.github.filbeq.fuelup.ui.map

import android.app.Application
import android.os.StrictMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.filbeq.fuelup.BuildConfig
import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.data.AppSettingsStore
import io.github.filbeq.fuelup.data.DataOrigin
import io.github.filbeq.fuelup.data.FavoriteStation
import io.github.filbeq.fuelup.data.Favorites
import io.github.filbeq.fuelup.data.FavoritesStore
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.FuelChoiceStore
import io.github.filbeq.fuelup.data.HttpFetcher
import io.github.filbeq.fuelup.data.LoadProgress
import io.github.filbeq.fuelup.data.PriceRanking
import io.github.filbeq.fuelup.data.RankedPrice
import io.github.filbeq.fuelup.data.RefreshResult
import io.github.filbeq.fuelup.data.Snapshot
import io.github.filbeq.fuelup.data.StationRepository
import io.github.filbeq.fuelup.data.StationSearch
import io.github.filbeq.fuelup.data.standardFuelIndices
import io.github.filbeq.fuelup.data.station
import io.github.filbeq.fuelup.map.StationLayers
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
import java.io.File
import java.time.Instant

/**
 * Prices compared for one fuel and service mode ([choice]), by station id
 * (stations not selling it are absent), and the stations as [geoJson] for the
 * map made from them. One object: comparing prices takes a moment after a fuel
 * is picked, and until then the old ones must not pass for the new fuel's (issue #31).
 */
class RankedPrices(val choice: FuelChoice, val byStation: Map<Int, RankedPrice>, val geoJson: String)

/** What the data part of the map screen shows. */
data class MapUiState(
    /** The data on screen; null until the cache is read or the first download ends. */
    val snapshot: Snapshot? = null,
    val status: DataStatus = DataStatus.ReadingCache,
    /** The fuel the user picked; remembered across launches. [prices] follow a moment later. */
    val choice: FuelChoice = FuelChoice.Default,
    /** [snapshot]'s prices compared, prepared off the main thread; null until the first are ready. */
    val prices: RankedPrices? = null,
    /** When the server was last asked for new data (null = never). */
    val lastChecked: Instant? = null,
    /** See [StationRepository.onlyMimitSilent]. */
    val onlyMimitSilent: Boolean = false,
    /** "Update data now" in Settings. */
    val manualUpdate: ManualUpdate = ManualUpdate.Idle,
    /** Search over [snapshot]; null until built (off the main thread, after the map data). */
    val search: StationSearch? = null,
    /** Starred stations, newest first; kept on the phone (see [FavoritesStore]). */
    val favorites: List<FavoriteStation> = emptyList(),
    /**
     * How far the download goes while there are no prices on screen (the
     * first-run card, issue #19); null otherwise, and once the refresh ends.
     */
    val progress: LoadProgress? = null,
) {
    /** The fuel [ranking] and [stationsGeoJson] are for: what lists, station details and search say they show. */
    val rankedChoice: FuelChoice get() = prices?.choice ?: choice
    val ranking: Map<Int, RankedPrice> get() = prices?.byStation.orEmpty()
    val stationsGeoJson: String? get() = prices?.geoJson

    /**
     * Settings → Data says that the Ministry only answers from Italy and the
     * prices come from FuelUp's copy: only when a block is plausible and the
     * prices on screen really are the copy's (issue #15).
     */
    val showMimitNote: Boolean get() = onlyMimitSilent && snapshot?.origin == DataOrigin.PAGES
}

/** State of the "Update data now" button in Settings. */
sealed interface ManualUpdate {
    data object Idle : ManualUpdate
    data object Running : ManualUpdate
    /** Finished; shown in Settings until the next run. */
    data class Done(val result: RefreshResult) : ManualUpdate
}

enum class DataStatus {
    /** At start-up: reading the prices saved on the phone (nothing is downloaded yet). */
    ReadingCache,
    /** Talking to the server (and downloading, if there is newer data). */
    Loading,
    /** Showing the newest data available. */
    Ready,
    /** No connection: showing the cache, if any. */
    Offline,
    /** Server error or invalid download: showing the cache, if any. */
    Failed,
    /** Published data needs a newer app: showing the cache, if any. */
    UpdateRequired,
}

/**
 * Loads the station data when the app starts: the cache first (shown at once),
 * then a refresh from the server if newer data can exist. All file and network
 * work runs on background threads; the ViewModel survives screen rotation.
 *
 * Built by [Factory] in the app; tests pass their own stores, dispatchers and
 * [scope] (it becomes `viewModelScope`; the default is lifecycle's own, on the
 * main thread).
 * [lazyRepository] and [lazyFavoritesStore] are lazy: the first use is always on a
 * background thread, since Android touches the disk when it first resolves
 * `filesDir` or opens a SharedPreferences file.
 */
class MapViewModel(
    lazyRepository: Lazy<StationRepository>,
    private val choiceStore: FuelChoiceStore,
    lazyFavoritesStore: Lazy<FavoritesStore>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val rankDispatcher: CoroutineDispatcher = Dispatchers.Default,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val repository by lazyRepository
    private val favoritesStore by lazyFavoritesStore

    // The saved fuel is read at once, not in the start-up coroutine: the fuel
    // button shows the first value, and a default first showed "Benzina · Self"
    // until the cache was ready (issue #11).
    private val _state = MutableStateFlow(startState(choiceStore))
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    // One at a time, so quick taps are saved in order.
    private val saveDispatcher = ioDispatcher.limitedParallelism(1)

    init {
        refreshJob = viewModelScope.launch {
            // Already the saved choice (see _state): the prices are ranked once, for it.
            val choice = _state.value.choice
            val favorites = withContext(ioDispatcher) { favoritesStore.load() }
            val cached = withContext(ioDispatcher) { PerfLog.timeWithHeap("cache") { repository.loadCached() } }
            val prepared = cached?.let { prepare(it, choice) }
            val lastChecked = withContext(ioDispatcher) { repository.lastMetaCheck() }
            // Update, don't replace: a fuel picked or "Update data now" tapped meanwhile stays (issue #10).
            _state.update {
                it.copy(
                    snapshot = cached,
                    prices = prepared,
                    status = DataStatus.Loading,
                    lastChecked = lastChecked,
                    favorites = favorites,
                )
            }
            PerfLog.mark("cached stations ready for the map")
            if (cached != null) {
                rerankIfAnotherFuel(cached, choice)
                refreshFavorites(cached)
                viewModelScope.launch { buildSearch(cached) }
            }
            refresh(force = false)
        }
    }

    /** The user picked another fuel or service mode: remember it and redraw the map. */
    fun setChoice(choice: FuelChoice) {
        if (choice == _state.value.choice) return
        _state.update { it.copy(choice = choice) }
        viewModelScope.launch {
            withContext(saveDispatcher) { choiceStore.save(choice) }
            // No data yet: the start-up ranks the prices for the choice it finds.
            val snapshot = _state.value.snapshot ?: return@launch
            rerank(snapshot, choice)
        }
    }

    /** Another fuel picked while [snapshot]'s prices were ranked for [ranked]: ranks them for it, as [setChoice] does. */
    private fun rerankIfAnotherFuel(snapshot: Snapshot, ranked: FuelChoice) {
        val current = _state.value.choice
        if (current != ranked) viewModelScope.launch { rerank(snapshot, current) }
    }

    /** Ranks [snapshot]'s prices for [choice] and shows them, unless the fuel or the data changed meanwhile. */
    private suspend fun rerank(snapshot: Snapshot, choice: FuelChoice) {
        val prepared = prepare(snapshot, choice)
        // Ignore a result that arrives after the user already picked something else.
        _state.update {
            if (it.choice == choice && it.snapshot === snapshot) {
                it.copy(prices = prepared)
            } else {
                it
            }
        }
    }

    /** The star in the station sheet: adds station [id] to the favourites, or removes it. */
    fun toggleFavorite(id: Int) {
        val file = _state.value.snapshot?.stations ?: return
        val station = file.station(id) ?: return
        updateFavorites { Favorites.toggle(it, station, file) }
    }

    /** Removes a favourite (also one missing from the data). */
    fun removeFavorite(id: Int) = updateFavorites { Favorites.remove(it, id) }

    /** Moves the star from a favourite missing from the data to station [newId], registered at the same spot. */
    fun replaceFavorite(old: FavoriteStation, newId: Int) {
        val file = _state.value.snapshot?.stations ?: return
        val station = file.station(newId) ?: return
        updateFavorites { Favorites.replace(it, old, station, file) }
    }

    /** Names, positions and "last seen" dates from newly shown data. */
    private fun refreshFavorites(snapshot: Snapshot) = updateFavorites { Favorites.refresh(it, snapshot.stations) }

    private fun updateFavorites(change: (List<FavoriteStation>) -> List<FavoriteStation>) {
        val old = _state.value.favorites
        val new = change(old)
        if (new == old) return
        _state.update { it.copy(favorites = new) }
        viewModelScope.launch(saveDispatcher) { favoritesStore.save(new) }
    }

    /** "Retry" button: check the server now, ignoring the hourly limit. */
    fun retry() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch { refresh(force = true) }
    }

    /**
     * "Update data now": asks the server even if the cache is already current
     * (see [StationRepository.refresh]), after any refresh already running.
     */
    fun updateNow() {
        if (_state.value.manualUpdate == ManualUpdate.Running) return
        _state.update { it.copy(manualUpdate = ManualUpdate.Running) }
        val running = refreshJob
        refreshJob = viewModelScope.launch {
            running?.join()
            val result = refresh(force = true, manual = true)
            _state.update { it.copy(manualUpdate = ManualUpdate.Done(result)) }
        }
    }

    private suspend fun refresh(force: Boolean, manual: Boolean = false): RefreshResult {
        _state.update { it.copy(status = DataStatus.Loading) }
        val current = _state.value.snapshot
        // Only shown while there are no prices on screen; otherwise not kept, so a
        // background download doesn't recompose the map screen at every percent.
        val onProgress: (LoadProgress) -> Unit =
            if (current == null) { progress -> _state.update { it.copy(progress = progress) } } else { _ -> }
        val (result, lastChecked) = withContext(ioDispatcher) {
            val result = PerfLog.timeWithHeap("refresh") { repository.refresh(current, force, manual, onProgress) }
            PerfLog.log("refresh result: ${if (result is RefreshResult.Updated) "Updated, data from ${result.snapshot.origin}" else result}")
            result to repository.lastMetaCheck()
        }
        val choice = _state.value.choice
        val prepared = (result as? RefreshResult.Updated)?.let { prepare(it.snapshot, choice) }
        _state.update {
            when (result) {
                RefreshResult.UpToDate -> it.copy(status = DataStatus.Ready)
                is RefreshResult.Updated -> it.copy(
                    snapshot = result.snapshot,
                    prices = prepared,
                    status = DataStatus.Ready,
                    search = null,
                )
                RefreshResult.Offline -> it.copy(status = DataStatus.Offline)
                RefreshResult.Failed -> it.copy(status = DataStatus.Failed)
                RefreshResult.UpdateRequired -> it.copy(status = DataStatus.UpdateRequired)
            }.copy(lastChecked = lastChecked, onlyMimitSilent = repository.onlyMimitSilent, progress = null)
        }
        if (result is RefreshResult.Updated) {
            rerankIfAnotherFuel(result.snapshot, choice)
            refreshFavorites(result.snapshot)
            viewModelScope.launch { buildSearch(result.snapshot) }
        }
        return result
    }

    /** Builds the search for [snapshot] once the map shows it; kept unless newer data replaced it meanwhile. */
    private suspend fun buildSearch(snapshot: Snapshot) {
        val search = withContext(Dispatchers.Default) {
            PerfLog.timeWithHeap("build search index") { StationSearch.build(snapshot.stations) }
        }
        _state.update { if (it.snapshot === snapshot) it.copy(search = search) else it }
    }

    /** Compares prices for [choice] and builds the map data, off the main thread. */
    private suspend fun prepare(snapshot: Snapshot, choice: FuelChoice): RankedPrices = withContext(rankDispatcher) {
        val stations = snapshot.stations.stations
        val ranking = PerfLog.time("rank prices (${choice.fuel} ${choice.mode})") {
            PriceRanking.rank(stations, choice, snapshot.stations.standardFuelIndices(choice.fuel))
        }
        val geoJson = PerfLog.time("build GeoJSON") { StationLayers.buildGeoJson(stations, ranking) }
        RankedPrices(choice, ranking, geoJson)
    }

    companion object {
        /** The state before any data: the saved fuel choice, so the first frame already shows it. */
        internal fun startState(choiceStore: FuelChoiceStore) = MapUiState(choice = choiceStore.load())

        /** Builds the ViewModel with the app's files (`viewModel(factory = MapViewModel.Factory)`). */
        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                val choiceStore = FuelChoiceStore(
                    application.getSharedPreferences(AppSettingsStore.PREFS_NAME, Application.MODE_PRIVATE),
                )
                val repository = lazy {
                    StationRepository(
                        dir = File(application.filesDir, "data"),
                        fetcher = HttpFetcher(userAgent = "FuelUp/${BuildConfig.VERSION_NAME} (Android)"),
                        trace = { label, ms -> PerfLog.log("$label: $ms ms") },
                    )
                }
                val favoritesStore = lazy {
                    FavoritesStore(application.getSharedPreferences(FavoritesStore.PREFS_NAME, Application.MODE_PRIVATE))
                }
                // The ViewModel reads the saved fuel as it is created (see there). One
                // tiny file, normally already in memory (MainActivity read it for the
                // theme): allowed on the main thread on purpose, as in SettingsViewModel.
                val oldPolicy = StrictMode.allowThreadDiskReads()
                try {
                    MapViewModel(repository, choiceStore, favoritesStore)
                } finally {
                    StrictMode.setThreadPolicy(oldPolicy)
                }
            }
        }
    }
}
