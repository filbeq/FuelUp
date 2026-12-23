package io.github.filbeq.fuelup.data

import io.github.filbeq.fuelup.core.Thresholds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.time.Instant
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class StationRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var dir: File
    private lateinit var server: FakeServer
    private var now = Instant.parse("2026-10-01T08:00:00Z") // 10:00 in Italy

    @Before
    fun setUp() {
        dir = File(tmp.root, "data")
        server = FakeServer()
        server.publish(dataset("2026-09-30"))
    }

    private fun repository(thresholds: Thresholds = NO_LIMITS) = StationRepository(
        dir, server, clock = { now }, baseUrl = BASE,
        mimitPricesUrl = BASE + MIMIT_PRICES, mimitStationsUrl = BASE + MIMIT_STATIONS, thresholds = thresholds,
    )

    @Test
    fun firstLaunchDownloadsAndCaches() {
        val repo = repository()
        assertNull(repo.loadCached())

        val result = repo.refresh(null)

        assertTrue(result is RefreshResult.Updated)
        assertEquals("2026-09-30", (result as RefreshResult.Updated).snapshot.meta.dataDate)
        assertEquals(listOf("meta.json", "stations.json"), server.requests)
        val cached = repo.loadCached()
        assertNotNull(cached)
        assertEquals(3, cached!!.stations.stations.size)
        assertFalse(File(dir, "stations.json.tmp").exists())
    }

    @Test
    fun currentCacheMakesNoRequests() {
        val repo = repository()
        repo.refresh(null)
        server.clearRequests()

        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached()))
        assertEquals(emptyList<String>(), server.requests)
    }

    @Test
    fun oldCacheChecksMetaHourlyAndDownloadsOnlyNewData() {
        val repo = repository()
        repo.refresh(null)
        server.clearRequests()
        now = Instant.parse("2026-10-02T08:00:00Z") // the cached 30/09 is now old

        // Not published yet: only meta.json is fetched (and MIMIT's date, unreachable here).
        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached()))
        assertEquals(listOf("meta.json", "$MIMIT_PRICES (start)"), server.requests)

        // Within the hour: no request at all.
        server.clearRequests()
        now = now.plusSeconds(30 * 60)
        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached()))
        assertEquals(emptyList<String>(), server.requests)

        // Published, and an hour has passed: downloaded and cached.
        server.publish(dataset("2026-10-01"))
        now = now.plusSeconds(31 * 60)
        val result = repo.refresh(repo.loadCached())
        assertTrue(result is RefreshResult.Updated)
        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
        assertEquals(listOf("meta.json", "stations.json"), server.requests)
        assertEquals("2026-10-01", repo.loadCached()!!.meta.dataDate)
    }

    @Test
    fun manualCheckIgnoresSameDateRuleAndHourlyLimit() {
        val repo = repository()
        repo.refresh(null)
        server.clearRequests()

        // The cache already holds the newest date and was checked just now,
        // yet "Update data now" still asks the server; same file: nothing downloaded.
        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached(), manual = true))
        assertEquals(listOf("meta.json"), server.requests)
    }

    @Test
    fun manualCheckDownloadsFileRepublishedForSameDate() {
        val repo = repository()
        repo.refresh(null)
        server.publish(republished(dataset("2026-09-30")))
        server.clearRequests()

        // The automatic check never sees it (same date)...
        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached()))
        assertEquals(emptyList<String>(), server.requests)
        // ...the manual one does, and replaces the cache.
        val result = repo.refresh(repo.loadCached(), manual = true)
        assertTrue(result is RefreshResult.Updated)
        assertEquals(listOf("meta.json", "stations.json"), server.requests)
        assertEquals(server.sha256("stations.json"), repo.loadCached()!!.meta.sha256)
    }

    @Test
    fun manualCheckOfflineKeepsCacheAndCheckTime() {
        val repo = repository()
        repo.refresh(null)
        val checked = repo.lastMetaCheck()
        now = now.plusSeconds(600)
        server.failure = IOException("no route to host")
        server.mimitFailure = IOException("no route to host")

        assertEquals(RefreshResult.Offline, repo.refresh(repo.loadCached(), manual = true))
        assertEquals("2026-09-30", repo.loadCached()!!.meta.dataDate)
        assertEquals(checked, repo.lastMetaCheck()) // a failed check doesn't count as checked
    }

    @Test
    fun lastMetaCheckRecordsEachServerCheck() {
        val repo = repository()
        assertNull(repo.lastMetaCheck())
        repo.refresh(null)
        assertEquals(now.toEpochMilli(), repo.lastMetaCheck()!!.toEpochMilli())
        now = now.plusSeconds(600)
        repo.refresh(repo.loadCached(), manual = true)
        assertEquals(now.toEpochMilli(), repo.lastMetaCheck()!!.toEpochMilli())
    }

    @Test
    fun offlineWithoutCache() {
        server.failure = IOException("no route to host")
        server.mimitFailure = IOException("no route to host")
        val repo = repository()
        assertEquals(RefreshResult.Offline, repo.refresh(null))
        assertNull(repo.loadCached())
        assertFalse(repo.onlyMimitSilent)
    }

    @Test
    fun timeoutCountsAsOfflineAndKeepsCache() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.failure = SocketTimeoutException("read timed out")
        server.mimitFailure = SocketTimeoutException("connect timed out")

        assertEquals(RefreshResult.Offline, repo.refresh(repo.loadCached()))
        assertEquals("2026-09-30", repo.loadCached()!!.meta.dataDate)
    }

    @Test
    fun serverErrorFails() {
        server.failure = ServerException(404)
        server.mimitFailure = ServerException(404)
        assertEquals(RefreshResult.Failed, repository().refresh(null))
    }

    @Test
    fun checksumMismatchIsRejectedAndCacheKept() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-02T08:00:00Z")
        val next = dataset("2026-10-01")
        server.publish(next.copy(stations = next.stations.copyOf().also { it[10] = 'X'.code.toByte() }))

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
        assertEquals("2026-09-30", repo.loadCached()!!.meta.dataDate)
        assertFalse(File(dir, "stations.json.tmp").exists())
    }

    @Test
    fun unknownSchemaKeepsCacheAndAsksForUpdate() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-02T08:00:00Z")
        server.publish(dataset("2026-10-01", schemaVersion = 2))
        server.clearRequests()

        assertEquals(RefreshResult.UpdateRequired, repo.refresh(repo.loadCached()))
        // stations.json not downloaded (MIMIT, unreachable here, was asked).
        assertEquals(listOf("meta.json", "$MIMIT_PRICES (start)"), server.requests)
        assertEquals("2026-09-30", repo.loadCached()!!.meta.dataDate)
    }

    @Test
    fun corruptCacheIsIgnoredAndDownloadedAgain() {
        val repo = repository()
        repo.refresh(null)
        File(dir, "stations.json").writeText("{ broken")

        assertNull(repo.loadCached())
        assertTrue(repo.refresh(null) is RefreshResult.Updated)
        assertNotNull(repo.loadCached())
    }

    @Test
    fun mismatchedCachePairIsIgnored() {
        val repo = repository()
        repo.refresh(null)
        File(dir, "meta.json").writeBytes(dataset("2026-10-01").meta)
        assertNull(repo.loadCached())
    }

    // --- MIMIT directly ---

    @Test
    fun stalePublishedCopyAndNewerMimitDataDownloadsFromMimit() {
        val repo = repository()
        repo.refresh(null)
        server.clearRequests()
        now = Instant.parse("2026-10-02T08:00:00Z") // GitHub still has 30/09 (blocked)
        server.mimit = mimitFiles("2026-10-01")

        val result = repo.refresh(repo.loadCached())

        assertTrue(result is RefreshResult.Updated)
        val snapshot = (result as RefreshResult.Updated).snapshot
        assertEquals(DataOrigin.MIMIT, snapshot.origin)
        assertEquals("2026-10-01", snapshot.meta.dataDate)
        assertEquals(listOf(1, 2), snapshot.stations.stations.map { it.id })
        assertEquals(
            listOf("meta.json", "$MIMIT_PRICES (start)", MIMIT_PRICES, MIMIT_STATIONS),
            server.requests,
        )
        assertFalse(repo.onlyMimitSilent)
        val cached = repo.loadCached()!!
        assertEquals(DataOrigin.MIMIT, cached.origin)
        assertEquals("2026-10-01", cached.meta.dataDate)
        assertEquals(listOf("meta.json", "origin", "last_meta_check", "stations.json").sorted(), dir.list()!!.sorted())
    }

    @Test
    fun firstLaunchWithStalePublishedCopyDownloadsFromMimit() {
        now = Instant.parse("2026-10-05T08:00:00Z")
        server.mimit = mimitFiles("2026-10-04")
        val result = repository().refresh(null)
        assertEquals(DataOrigin.MIMIT, (result as RefreshResult.Updated).snapshot.origin)
    }

    @Test
    fun serverIgnoringTheRangeStillWorks() {
        now = Instant.parse("2026-10-05T08:00:00Z")
        server.mimit = mimitFiles("2026-10-04")
        server.honourRange = false
        assertTrue(repository().refresh(null) is RefreshResult.Updated)
    }

    @Test
    fun mimitWithSameDateAsPublishedCopyUsesTheSmallerCopy() {
        now = Instant.parse("2026-10-03T08:00:00Z") // both stopped at 30/09
        server.mimit = mimitFiles("2026-09-30")

        val result = repository().refresh(null)

        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
        assertEquals(listOf("meta.json", "$MIMIT_PRICES (start)", "stations.json"), server.requests)
    }

    @Test
    fun mimitUnreachableFallsBackToNewerPublishedCopy() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.mimitFailure = SocketTimeoutException("connect timed out") // as from abroad
        val repo = repository()

        val result = repo.refresh(null)

        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
        assertTrue(repo.onlyMimitSilent)
    }

    @Test
    fun mimitUnreachableAndNothingNewerPublishedIsNotAnError() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.mimitFailure = SocketTimeoutException("connect timed out")

        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached()))
        assertTrue(repo.onlyMimitSilent)
        assertEquals(now, repo.lastMetaCheck())
    }

    @Test
    fun mimitFormatChangeFallsBackToPublishedCopy() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        val (prices, stations) = mimitFiles("2026-10-02")
        server.mimit = prices.replace("descCarburante", "carburante") to stations
        val repo = repository()

        val result = repo.refresh(null)

        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
        assertFalse(repo.onlyMimitSilent)
        assertEquals(listOf("last_meta_check", "meta.json", "origin", "stations.json"), dir.list()!!.sorted())
    }

    @Test
    fun mimitDataFailingTheChecksFallsBackToPublishedCopy() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.mimit = mimitFiles("2026-10-02")
        val result = repository(thresholds = NO_LIMITS.copy(minStations = 100)).refresh(null)
        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
    }

    @Test
    fun mimitFilesOfDifferentDaysAreRejected() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        val (prices, _) = mimitFiles("2026-10-02")
        server.mimit = prices to mimitFiles("2026-10-01").second
        val result = repository().refresh(null)
        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
    }

    @Test
    fun mimitFailingWithNothingNewerPublishedFails() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.mimitFailure = ServerException(503)

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
        assertEquals("2026-09-30", repo.loadCached()!!.meta.dataDate)
    }

    @Test
    fun githubDownMimitUp() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.failure = IOException("no route to host")
        server.mimit = mimitFiles("2026-10-02")
        val result = repository().refresh(null)
        assertEquals(DataOrigin.MIMIT, (result as RefreshResult.Updated).snapshot.origin)
    }

    @Test
    fun publishedCopyNeedingNewerAppStillLetsMimitThrough() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.publish(dataset("2026-10-02", schemaVersion = 2))
        server.mimit = mimitFiles("2026-10-02")
        val result = repository().refresh(null)
        assertEquals(DataOrigin.MIMIT, (result as RefreshResult.Updated).snapshot.origin)
    }

    // The Settings note "the Ministry only answers from Italy" (issue #15): only
    // when MIMIT gave no answer while the published copy's site did.

    @Test
    fun goingOfflineClearsTheSilentMimitFlag() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        repo.refresh(repo.loadCached()) // MIMIT silent, the copy's site answers
        assertTrue(repo.onlyMimitSilent)
        server.failure = IOException("no route to host")
        server.mimitFailure = IOException("no route to host")

        assertEquals(RefreshResult.Offline, repo.refresh(repo.loadCached(), manual = true))
        assertFalse(repo.onlyMimitSilent)
    }

    @Test
    fun refreshThatDoesNotAskMimitClearsTheSilentMimitFlag() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        repo.refresh(repo.loadCached())
        assertTrue(repo.onlyMimitSilent)
        server.publish(dataset("2026-10-02")) // the newest possible date: MIMIT isn't asked
        server.clearRequests()

        assertTrue(repo.refresh(repo.loadCached(), manual = true) is RefreshResult.Updated)
        assertEquals(listOf("meta.json", "stations.json"), server.requests)
        assertFalse(repo.onlyMimitSilent)
    }

    @Test
    fun refreshWithNoRequestKeepsTheSilentMimitFlag() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        repo.refresh(repo.loadCached())
        server.clearRequests()
        now = now.plusSeconds(60) // within the hour

        repo.refresh(repo.loadCached())

        assertEquals(emptyList<String>(), server.requests)
        assertTrue(repo.onlyMimitSilent)
    }

    @Test
    fun copySiteAnsweringWithAnErrorStillCountsAsAnswering() {
        server.failure = ServerException(500)
        val repo = repository()
        assertEquals(RefreshResult.Failed, repo.refresh(null))
        assertTrue(repo.onlyMimitSilent)
    }

    @Test
    fun mimitAnsweringWithAnErrorIsNotSilent() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        val problems = listOf<Pair<String, () -> Unit>>(
            "HTTP 500" to { server.mimitFailure = ServerException(500) },
            "bad first line" to { server.mimit = "<html>" to "<html>" },
        )
        for ((what, problem) in problems) {
            problem()
            val repo = repository()
            repo.refresh(repo.loadCached(), manual = true)
            assertFalse(what, repo.onlyMimitSilent)
        }
    }

    @Test
    fun cacheWithoutOriginFileCameFromGithub() {
        val repo = repository()
        repo.refresh(null)
        File(dir, "origin").delete()
        assertEquals(DataOrigin.PAGES, repo.loadCached()!!.origin)
    }

    // --- failures of the published copy (issue #18) ---

    @Test
    fun impossibleDateInMetaJsonCountsAsAFailedCopy() {
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-02T08:00:00Z")
        val next = dataset("2026-10-01")
        server.publish(next.copy(meta = String(next.meta).replace("\"2026-10-01\"", "\"2026-13-45\"").toByteArray()))

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
        assertEquals("2026-09-30", repo.loadCached()!!.meta.dataDate)

        server.mimit = mimitFiles("2026-10-01")
        val result = repo.refresh(repo.loadCached(), force = true)
        assertEquals(DataOrigin.MIMIT, (result as RefreshResult.Updated).snapshot.origin)
    }

    @Test
    fun impossibleDateFromMimitFallsBackToPublishedCopy() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        val (prices, stations) = mimitFiles("2026-10-02")
        server.mimit = prices.replace("Estrazione del 2026-10-02", "Estrazione del 2026-13-45") to stations
        val result = repository().refresh(null)
        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
    }

    /** Each way the published stations.json can be unusable, and the error it gives when MIMIT can't help. */
    private val brokenStations: List<Triple<String, (Dataset) -> Unit, RefreshResult>> = listOf(
        Triple("no connection", { server.publish(it); server.stationsFailure = IOException("reset") }, RefreshResult.Offline),
        Triple("timeout", { server.publish(it); server.stationsFailure = SocketTimeoutException("read") }, RefreshResult.Offline),
        Triple("cut short", { server.publish(it); server.cutStations = true }, RefreshResult.Offline),
        Triple("HTTP 500", { server.publish(it); server.stationsFailure = ServerException(500) }, RefreshResult.Failed),
        // As GitHub's CDN really answered on 14 Dec 2026: HTTP 200, no bytes.
        Triple("empty", { server.publish(it.copy(stations = ByteArray(0))) }, RefreshResult.Failed),
        Triple("half, without an error", { server.publish(it.copy(stations = it.stations.copyOf(it.stations.size / 2))) }, RefreshResult.Failed),
        Triple("wrong checksum", { server.publish(it.copy(stations = it.stations.copyOf().also { b -> b[10] = 88 })) }, RefreshResult.Failed),
        Triple("not JSON", { server.publish(withStations(it, "<html>".toByteArray())) }, RefreshResult.Failed),
        Triple("another date", { d -> server.publish(withStations(d) { it.replace(Regex("\"dataDate\":\"[0-9-]+\""), "\"dataDate\":\"2026-09-01\"") }) }, RefreshResult.Failed),
        Triple("unknown schema", { d -> server.publish(withStations(d) { it.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":2") }) }, RefreshResult.UpdateRequired),
    )

    /** A repository with 30/09 cached, two days later, and [break_] applied to the copy of [date]. */
    private fun cachedThenBroken(date: String, break_: (Dataset) -> Unit): StationRepository {
        dir.deleteRecursively()
        server = FakeServer()
        server.publish(dataset("2026-09-30"))
        now = Instant.parse("2026-10-01T08:00:00Z")
        val repo = repository()
        repo.refresh(null)
        now = Instant.parse("2026-10-03T08:00:00Z")
        break_(dataset(date))
        server.clearRequests()
        return repo
    }

    private fun cacheFiles() = listOf("stations.json", "meta.json", "origin").associateWith { sha256(File(dir, it).readBytes()) }

    private fun assertNoTemporaryFiles(what: String) =
        assertEquals(what, emptyList<String>(), dir.list()!!.filter { "tmp" in it })

    @Test
    fun brokenStationsJsonWithTheNewestDateFallsBackToMimit() {
        for ((what, break_, _) in brokenStations) {
            val repo = cachedThenBroken("2026-10-02", break_)
            server.mimit = mimitFiles("2026-10-02")

            val result = repo.refresh(repo.loadCached())

            assertEquals(what, DataOrigin.MIMIT, (result as? RefreshResult.Updated)?.snapshot?.origin)
            assertEquals(what, "2026-10-02", repo.loadCached()!!.meta.dataDate)
            // Each file asked once.
            assertEquals(
                what,
                listOf("meta.json", "stations.json", "$MIMIT_PRICES (start)", MIMIT_PRICES, MIMIT_STATIONS),
                server.requests,
            )
            assertNoTemporaryFiles(what)
        }
    }

    /** Between midnight and the morning publication both sources have the same, older date. */
    @Test
    fun brokenStationsJsonWithMimitsSameOlderDateFallsBackToMimit() {
        for ((what, break_, _) in brokenStations) {
            val repo = cachedThenBroken("2026-10-01", break_)
            server.mimit = mimitFiles("2026-10-01")

            val result = repo.refresh(repo.loadCached())

            assertEquals(what, DataOrigin.MIMIT, (result as? RefreshResult.Updated)?.snapshot?.origin)
            assertEquals(
                what,
                listOf("meta.json", "$MIMIT_PRICES (start)", "stations.json", MIMIT_PRICES, MIMIT_STATIONS),
                server.requests,
            )
            assertNoTemporaryFiles(what)
        }
    }

    @Test
    fun brokenStationsJsonOnFirstLaunchFallsBackToMimit() {
        server.publish(dataset("2026-09-30").copy(stations = ByteArray(0)))
        server.mimit = mimitFiles("2026-09-30")
        val repo = repository()
        assertEquals(DataOrigin.MIMIT, (repo.refresh(null) as RefreshResult.Updated).snapshot.origin)
        assertNotNull(repo.loadCached())
    }

    @Test
    fun brokenStationsJsonAndMimitNotAnsweringKeepsTheCache() {
        for ((what, break_, expected) in brokenStations) {
            val repo = cachedThenBroken("2026-10-02", break_)
            val before = cacheFiles()
            assertEquals(what, expected, repo.refresh(repo.loadCached()))
            assertEquals(what, before, cacheFiles())
            assertNotNull(what, repo.loadCached())
            // A connection lost on the way says nothing about a block.
            assertEquals(what, expected != RefreshResult.Offline, repo.onlyMimitSilent)
            assertEquals(what, listOf("meta.json", "stations.json", "$MIMIT_PRICES (start)"), server.requests)
            assertNoTemporaryFiles(what)
        }
    }

    @Test
    fun brokenStationsJsonAndBrokenMimitKeepsTheCache() {
        for ((what, break_, alone) in brokenStations) {
            // MIMIT answered, so it's never "offline".
            val expected = if (alone == RefreshResult.UpdateRequired) alone else RefreshResult.Failed
            val mimitProblems = listOf<() -> Unit>(
                { server.mimitFailure = ServerException(503) },
                { server.mimit = mimitFiles("2026-10-02").let { (prices, _) -> prices to "" } },
                { server.mimit = mimitFiles("2026-10-02").let { (prices, stations) -> prices to stations.replace("Bandiera", "Marchio") } },
                // Nothing newer than the cache there.
                { server.mimit = mimitFiles("2026-09-30") },
            )
            for ((i, problem) in mimitProblems.withIndex()) {
                val repo = cachedThenBroken("2026-10-02", break_)
                problem()
                val before = cacheFiles()
                assertEquals("$what, MIMIT problem $i", expected, repo.refresh(repo.loadCached()))
                assertEquals("$what, MIMIT problem $i", before, cacheFiles())
                assertEquals("$what, MIMIT problem $i", server.requests.distinct(), server.requests)
                assertNoTemporaryFiles("$what, MIMIT problem $i")
            }
        }
    }

    @Test
    fun brokenMetaJsonFallsBackToMimit() {
        val good = dataset("2026-10-02")
        val broken = listOf<Pair<String, (Dataset) -> Unit>>(
            "no connection" to { server.failure = IOException("no route to host") },
            "timeout" to { server.failure = SocketTimeoutException("connect timed out") },
            "HTTP 500" to { server.failure = ServerException(500) },
            "empty" to { server.publish(good.copy(meta = ByteArray(0))) },
            "cut short" to { server.publish(good.copy(meta = good.meta.copyOf(60))) },
            "not JSON" to { server.publish(good.copy(meta = "<html>".toByteArray())) },
            "impossible date" to { server.publish(good.copy(meta = String(good.meta).replace("2026-10-02\"", "2026-13-45\"").toByteArray())) },
            "unknown schema" to { server.publish(dataset("2026-10-02", schemaVersion = 2)) },
            "older date" to { server.publish(dataset("2026-09-29")) },
        )
        for ((what, break_) in broken) {
            val repo = cachedThenBroken("2026-10-02", break_)
            server.mimit = mimitFiles("2026-10-02")
            val result = repo.refresh(repo.loadCached())
            assertEquals(what, DataOrigin.MIMIT, (result as? RefreshResult.Updated)?.snapshot?.origin)
            assertEquals(what, listOf("meta.json", "$MIMIT_PRICES (start)", MIMIT_PRICES, MIMIT_STATIONS), server.requests)
        }
    }

    @Test
    fun mimitAndThenTheCopyFailingTriesEachOnce() {
        val repo = cachedThenBroken("2026-10-01") { server.publish(it.copy(stations = ByteArray(0))) }
        server.mimit = mimitFiles("2026-10-02").let { (prices, _) -> prices to "" }
        val before = cacheFiles()

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
        assertEquals(
            listOf("meta.json", "$MIMIT_PRICES (start)", MIMIT_PRICES, MIMIT_STATIONS, "stations.json"),
            server.requests,
        )
        assertEquals(before, cacheFiles())
    }

    /** Newer prices exist: never "already up to date". */
    @Test
    fun connectionLostDuringTheMimitDownloadIsOffline() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        server.mimitFilesFailure = IOException("unexpected end of stream")
        val before = cacheFiles()

        assertEquals(RefreshResult.Offline, repo.refresh(repo.loadCached()))
        assertFalse(repo.onlyMimitSilent)
        assertEquals(before, cacheFiles())
    }

    @Test
    fun connectionLostDuringTheMimitDownloadUsesANewerCopy() {
        val repo = cachedThenBroken("2026-10-01") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        server.mimitFilesFailure = IOException("unexpected end of stream")
        val result = repo.refresh(repo.loadCached())
        assertEquals("2026-10-01", (result as RefreshResult.Updated).snapshot.meta.dataDate)
        assertEquals(DataOrigin.PAGES, result.snapshot.origin)
    }

    // MIMIT's two files are downloaded at once (issue #19).

    @Test
    fun mimitFilesAreDownloadedAtOnce() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        val (prices, stations) = server.mimit!!
        // Each file gives its first bytes only once the other one has started:
        // one after the other, this would wait forever (here: fail after 5 s).
        val pricesStarted = CountDownLatch(1)
        val stationsStarted = CountDownLatch(1)
        server.mimitStream = mapOf(
            MIMIT_PRICES to { WaitingStream(prices.toByteArray(), started = pricesStarted, waitFor = stationsStarted) },
            MIMIT_STATIONS to { WaitingStream(stations.toByteArray(), started = stationsStarted, waitFor = pricesStarted) },
        )

        val result = repo.refresh(repo.loadCached())

        assertEquals("2026-10-02", (result as RefreshResult.Updated).snapshot.meta.dataDate)
        assertEquals(DataOrigin.MIMIT, result.snapshot.origin)
        assertNoTemporaryFiles("both downloaded")
    }

    @Test
    fun mimitServerErrorStopsTheOtherDownload() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        val stations = BlockingStream()
        server.mimitStream = mapOf(
            MIMIT_PRICES to { throw ServerException(500) },
            MIMIT_STATIONS to { stations },
        )
        val before = cacheFiles()

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
        assertTrue("the stations download is stopped", stations.closed)
        assertEquals(before, cacheFiles())
        assertNoTemporaryFiles("stopped")
    }

    @Test
    fun mimitConnectionLostOnOneFileStopsTheOtherAndIsOffline() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        val prices = BlockingStream()
        server.mimitStream = mapOf(
            MIMIT_PRICES to { prices },
            MIMIT_STATIONS to { throw IOException("unexpected end of stream") },
        )

        assertEquals(RefreshResult.Offline, repo.refresh(repo.loadCached()))
        assertTrue("the prices download is stopped", prices.closed)
        assertNoTemporaryFiles("stopped")
    }

    /** Closing a stream another thread is reading can fail in more ways than IOException (issue #34). */
    @Test
    fun anErrorClosingTheOtherDownloadDoesntCrash() {
        for (failing in listOf(MIMIT_PRICES, MIMIT_STATIONS)) {
            val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
            server.mimit = mimitFiles("2026-10-02")
            val other = BlockingStream(onClose = { throw IllegalStateException("Unbalanced enter/exit") })
            // The other one is already waiting for data when this one fails.
            server.mimitStream = mapOf(
                failing to {
                    assertTrue(other.reading.await(5, TimeUnit.SECONDS))
                    throw ServerException(500)
                },
                (if (failing == MIMIT_PRICES) MIMIT_STATIONS else MIMIT_PRICES) to { other },
            )
            var crash: Throwable? = null
            val handler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { _, e -> crash = e }
            try {
                assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
            } finally {
                Thread.setDefaultUncaughtExceptionHandler(handler)
            }
            assertNull("$failing failing: crash on the second thread", crash)
            assertTrue(other.closed)
        }
    }

    @Test
    fun mimitFileFailingAfterTheOtherFinishedFails() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        val stationsRead = CountDownLatch(1)
        val stations = server.mimit!!.second.toByteArray()
        server.mimitStream = mapOf(
            MIMIT_STATIONS to { WaitingStream(stations, finished = stationsRead) },
            MIMIT_PRICES to {
                assertTrue(stationsRead.await(5, TimeUnit.SECONDS))
                throw ServerException(503)
            },
        )
        val before = cacheFiles()

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached()))
        assertEquals(before, cacheFiles())
        assertNoTemporaryFiles("failed")
    }

    /**
     * [bytes] in one read, once [waitFor] is open (5 s at most); opens [started]
     * on the first read and [finished] at the end.
     */
    private class WaitingStream(
        private val bytes: ByteArray,
        private val started: CountDownLatch = CountDownLatch(0),
        private val waitFor: CountDownLatch = CountDownLatch(0),
        private val finished: CountDownLatch = CountDownLatch(1),
    ) : InputStream() {
        private var position = 0

        override fun read(): Int = throw UnsupportedOperationException()

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            started.countDown()
            if (!waitFor.await(5, TimeUnit.SECONDS)) throw AssertionError("the other file never started")
            if (position == bytes.size) {
                finished.countDown()
                return -1
            }
            val n = minOf(len, bytes.size - position)
            bytes.copyInto(b, off, position, position + n)
            position += n
            return n
        }
    }

    /** A download that never sends anything until it is closed, like a stalled connection. */
    private class BlockingStream(private val onClose: () -> Unit = {}) : InputStream() {
        private val closing = CountDownLatch(1)

        /** Open once somebody waits for data. */
        val reading = CountDownLatch(1)

        @Volatile
        var closed = false
            private set

        override fun read(): Int {
            reading.countDown()
            if (!closing.await(5, TimeUnit.SECONDS)) throw AssertionError("never closed")
            throw IOException("Socket closed")
        }

        override fun close() {
            closed = true
            closing.countDown()
            onClose()
        }
    }

    // Progress for the first-run card (issue #19).

    private val progress = Collections.synchronizedList(mutableListOf<LoadProgress>())

    private fun downloading(vararg percents: Int?) = percents.map { LoadProgress.Downloading(it) }

    @Test
    fun copyDownloadReportsItsPercentageThenPreparing() {
        repository().refresh(null) { progress += it }
        // The test file arrives in one read.
        assertEquals(downloading(0, 100) + LoadProgress.Preparing, progress)
    }

    @Test
    fun mimitDownloadReportsOnePercentageForBothFiles() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")

        val result = repo.refresh(repo.loadCached()) { progress += it }

        assertEquals(DataOrigin.MIMIT, (result as RefreshResult.Updated).snapshot.origin)
        // From when both sizes are known (one tiny file may be complete by then),
        // rising to 100; each file arrives in one read, in either order.
        val percents = progress.dropLast(1).map { (it as LoadProgress.Downloading).percent!! }
        assertEquals(100, percents.last())
        assertEquals(percents.sorted(), percents)
        assertEquals(LoadProgress.Preparing, progress.last())
    }

    @Test
    fun mimitFileWithoutSizeMakesTheProgressIndeterminate() {
        val repo = cachedThenBroken("2026-09-30") { server.publish(it) }
        server.mimit = mimitFiles("2026-10-02")
        val prices = server.mimit!!.first.toByteArray()
        server.mimitStream = mapOf(MIMIT_PRICES to { prices.inputStream() }) // no Content-Length

        repo.refresh(repo.loadCached()) { progress += it }

        assertEquals(downloading(null) + LoadProgress.Preparing, progress)
    }

    @Test
    fun fallbackToTheCopyStartsAgainFromZero() {
        now = Instant.parse("2026-10-03T08:00:00Z")
        server.mimit = mimitFiles("2026-10-02")
        val repo = repository(thresholds = NO_LIMITS.copy(minStations = 100)) // MIMIT's data fails the checks

        val result = repo.refresh(null) { progress += it }

        assertEquals(DataOrigin.PAGES, (result as RefreshResult.Updated).snapshot.origin)
        val copyPart = downloading(0, 100) + LoadProgress.Preparing
        assertEquals(copyPart, progress.takeLast(3))
        assertEquals(LoadProgress.Preparing, progress[progress.size - 4]) // MIMIT's files were in
        assertTrue(progress.first() is LoadProgress.Downloading)
    }

    @Test
    fun brokenDownloadNeverReachesPreparing() {
        server.cutStations = true
        assertEquals(RefreshResult.Offline, repository().refresh(null) { progress += it })
        // Half of the file arrives, then the connection breaks.
        assertEquals(LoadProgress.Downloading(0), progress.first())
        assertTrue(progress.none { it == LoadProgress.Preparing || it == LoadProgress.Downloading(100) })
    }

    @Test
    fun copyOlderThanTheCacheIsNeverDownloaded() {
        val repo = repository()
        server.publish(dataset("2026-10-01")) // newer than expected at [now]
        repo.refresh(null)
        server.publish(dataset("2026-09-30"))
        server.clearRequests()

        assertEquals(RefreshResult.UpToDate, repo.refresh(repo.loadCached(), manual = true))
        assertEquals("2026-10-01", repo.loadCached()!!.meta.dataDate)
        assertEquals(listOf("meta.json"), server.requests)
    }

    @Test
    fun brokenFileRepublishedForTheSameDateKeepsTheCache() {
        val repo = repository()
        repo.refresh(null)
        val before = cacheFiles()
        server.publish(republished(dataset("2026-09-30")).copy(stations = ByteArray(0)))
        server.mimit = mimitFiles("2026-09-30")
        server.clearRequests()

        assertEquals(RefreshResult.Failed, repo.refresh(repo.loadCached(), manual = true))
        assertEquals(before, cacheFiles())
        // MIMIT has the same date as the cache: only its date is asked.
        assertEquals(listOf("meta.json", "stations.json", "$MIMIT_PRICES (start)"), server.requests)
    }

    // --- helpers ---

    data class Dataset(val meta: ByteArray, val stations: ByteArray)

    /** The pipeline fixture, re-dated, with a matching meta.json. */
    private fun dataset(date: String, schemaVersion: Int = 1): Dataset {
        val fixture = checkNotNull(javaClass.getResourceAsStream("/fixtures/stations.json")).use { it.readBytes() }
        val stations = String(fixture).replace("\"dataDate\":\"2026-09-30\"", "\"dataDate\":\"$date\"").toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(stations).joinToString("") { "%02x".format(it) }
        val meta = """{"schemaVersion":$schemaVersion,"dataDate":"$date","pricesAt":"${date}T08:00:00+02:00",
            "stations":3,"prices":10,"file":"stations.json","bytes":${stations.size},"sha256":"$sha"}"""
        return Dataset(meta.toByteArray(), stations)
    }

    /** The same data published again with a different file (e.g. after a pipeline fix). */
    private fun republished(dataset: Dataset) = withStations(dataset, dataset.stations + "\n".toByteArray())

    private fun withStations(dataset: Dataset, change: (String) -> String) =
        withStations(dataset, change(String(dataset.stations)).toByteArray())

    /** [dataset] with another stations.json and the size and checksum that match it. */
    private fun withStations(dataset: Dataset, stations: ByteArray): Dataset {
        val meta = String(dataset.meta)
            .replace(Regex("\"bytes\":\\d+"), "\"bytes\":${stations.size}")
            .replace(Regex("\"sha256\":\"[0-9a-f]+\""), "\"sha256\":\"${sha256(stations)}\"")
        return Dataset(meta.toByteArray(), stations)
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * MIMIT's two files for [date]: (prices, stations). Two stations with
     * prices, as in the real files (quirks are tested in :core).
     */
    private fun mimitFiles(date: String): Pair<String, String> {
        val d = java.time.LocalDate.parse(date)
        val reported = "%02d/%02d/%d 07:00:00".format(d.dayOfMonth, d.monthValue, d.year)
        val prices = """
            Estrazione del $date
            idImpianto|descCarburante|prezzo|isSelf|dtComu
            1|Benzina|1.849|1|$reported
            1|Gasolio|1.749|1|$reported
            2|Benzina|1.899|0|$reported
        """.trimIndent() + "\n"
        val stations = """
            Estrazione del $date
            idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine
            1|X|Agip Eni|Stradale|UNO|VIA ROMA 1|PISA|PI|43.7|10.4
            2|Y|Q8|Autostradale|DUE|A12 KM 3|PISA|PI|43.71|10.41
        """.trimIndent() + "\n"
        return prices to stations
    }

    private class FakeServer : Fetcher {
        // MIMIT's two files are fetched on two threads at once.
        private val log = Collections.synchronizedList(mutableListOf<String>())

        /**
         * The requests in order. MIMIT's two files are asked for at the same
         * time, in either order: listed prices first, as they are in the code.
         */
        val requests: List<String>
            get() = synchronized(log) { log.toMutableList() }.also { list ->
                val i = list.indexOf(MIMIT_STATIONS)
                if (i >= 0 && list.getOrNull(i + 1) == MIMIT_PRICES) Collections.swap(list, i, i + 1)
            }

        fun clearRequests() = log.clear()

        /** Replaces one of MIMIT's whole files (by name) with a stream of the test's own. */
        var mimitStream: Map<String, () -> InputStream> = emptyMap()
        /** GitHub Pages failure. */
        var failure: IOException? = null
        /** Failure of the published stations.json only. */
        var stationsFailure: IOException? = null
        /** The connection breaks halfway through the published stations.json. */
        var cutStations = false
        /** Failure of MIMIT's whole files; its date still answers. */
        var mimitFilesFailure: IOException? = null
        /** MIMIT failure; by default MIMIT doesn't answer (as from GitHub's machines). */
        var mimitFailure: IOException? = SocketTimeoutException("connect timed out")
        var honourRange = true
        var mimit: Pair<String, String>? = null
            set(value) {
                field = value
                mimitFailure = null
            }
        private var files = emptyMap<String, ByteArray>()

        override fun openStart(url: String, bytes: Int): InputStream {
            val name = url.removePrefix(BASE)
            if (name != MIMIT_PRICES || !honourRange) return open(url)
            log += "$name (start)"
            mimitFailure?.let { throw it }
            return mimitFile(name).copyOf(bytes).inputStream()
        }

        /** MIMIT's files with their size, like MIMIT's `Content-Length`; a test's own stream has none. */
        override fun openSized(url: String): Sized {
            val name = url.removePrefix(BASE)
            val stream = open(url)
            val known = name.startsWith("mimit/") && name !in mimitStream
            return Sized(stream, if (known) mimitFile(name).size.toLong() else -1)
        }

        private fun cutInHalf(file: ByteArray): InputStream =
            SequenceInputStream(file.copyOf(file.size / 2).inputStream(), object : InputStream() {
                override fun read(): Int = throw IOException("unexpected end of stream")
            })

        private fun mimitFile(name: String): ByteArray {
            val (prices, stations) = mimit ?: throw ServerException(404)
            return (if (name == MIMIT_PRICES) prices else stations).toByteArray()
        }

        fun publish(dataset: Dataset) {
            files = mapOf("meta.json" to dataset.meta, "stations.json" to dataset.stations)
        }

        fun sha256(name: String) =
            MessageDigest.getInstance("SHA-256").digest(files.getValue(name)).joinToString("") { "%02x".format(it) }

        override fun open(url: String): InputStream {
            val name = url.removePrefix(BASE)
            if (name.startsWith("mimit/")) {
                log += if (name == MIMIT_PRICES && !honourRange && "$name (start)" !in log) {
                    "$name (start)"
                } else {
                    name
                }
                (mimitFailure ?: mimitFilesFailure)?.let { throw it }
                mimitStream[name]?.let { return it() }
                return mimitFile(name).inputStream()
            }
            log += name
            failure?.let { throw it }
            if (name == "stations.json") {
                stationsFailure?.let { throw it }
                if (cutStations) return cutInHalf(files.getValue(name))
            }
            return (files[name] ?: throw ServerException(404)).inputStream()
        }
    }

    private companion object {
        const val BASE = "https://example.test/"
        const val MIMIT_PRICES = "mimit/prezzo_alle_8.csv"
        const val MIMIT_STATIONS = "mimit/anagrafica_impianti_attivi.csv"
        /** The test files are tiny: no size checks. */
        val NO_LIMITS = Thresholds(minStations = 0, minPrices = 0, maxDropRatio = 1.0)
    }
}
