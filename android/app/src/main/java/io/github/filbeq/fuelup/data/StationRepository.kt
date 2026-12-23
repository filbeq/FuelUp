package io.github.filbeq.fuelup.data

import io.github.filbeq.fuelup.core.FormatError
import io.github.filbeq.fuelup.core.PipelineError
import io.github.filbeq.fuelup.core.Thresholds
import io.github.filbeq.fuelup.core.build
import io.github.filbeq.fuelup.core.parsePrices
import io.github.filbeq.fuelup.core.parseStations
import io.github.filbeq.fuelup.core.useMimitLines
import io.github.filbeq.fuelup.core.writeOutput
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Cached data ready to show: the file plus the meta.json that describes it. */
class Snapshot(val meta: Meta, val stations: StationsFile, val origin: DataOrigin = DataOrigin.PAGES) {
    val dataDate: LocalDate get() = LocalDate.parse(meta.dataDate)
}

/** Outcome of [StationRepository.refresh]. */
sealed interface RefreshResult {
    /** Nothing new (or not time to check yet): keep what is shown. */
    data object UpToDate : RefreshResult
    data class Updated(val snapshot: Snapshot) : RefreshResult
    /** No connection or connection lost (including timeouts). */
    data object Offline : RefreshResult
    /** Server error, or a downloaded file that failed validation. */
    data object Failed : RefreshResult
    /** The published data uses a schema this app version cannot read. */
    data object UpdateRequired : RefreshResult
}

/**
 * Downloads, validates and caches the station data in [dir], from one of two
 * sources ([DataOrigin]):
 * - the copy published on GitHub Pages, when it already holds the newest data
 *   MIMIT has (1.5 MB compressed);
 * - otherwise MIMIT's two CSV files (7.5 MB, not compressed), cleaned on the
 *   phone by the same code that builds the published copy (`:core`), with the
 *   same safety checks.
 * If one fails (no answer from outside Italy, a broken file, data that fails
 * the checks), the other is tried when it is newer than the cache. Each is
 * downloaded at most once per refresh.
 *
 * Files: `meta.json` + `stations.json` (the cache, always consistent with each
 * other), `origin` (where they came from) and `last_meta_check` (when a server
 * was last asked for its data date). New data is written to temporary files
 * and checked (size, SHA-256, schema, date) and parsed before it replaces the
 * cache, so a bad download never breaks what the app already has.
 *
 * Blocking: call it from a background thread.
 */
