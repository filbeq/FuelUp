package io.github.filbeq.fuelup.ui.map

import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.data.DataSource
import io.github.filbeq.fuelup.data.FavoritesStore
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.FuelChoiceStore
import io.github.filbeq.fuelup.data.FuelKind
import io.github.filbeq.fuelup.data.MemoryPrefs
import io.github.filbeq.fuelup.data.PriceRanking
import io.github.filbeq.fuelup.data.ServiceMode
import io.github.filbeq.fuelup.data.StationRepository
import io.github.filbeq.fuelup.data.standardFuelIndices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * The ViewModel itself, on the JVM. There is no Android main thread here:
 * [main] (one thread) plays it, as the ViewModel's scope. Its file work runs on
 * [io], one thread held by [ioGate] until a test releases it, so a test can act
 * "before the cache is ready".
 */
class MapViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val mainThread = Executors.newSingleThreadExecutor()
    private val main = mainThread.asCoroutineDispatcher()
    private val io = Executors.newSingleThreadExecutor()
    private val ioGate = CountDownLatch(1)

    @Before
    fun setUp() {
        PerfLog.enabled = false
        io.execute { ioGate.await() }
    }

    @After
    fun tearDown() {
        ioGate.countDown()
        io.shutdownNow()
        mainThread.shutdownNow()
        PerfLog.enabled = true
    }

    /** A ViewModel over the app's fixture (data of 30 Sep, "yesterday" for the clock: no network needed). */
    private fun viewModel(saved: Map<String, String>, cache: Boolean = true): MapViewModel {
        val dir = File(tmp.root, "data")
        if (cache) {
            dir.mkdirs()
            for (name in listOf(DataSource.META_FILE, DataSource.STATIONS_FILE)) {
                File(dir, name).writeBytes(checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")).use { it.readBytes() })
            }
        }
        val repository = StationRepository(dir, fetcher = { throw IOException("no network in tests") }, clock = { NOW })
        return MapViewModel(
            lazyRepository = lazy { repository },
            choiceStore = FuelChoiceStore(MemoryPrefs(saved)),
            lazyFavoritesStore = lazy { FavoritesStore(MemoryPrefs()) },
            ioDispatcher = io.asCoroutineDispatcher(),
            scope = CoroutineScope(SupervisorJob() + main),
        )
    }

    /** Each station's price for [choice], as [PriceRanking] gives it for the state's data. */
    private fun expectedPrices(state: MapUiState, choice: FuelChoice): Map<Int, Long> {
        val file = checkNotNull(state.snapshot).stations
        return PriceRanking.rank(file.stations, choice, file.standardFuelIndices(choice.fuel)).mapValues { it.value.priceMilli }
    }

    private fun MapViewModel.awaitState(condition: (MapUiState) -> Boolean): MapUiState =
        runBlocking { withTimeout(TIMEOUT_MS) { state.first(condition) } }

    /**
     * Issue #11: the fuel button shows the very first value of the state. If
     * that value were the default ("Benzina · Self") and the saved choice
     * arrived with the data, the button would show the wrong fuel until the
     * cache was ready.
     */
    @Test
    fun firstStateHasTheSavedChoice() {
        val vm = viewModel(mapOf("fuel" to "DIESEL", "mode" to "SERVED"))
        assertEquals(FuelChoice(FuelKind.DIESEL, ServiceMode.SERVED), vm.state.value.choice)
    }

    /** Before any data the app is reading its cache, not downloading: the date pill must not say "Download". */
    @Test
    fun startsByReadingTheCache() {
        val vm = viewModel(emptyMap())
        assertEquals(DataStatus.ReadingCache, vm.state.value.status)
        assertNull(vm.state.value.snapshot)
    }

    @Test
    fun showsTheCacheThenFindsItUpToDate() {
        val vm = viewModel(mapOf("fuel" to "DIESEL", "mode" to "SELF"))
        ioGate.countDown()
        val state = vm.awaitState { it.status == DataStatus.Ready }
        assertEquals("2026-09-30", state.snapshot?.meta?.dataDate)
        assertEquals(FuelChoice(FuelKind.DIESEL, ServiceMode.SELF), state.choice)
        assertEquals(expectedPrices(state, state.choice), state.ranking.mapValues { it.value.priceMilli })
    }

    /**
     * Issue #10: a fuel picked while the cache is still being read stays
     * picked, and the map gets its prices (the start-up used to replace the
     * whole state, putting the saved fuel back).
     */
    @Test
    fun fuelPickedBeforeTheCacheIsReadyIsKept() {
        val vm = viewModel(mapOf("fuel" to "DIESEL", "mode" to "SELF"))
        val petrol = FuelChoice(FuelKind.PETROL, ServiceMode.SELF)
        runBlocking(main) { vm.setChoice(petrol) } // a tap: on the main thread, like the app's
        ioGate.countDown()

        assertEquals(petrol, vm.awaitState { it.snapshot != null }.choice)
        val ranked = vm.awaitState { it.ranking.mapValues { r -> r.value.priceMilli } == expectedPrices(it, petrol) }
        assertEquals(petrol, ranked.choice)
        assertNotNull(ranked.stationsGeoJson)
    }

    @Test
    fun withoutCacheOrNetworkItSaysOffline() {
        val vm = viewModel(emptyMap(), cache = false)
        ioGate.countDown()
        val state = vm.awaitState { it.status != DataStatus.ReadingCache && it.status != DataStatus.Loading }
        assertEquals(DataStatus.Offline, state.status)
        assertNull(state.snapshot)
    }

    private companion object {
        /** 10:00 in Italy on 1 Oct 2026: the fixture's 30 Sep data are the newest possible. */
        val NOW: Instant = Instant.parse("2026-10-01T08:00:00Z")
        const val TIMEOUT_MS = 10_000L
    }
}
