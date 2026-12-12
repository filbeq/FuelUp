package io.github.filbeq.fuelup.map

import io.github.filbeq.fuelup.BuildConfig
import io.github.filbeq.fuelup.PerfLog
import okhttp3.Call
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.maplibre.android.module.http.HttpRequestUtil

/**
 * Debug and measure builds only: logs every network request MapLibre makes
 * (style, tiles, sprite, fonts) with its response code, so start-up timings can
 * tell a style served from MapLibre's cache from one that waited for the
 * network. A resource MapLibre serves from its cache makes no request here.
 *
 * MapLibre fetches through OkHttp. Its default client is
 * `OkHttpClient.Builder().dispatcher(Dispatcher with maxRequestsPerHost = 20)`,
 * built on the first request; this one is the same plus a logging
 * interceptor, and is also built on the first request, so start-up costs
 * don't move. OkHttp is `compileOnly` (MapLibre ships it): its version must
 * match MapLibre's (DEVELOPMENT.md "Measuring start-up").
 */
object MapRequestLog {
    /** Call before the first map is created. Does nothing in release builds. */
    fun install() {
        if (!BuildConfig.PERF_LOG) return
        HttpRequestUtil.setOkHttpClient(LazyClient)
    }

    private object LazyClient : Call.Factory {
        private val client: OkHttpClient by lazy {
            val start = System.nanoTime()
            val client = OkHttpClient.Builder()
                .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST })
                .addInterceptor { chain ->
                    val request = chain.request()
                    val startedAt = PerfLog.sinceStart()
                    val begin = System.nanoTime()
                    try {
                        chain.proceed(request).also { response ->
                            PerfLog.log(
                                "http ${response.code} ${describe(request)}: " +
                                    "${(System.nanoTime() - begin) / 1_000_000} ms (started +$startedAt ms)",
                            )
                        }
                    } catch (e: java.io.IOException) {
                        PerfLog.log("http failed ${describe(request)}: ${e.message} (started +$startedAt ms)")
                        throw e
                    }
                }
                .build()
            PerfLog.log("MapLibre OkHttp client created: ${(System.nanoTime() - start) / 1_000_000} ms")
            client
        }

        override fun newCall(request: Request): Call = client.newCall(request)
    }

    /** "style", "tiles.json", "tile 9/272/186", "sprite", "glyphs" or the path, plus the host. */
    private fun describe(request: Request): String {
        val url = request.url
        val path = url.encodedPath
        val kind = when {
            path.endsWith(".pbf") && path.contains("/fonts/") -> "glyphs"
            path.endsWith(".pbf") || path.endsWith(".mvt") -> "tile " + url.pathSegments.takeLast(3).joinToString("/")
                .removeSuffix(".pbf").removeSuffix(".mvt")
            path.contains("/sprites/") -> "sprite ${url.pathSegments.last()}"
            path.contains("/styles/") -> "style ${url.pathSegments.last()}"
            else -> "tiles.json? $path"
        }
        return "$kind (${url.host})"
    }

    private const val MAX_REQUESTS_PER_HOST = 20
}