class StationRepository(
    private val dir: File,
    private val fetcher: Fetcher,
    private val clock: () -> Instant = Instant::now,
    private val baseUrl: String = DataSource.BASE_URL,
    private val mimitPricesUrl: String = DataSource.MIMIT_PRICES_URL,
    private val mimitStationsUrl: String = DataSource.MIMIT_STATIONS_URL,
    /** The pipeline's safety checks; smaller in tests. */
    private val thresholds: Thresholds = Thresholds(),
    /** Receives timings (label, milliseconds) for performance logging. */
    private val trace: (String, Long) -> Unit = { _, _ -> },
) {
    private val metaFile = File(dir, DataSource.META_FILE)
    private val stationsFile = File(dir, DataSource.STATIONS_FILE)
    private val originFile = File(dir, "origin")
    private val lastCheckFile = File(dir, "last_meta_check")

    /**
     * Whether, in the last refresh that contacted a server, MIMIT gave no answer
     * while the published copy's site did: what a block of this network looks
     * like (MIMIT answers only from Italy). False when neither answered, when
     * the connection broke off, and when MIMIT didn't need to be asked.
     */
    @Volatile
    var onlyMimitSilent = false
        private set

    /** The cached data, or null if there is none or it can't be read. */
    fun loadCached(): Snapshot? {
        if (!hasCache(dir)) return null
        return try {
            val meta = metaFile.inputStream().use(StationDataJson::parseMeta)
            if (meta.schemaVersion != SUPPORTED_SCHEMA_VERSION) return null
            val stations = timed("parse cached stations.json") {
                stationsFile.inputStream().buffered().use(StationDataJson::parseStations)
            }
            if (stations.schemaVersion != SUPPORTED_SCHEMA_VERSION || stations.dataDate != meta.dataDate) {
                null
            } else {
                Snapshot(meta, stations, cachedOrigin())
            }
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) { // includes SerializationException
            null
        }
    }

    /**
     * Brings the cache up to date if needed. [current] is what is cached/shown now.
     * [force] ignores the hourly limit (Retry); [manual] ("Update data now")
     * always checks the server, even when the cache already holds the newest
     * date, so a file republished for the same date is picked up too.
     * [progress] hears how a download goes (any thread): percentages, then
     * [LoadProgress.Preparing] once the files are in. A second source tried
     * after a failure starts again from 0 %.
     */
    fun refresh(
        current: Snapshot?,
        force: Boolean = false,
        manual: Boolean = false,
        progress: (LoadProgress) -> Unit = {},
    ): RefreshResult {
        val now = clock()
        if (!manual && !RefreshPolicy.shouldCheckMeta(current?.dataDate, lastMetaCheck(), now, force)) {
            return RefreshResult.UpToDate
        }
        dir.mkdirs()

        val pages = checkPages(now)
        val copy = pages as? PagesCheck.Found
        onlyMimitSilent = false // set again below, if MIMIT is asked
        val failures = mutableListOf<RefreshResult>()

        // 1. The published copy, if it already has the newest possible date. MIMIT
        // isn't asked, unless the copy can't be downloaded or fails its checks.
        if (copy != null && !copy.date.isBefore(RefreshPolicy.newestPossibleDataDate(now))) {
            val older = current != null && copy.date.isBefore(current.dataDate)
            if (older || !RefreshPolicy.needsDownload(current?.meta, copy.meta)) return RefreshResult.UpToDate
            val result = downloadPages(copy, progress)
            if (result is RefreshResult.Updated) return result
            failures += result
        }

        // 2. What is newer than the cache and not tried yet: the newest date first;
        // on the same date the copy, which is smaller (the sort keeps this order).
        val mimit = checkMimit(now)
        onlyMimitSilent = mimit == MimitCheck.Unreachable && pages != PagesCheck.Offline
        val newerCopy = copy?.takeIf { failures.isEmpty() && isNewer(it.date, current) }
        val newerMimit = (mimit as? MimitCheck.Found)?.takeIf { isNewer(it.date, current) }
        val downloads = listOfNotNull(
            newerCopy?.let { it.date to { downloadPages(it, progress) } },
            newerMimit?.let { it.date to { downloadMimit(current, progress) } },
        ).sortedByDescending { (date, _) -> date }
        for ((_, download) in downloads) {
            val result = download()
            if (result is RefreshResult.Updated) return result
            failures += result
        }

        // 3. Nothing downloaded.
        val outcome = when {
            pages == PagesCheck.UpdateRequired || RefreshResult.UpdateRequired in failures -> RefreshResult.UpdateRequired
            failures.isNotEmpty() -> {
                // Newer prices exist, but couldn't be had: offline if the connection broke
                // off, unless a server's answer was the problem or MIMIT still answers.
                val answered = RefreshResult.Failed in failures || pages == PagesCheck.Failed ||
                    mimit == MimitCheck.Failed || (mimit is MimitCheck.Found && newerMimit == null)
                if (answered) RefreshResult.Failed else RefreshResult.Offline
            }
            mimit is MimitCheck.Found -> RefreshResult.UpToDate
            mimit == MimitCheck.Failed -> RefreshResult.Failed
            // MIMIT unreachable (e.g. from abroad): offline only if GitHub didn't answer either.
            pages == PagesCheck.Offline -> RefreshResult.Offline
            pages == PagesCheck.Failed -> RefreshResult.Failed
            else -> RefreshResult.UpToDate
        }
        // The connection broke off: MIMIT's silence says nothing about a block.
        if (outcome == RefreshResult.Offline) onlyMimitSilent = false
        return outcome
    }

    private fun isNewer(date: LocalDate, current: Snapshot?) = current == null || date.isAfter(current.dataDate)

    private sealed interface PagesCheck {
        class Found(val meta: Meta, val date: LocalDate, val bytes: ByteArray) : PagesCheck
        data object UpdateRequired : PagesCheck
        data object Offline : PagesCheck
        data object Failed : PagesCheck
    }

    /** The published meta.json. */
    private fun checkPages(now: Instant): PagesCheck = try {
        val metaBytes = timed("download meta.json") {
            fetcher.open(baseUrl + DataSource.META_FILE).use { it.readBytes() }
        }
        val published = metaBytes.inputStream().use(StationDataJson::parseMeta)
        lastCheckFile.writeText(now.toEpochMilli().toString())
        if (published.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            PagesCheck.UpdateRequired
        } else {
            PagesCheck.Found(published, LocalDate.parse(published.dataDate), metaBytes)
        }
    } catch (e: ServerException) {
        PagesCheck.Failed
    } catch (e: DateTimeException) { // a date that doesn't exist
        PagesCheck.Failed
    } catch (e: IllegalArgumentException) { // malformed JSON (SerializationException)
        PagesCheck.Failed
    } catch (e: IOException) {
        PagesCheck.Offline
    }

    private sealed interface MimitCheck {
        class Found(val date: LocalDate) : MimitCheck
        /** No answer (timeout, no connection). */
        data object Unreachable : MimitCheck
        /** An answer, but not a data date (HTTP error, format change). */
        data object Failed : MimitCheck
    }

    /** MIMIT's data date. */
    private fun checkMimit(now: Instant): MimitCheck = try {
        val date = timed("check MIMIT date") { mimitDate() }
        lastCheckFile.writeText(now.toEpochMilli().toString())
        MimitCheck.Found(date)
    } catch (e: ServerException) {
        trace("MIMIT: $e", 0)
        MimitCheck.Failed
    } catch (e: FormatError) {
        trace("MIMIT format: ${e.message}", 0)
        MimitCheck.Failed
    } catch (e: IOException) {
        trace("MIMIT unreachable: $e", 0)
        MimitCheck.Unreachable
    }

    /** Downloads MIMIT's two files, cleans them and replaces the cache, if they pass the checks. */
    private fun downloadMimit(current: Snapshot?, progress: (LoadProgress) -> Unit): RefreshResult {
        val pricesTmp = File(dir, "prices.csv.tmp")
        val stationsTmp = File(dir, "stations.csv.tmp")
        val outTmp = File(dir, "mimit.tmp")
        try {
            val (pricesBytes, stationsBytes) = timed("download MIMIT files (parallel)") { downloadBoth(pricesTmp, stationsTmp, progress) }
            trace("MIMIT files: $pricesBytes + $stationsBytes bytes", 0)
            progress(LoadProgress.Preparing)
            val meta = timed("clean MIMIT data") {
                val stations = timed("  parse stations CSV") { stationsTmp.inputStream().useMimitLines(::parseStations) }
                val prices = timed("  parse prices CSV") { pricesTmp.inputStream().useMimitLines(::parsePrices) }
                val document = timed("  join") { build(stations, prices, thresholds).document }
                trace("heap after cleaning: ${usedHeapMb()} MB", 0)
                outTmp.deleteRecursively()
                timed("  write JSON") { writeOutput(document, outTmp) }
            }
            pricesTmp.delete()
            stationsTmp.delete()

            val stations = timed("parse cleaned stations.json") {
                File(outTmp, DataSource.STATIONS_FILE).inputStream().buffered().use(StationDataJson::parseStations)
            }
            val metaBytes = File(outTmp, DataSource.META_FILE).readBytes()
            val parsedMeta = metaBytes.inputStream().use(StationDataJson::parseMeta)
            // Not the newer date the check saw (e.g. two servers out of step).
            if (!isNewer(meta.dataDate, current)) return RefreshResult.Failed

            replace(File(outTmp, DataSource.STATIONS_FILE), stationsFile)
            writeOrigin(DataOrigin.MIMIT)
            replace(File(outTmp, DataSource.META_FILE), metaFile)
            return RefreshResult.Updated(Snapshot(parsedMeta, stations, DataOrigin.MIMIT))
        } catch (e: ServerException) {
            trace("MIMIT: $e", 0)
            return RefreshResult.Failed
        } catch (e: FormatError) {
            trace("MIMIT format: ${e.message}", 0)
            return RefreshResult.Failed
        } catch (e: PipelineError) {
            trace("MIMIT data rejected: ${e.message}", 0)
            return RefreshResult.Failed
        } catch (e: IllegalArgumentException) { // our own output unreadable: never expected
            trace("MIMIT output unreadable: ${e.message}", 0)
            return RefreshResult.Failed
        } catch (e: IOException) {
            trace("MIMIT connection lost: $e", 0)
            return RefreshResult.Offline
        } finally {
            pricesTmp.delete()
            stationsTmp.delete()
            outTmp.deleteRecursively()
        }
    }

    /** MIMIT's data date, from the first line of the prices file ("Estrazione del 2026-10-21"). */
    private fun mimitDate(): LocalDate {
        val head = fetcher.openStart(mimitPricesUrl, MIMIT_HEAD_BYTES).use { input ->
            val buffer = ByteArray(MIMIT_HEAD_BYTES)
            var n = 0
            while (n < buffer.size) {
                val read = input.read(buffer, n, buffer.size - n)
                if (read < 0) break
                n += read
            }
            String(buffer, 0, n, Charsets.UTF_8)
        }
        val match = MIMIT_DATE.find(head.lineSequence().first()) ?: throw FormatError("unexpected first line")
        return try {
            LocalDate.parse(match.groupValues[1])
        } catch (e: DateTimeException) {
            throw FormatError("invalid extraction date: ${match.groupValues[1]}")
        }
    }

    /**
     * Saves MIMIT's two files to [pricesFile] and [stationsFile] at the same
     * time (about 2 s sooner than one after the other, issue #19): the stations
     * file on a second thread. Returns their sizes. If one fails, the other is
     * stopped (its stream is closed) and the first failure is thrown, as if
     * the files had been downloaded one after the other. [progress] gets one
     * percentage for both files.
     */
    private fun downloadBoth(pricesFile: File, stationsFile: File, progress: (LoadProgress) -> Unit): Pair<Long, Long> {
        val stop = AtomicBoolean(false)
        val percent = DownloadProgress(parts = 2) { progress(LoadProgress.Downloading(it)) }
        val prices = Transfer("prices", mimitPricesUrl, pricesFile, percent, part = 0)
        val stations = Transfer("stations", mimitStationsUrl, stationsFile, percent, part = 1)
        val second = thread(name = "MIMIT stations download") { stations.run(stop, other = prices) }
        prices.run(stop, other = stations)
        second.join() // also makes the other thread's results visible here
        (prices.failure ?: stations.failure)?.let { throw it }
        return prices.bytes to stations.bytes
    }

    /** One of MIMIT's files, saved to [file] and counted as [part] of [progress]; [failure] is set if it failed first. */
    private inner class Transfer(
        private val name: String,
        private val url: String,
        private val file: File,
        private val progress: DownloadProgress,
        private val part: Int,
    ) {
        @Volatile
        private var stream: InputStream? = null
        var bytes = 0L
            private set
        var failure: Exception? = null
            private set

        /** Stops early when [stop] is set; on its own failure sets it and closes [other]'s stream. */
        fun run(stop: AtomicBoolean, other: Transfer) {
            val start = System.nanoTime()
            try {
                val sized = fetcher.openSized(url)
                val input = sized.stream
                stream = input
                progress.setTotal(part, sized.length)
                input.use {
                    // The other one may have failed before this stream existed.
                    if (stop.get()) return
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (!stop.get()) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            bytes += read
                            progress.add(part, read)
                        }
                    }
                }
                if (!stop.get()) trace("download MIMIT $name", (System.nanoTime() - start) / 1_000_000)
            } catch (e: Exception) { // any kind: on the second thread it would crash the app
                // Only the first failure counts: the other one's is caused by the stop.
                if (!stop.getAndSet(true)) {
                    failure = e
                    try {
                        other.stream?.close() // wakes a read waiting for data
                    } catch (closing: Exception) { // any kind, as above (issue #34)
                        // Closed while the other thread was reading it: nothing more to do.
                    }
                }
            }
        }
    }

    private fun downloadPages(copy: PagesCheck.Found, progress: (LoadProgress) -> Unit): RefreshResult = try {
        downloadStations(copy.meta, copy.bytes, progress)
    } catch (e: ServerException) {
        RefreshResult.Failed
    } catch (e: IOException) {
        RefreshResult.Offline
    }

    private fun downloadStations(published: Meta, metaBytes: ByteArray, progress: (LoadProgress) -> Unit): RefreshResult {
        val tmp = File(dir, DataSource.STATIONS_FILE + ".tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            // Counted after gzip is undone, like meta.json's size.
            val percent = DownloadProgress(parts = 1) { progress(LoadProgress.Downloading(it)) }
            percent.setTotal(0, published.bytes)
            val size = timed("download stations.json") {
                fetcher.open(baseUrl + DataSource.STATIONS_FILE).use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                            total += read
                            percent.add(0, read)
                        }
                        total
                    }
                }
            }
            progress(LoadProgress.Preparing)
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (size != published.bytes || sha != published.sha256) return RefreshResult.Failed

            val stations = try {
                timed("parse downloaded stations.json") {
                    tmp.inputStream().buffered().use(StationDataJson::parseStations)
                }
            } catch (e: IllegalArgumentException) {
                return RefreshResult.Failed
            }
            if (stations.schemaVersion != SUPPORTED_SCHEMA_VERSION) return RefreshResult.UpdateRequired
            if (stations.dataDate != published.dataDate) return RefreshResult.Failed

            // Replace the cache: stations first, then the meta.json that vouches for it.
            // loadCached() rejects a mismatched pair if the app dies in between.
            replace(tmp, stationsFile)
            writeOrigin(DataOrigin.PAGES)
            val metaTmp = File(dir, DataSource.META_FILE + ".tmp")
            metaTmp.writeBytes(metaBytes)
            replace(metaTmp, metaFile)
            return RefreshResult.Updated(Snapshot(published, stations, DataOrigin.PAGES))
        } finally {
            tmp.delete()
        }
    }

    private fun replace(source: File, target: File) {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun writeOrigin(origin: DataOrigin) {
        val tmp = File(dir, "origin.tmp")
        tmp.writeText(origin.name)
        replace(tmp, originFile)
    }

    /** Where the cache came from; caches older than the file came from GitHub Pages. */
    private fun cachedOrigin(): DataOrigin = try {
        DataOrigin.valueOf(originFile.readText().trim())
    } catch (e: IOException) {
        DataOrigin.PAGES
    } catch (e: IllegalArgumentException) {
        DataOrigin.PAGES
    }

    private fun usedHeapMb(): Long = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / (1024 * 1024) }

    /** When a server last told us its data date, or null if never. */
    fun lastMetaCheck(): Instant? = try {
        Instant.ofEpochMilli(lastCheckFile.readText().trim().toLong())
    } catch (e: IOException) {
        null
    } catch (e: NumberFormatException) {
        null
    }

    private inline fun <T> timed(label: String, block: () -> T): T {
        val start = System.nanoTime()
        val result = block()
        trace(label, (System.nanoTime() - start) / 1_000_000)
        return result
    }

    companion object {
        /**
         * Whether [dir] holds saved prices (meta.json and stations.json), without
         * reading them: enough to tell a first run from a normal start.
         */
        fun hasCache(dir: File): Boolean =
            File(dir, DataSource.META_FILE).exists() && File(dir, DataSource.STATIONS_FILE).exists()

        /** Enough for "Estrazione del YYYY-MM-DD" and the line break. */
        private const val MIMIT_HEAD_BYTES = 64
        private val MIMIT_DATE = Regex("""^\uFEFF?Estrazione del ([0-9]{4}-[0-9]{2}-[0-9]{2})\s*$""")
    }
}
