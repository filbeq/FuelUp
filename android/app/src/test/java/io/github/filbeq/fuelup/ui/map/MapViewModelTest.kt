package io.github.filbeq.fuelup.ui.map

import android.content.SharedPreferences
import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.data.DataSource
import io.github.filbeq.fuelup.data.FavoritesStore
import io.github.filbeq.fuelup.data.Fetcher
import io.github.filbeq.fuelup.data.LoadProgress
import io.github.filbeq.fuelup.data.ServerException
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.FuelChoiceStore
import io.github.filbeq.fuelup.data.FuelKind
import io.github.filbeq.fuelup.data.MemoryPrefs
import io.github.filbeq.fuelup.data.SlowFirstSave
import io.github.filbeq.fuelup.data.PriceRanking
import io.github.filbeq.fuelup.data.ServiceMode
import io.github.filbeq.fuelup.data.StationRepository
import io.github.filbeq.fuelup.data.standardFuelIndices
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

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
        ranking.stop()
        mainThread.shutdownNow()
        PerfLog.enabled = true
    }

    /** A ViewModel over the app's fixture (data of 30 Sep, "yesterday" for the clock: no network needed). */
    private fun viewModel(
        saved: Map<String, String>,
        cache: Boolean = true,
        fetcher: Fetcher = Fetcher { throw IOException("no network in tests") },
        now: Instant = NOW,
        rankDispatcher: CoroutineDispatcher = Dispatchers.Default,
        choicePrefs: SharedPreferences = MemoryPrefs(saved),
        ioDispatcher: CoroutineDispatcher = io.asCoroutineDispatcher(),
    ): MapViewModel {
        val dir = File(tmp.root, "data")
        if (cache) {
            dir.mkdirs()
            for (name in listOf(DataSource.META_FILE, DataSource.STATIONS_FILE)) {
                File(dir, name).writeBytes(checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")).use { it.readBytes() })
            }
        }
        val repository = StationRepository(dir, fetcher = fetcher, clock = { now })
        return MapViewModel(
            lazyRepository = lazy { repository },
            choiceStore = FuelChoiceStore(choicePrefs),
            lazyFavoritesStore = lazy { FavoritesStore(MemoryPrefs()) },
            ioDispatcher = ioDispatcher,
            rankDispatcher = rankDispatcher,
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

    // First-run progress (issue #19).

    private fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")).use { it.readBytes() }

    /** The fixture published for [date]: (meta.json, stations.json) with the matching size and checksum. */
    private fun published(date: String): Pair<ByteArray, ByteArray> {
        val stations = String(fixture(DataSource.STATIONS_FILE)).replace("2026-09-30", date).toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(stations).joinToString("") { "%02x".format(it) }
        val meta = String(fixture(DataSource.META_FILE))
            .replace("2026-09-30", date)
            .replace(Regex("\"bytes\": \\d+"), "\"bytes\": ${stations.size}")
            .replace(Regex("\"sha256\": \"[0-9a-f]+\""), "\"sha256\": \"$sha\"")
        return meta.toByteArray() to stations
    }

    /**
     * The published copy of the fixture for [date]; stations.json stops halfway
     * until [halfway] is opened, then ends or, with [failAfterHalf], fails with
     * a server error. MIMIT doesn't answer.
     */
    private fun copyServer(halfway: CountDownLatch, failAfterHalf: Boolean = false, date: String = "2026-09-30") = Fetcher { url ->
        val (meta, bytes) = published(date)
        when (url) {
            DataSource.BASE_URL + DataSource.META_FILE -> meta.inputStream()
            DataSource.BASE_URL + DataSource.STATIONS_FILE -> {
                val half = bytes.size / 2
                SequenceInputStream(
                    bytes.copyOf(half).inputStream(),
                    object : InputStream() {
                        private val rest = bytes.copyOfRange(half, bytes.size).inputStream()
                        override fun read(): Int = throw UnsupportedOperationException()
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            halfway.await()
                            if (failAfterHalf) throw ServerException(500)
                            return rest.read(b, off, len)
                        }
                    },
                )
            }
            else -> throw IOException("no answer")
        }
    }

    @Test
    fun firstDownloadShowsItsProgressUntilThePricesAreReady() {
        val halfway = CountDownLatch(1)
        val vm = viewModel(emptyMap(), cache = false, fetcher = copyServer(halfway))
        ioGate.countDown()

        val during = vm.awaitState { (it.progress as? LoadProgress.Downloading)?.percent in 1..99 }
        assertEquals(DataStatus.Loading, during.status)
        assertNull(during.snapshot)

        halfway.countDown()
        val ready = vm.awaitState { it.status == DataStatus.Ready }
        assertNotNull(ready.snapshot)
        assertNotNull(ready.stationsGeoJson)
        assertNull(ready.progress)
    }

    @Test
    fun failedFirstDownloadClearsTheProgress() {
        val halfway = CountDownLatch(1)
        val vm = viewModel(emptyMap(), cache = false, fetcher = copyServer(halfway, failAfterHalf = true))
        ioGate.countDown()

        vm.awaitState { it.progress is LoadProgress.Downloading }
        halfway.countDown()
        val failed = vm.awaitState { it.status != DataStatus.Loading }
        assertEquals(DataStatus.Failed, failed.status)
        assertNull(failed.progress)
    }

    @Test
    fun noProgressWhilePricesAreOnScreen() {
        // A cache of 30 Sep, two days later: the copy of 1 Oct is downloaded in the background.
        val halfway = CountDownLatch(1)
        val states = mutableListOf<MapUiState>()
        val server = copyServer(halfway, date = "2026-10-01")
        val vm = viewModel(emptyMap(), fetcher = server, now = Instant.parse("2026-10-02T12:00:00Z"))
        val collector = CoroutineScope(main).launch { vm.state.collect { states += it } }
        ioGate.countDown()
        vm.awaitState { it.snapshot != null && it.status == DataStatus.Loading }
        halfway.countDown()
        val done = vm.awaitState { it.status != DataStatus.Loading }
        runBlocking(main) { collector.cancel() }
        assertEquals("2026-10-01", done.snapshot?.meta?.dataDate)
        assertTrue(states.none { it.progress != null })
    }

    // Prices and the fuel they are for (issue #31).

    /** Ranks prices on one thread, which holds them back from [hold] to [release]. */
    private class HeldRanking : CoroutineDispatcher() {
        private val thread = Executors.newSingleThreadExecutor()
        private val arrived = CountDownLatch(1)

        @Volatile
        private var gate: CountDownLatch? = null

        override fun dispatch(context: CoroutineContext, block: Runnable) = thread.execute {
            gate?.let {
                arrived.countDown()
                it.await()
            }
            block.run()
        }

        fun hold() {
            gate = CountDownLatch(1)
        }

        fun awaitOneHeld() = assertTrue("no prices to rank", arrived.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))

        fun release() = gate!!.countDown()

        fun stop() = thread.shutdownNow()
    }

    private val ranking = HeldRanking()

    private fun assertPricesAreOf(choice: FuelChoice, state: MapUiState) {
        assertEquals(choice, state.rankedChoice)
        assertEquals(expectedPrices(state, choice), state.ranking.mapValues { it.value.priceMilli })
    }

    @Test
    fun fuelPickedWhileTheFirstPricesAreRankedGetsItsOwnPrices() {
        val vm = viewModel(PETROL_SAVED, cache = false, fetcher = copyServer(CountDownLatch(0)), rankDispatcher = ranking)
        ranking.hold()
        ioGate.countDown()
        ranking.awaitOneHeld()
        runBlocking(main) { vm.setChoice(DIESEL) }
        ranking.release()

        val state = vm.awaitState { it.status == DataStatus.Ready && it.ranking.mapValues { r -> r.value.priceMilli } == expectedPrices(it, DIESEL) }
        assertEquals(DIESEL, state.choice)
        assertPricesAreOf(DIESEL, state)
    }

    @Test
    fun fuelPickedWhileNewerPricesAreRankedGetsItsOwnPrices() {
        // As in noProgressWhilePricesAreOnScreen: 30 Sep on screen, 1 Oct downloaded.
        val halfway = CountDownLatch(1)
        val server = copyServer(halfway, date = "2026-10-01")
        val vm = viewModel(PETROL_SAVED, fetcher = server, now = Instant.parse("2026-10-02T12:00:00Z"), rankDispatcher = ranking)
        ioGate.countDown()
        vm.awaitState { it.snapshot != null }
        ranking.hold()
        halfway.countDown()
        ranking.awaitOneHeld()
        runBlocking(main) { vm.setChoice(DIESEL) }
        ranking.release()

        val state = vm.awaitState {
            it.status == DataStatus.Ready && it.ranking.mapValues { r -> r.value.priceMilli } == expectedPrices(it, DIESEL)
        }
        assertEquals("2026-10-01", state.snapshot?.meta?.dataDate)
        assertEquals(DIESEL, state.choice)
        assertPricesAreOf(DIESEL, state)
    }

    /** Lists and labels say [MapUiState.rankedChoice]: it changes together with the prices, never before (issue #29 too). */
    @Test
    fun pricesNeverStandUnderAnotherFuel() {
        val states = mutableListOf<MapUiState>()
        val vm = viewModel(PETROL_SAVED, rankDispatcher = ranking)
        val collector = CoroutineScope(main).launch { vm.state.collect { states += it } }
        ioGate.countDown()
        vm.awaitState { it.status == DataStatus.Ready }
        ranking.hold()
        runBlocking(main) { vm.setChoice(DIESEL) }
        ranking.awaitOneHeld()

        // The button follows the tap at once; the prices are still petrol's, and say so.
        assertEquals(DIESEL, vm.state.value.choice)
        assertPricesAreOf(PETROL, vm.state.value)

        ranking.release()
        vm.awaitState { it.ranking.mapValues { r -> r.value.priceMilli } == expectedPrices(it, DIESEL) }
        runBlocking(main) { collector.cancel() }
        val withPrices = states.filter { it.snapshot != null }
        assertTrue(withPrices.isNotEmpty())
        withPrices.forEach { assertPricesAreOf(it.rankedChoice, it) }
    }

    /** Two quick taps: the last fuel is the one saved, even if the first save is slow (issue #38). */
    @Test
    fun theLastOfTwoQuickFuelsIsSaved() {
        val prefs = SlowFirstSave()
        val vm = viewModel(emptyMap(), choicePrefs = prefs, ioDispatcher = Dispatchers.IO)
        runBlocking(main) { vm.setChoice(DIESEL) }
        prefs.awaitFirst()
        runBlocking(main) { vm.setChoice(FuelChoice(FuelKind.LPG, ServiceMode.SERVED)) }
        prefs.awaitBoth()
        assertEquals(FuelKind.LPG, FuelChoiceStore(prefs).load().fuel)
    }

    private companion object {
        val PETROL = FuelChoice(FuelKind.PETROL, ServiceMode.SELF)
        val DIESEL = FuelChoice(FuelKind.DIESEL, ServiceMode.SELF)
        val PETROL_SAVED = mapOf("fuel" to "PETROL", "mode" to "SELF")

        /** 10:00 in Italy on 1 Oct 2026: the fixture's 30 Sep data are the newest possible. */
        val NOW: Instant = Instant.parse("2026-10-01T08:00:00Z")
        const val TIMEOUT_MS = 10_000L
    }
}
