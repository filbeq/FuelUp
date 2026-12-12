package io.github.filbeq.fuelup

import android.annotation.SuppressLint
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import android.util.Log

/**
 * Performance measurements (`adb logcat -s FuelUpPerf`) in debug builds and the
 * release-like "measure" build (DEVELOPMENT.md "Measuring start-up").
 * `BuildConfig.PERF_LOG` is a constant `false` in release builds, so R8 removes
 * every call: release builds log and trace nothing.
 *
 * Each line starts with the time since the process started and the thread,
 * e.g. `+412 ms [main] style loaded`.
 */
object PerfLog {
    private const val TAG = "FuelUpPerf"

    /**
     * Unit tests turn it off: they run on the JVM, where Android's `Log`,
     * `Trace` and `SystemClock` only throw "not mocked". Release builds never
     * get past the `BuildConfig.PERF_LOG` check, which comes first so R8 still
     * removes the logging.
     */
    @PublishedApi @Volatile internal var enabled = true
    @PublishedApi internal const val MB = 1024 * 1024

    /** Milliseconds since the process started (the zero of every cold-start figure). */
    fun sinceStart(): Long = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()

    // Plain Log on purpose: "use Timber" comes from MapLibre's lint rules.
    @SuppressLint("LogNotTimber")
    fun log(message: String) {
        if (BuildConfig.PERF_LOG && enabled) Log.d(TAG, "+${sinceStart()} ms [${Thread.currentThread().name}] $message")
    }

    /** A point in time: a log line, and a marker in a Perfetto trace. */
    fun mark(label: String) {
        if (!BuildConfig.PERF_LOG || !enabled) return
        val name = label.take(MAX_SECTION_NAME)
        try {
            Trace.beginSection(name)
        } finally {
            Trace.endSection()
        }
        log(label)
    }

    /** Times [block] (which must not suspend): a log line, and a section in a Perfetto trace. */
    inline fun <T> time(label: String, block: () -> T): T {
        if (!BuildConfig.PERF_LOG || !enabled) return block()
        val start = System.nanoTime()
        val result = try {
            Trace.beginSection(label.take(MAX_SECTION_NAME))
            block()
        } finally {
            Trace.endSection()
        }
        log("$label: ${(System.nanoTime() - start) / 1_000_000} ms")
        return result
    }

    /**
     * Like [time], plus the Java heap kept before/after. The heap figures need a
     * forced GC, which distorts timings: debug builds only, the measure build
     * times [block] plainly.
     */
    inline fun <T> timeWithHeap(label: String, block: () -> T): T {
        if (!BuildConfig.DEBUG || !enabled) return time(label, block)
        val runtime = Runtime.getRuntime()
        runtime.gc()
        val before = runtime.totalMemory() - runtime.freeMemory()
        val start = System.nanoTime()
        val result = block()
        val elapsed = (System.nanoTime() - start) / 1_000_000
        runtime.gc()
        val after = runtime.totalMemory() - runtime.freeMemory()
        log(
            "$label: $elapsed ms total, Java heap kept ${before / MB} → ${after / MB} MB " +
                "(max ${runtime.maxMemory() / MB} MB)",
        )
        return result
    }

    /** Longest section name `android.os.Trace` accepts. */
    @PublishedApi internal const val MAX_SECTION_NAME = 127
}
