package io.github.filbeq.fuelup.map

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.RectF
import io.github.filbeq.fuelup.BuildConfig
import io.github.filbeq.fuelup.PerfLog
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/**
 * Debug and measure builds only: logs the map's start-up milestones once per
 * process (DEVELOPMENT.md "Measuring start-up"):
 * - "map first frame": MapLibre drew its first frame;
 * - "stations drawn": the first frame in which our station or cluster layer
 *   has features on screen; also reports the activity fully drawn
 *   (`Fully drawn` in logcat, after `am start -W`);
 * - "map fully rendered" (MapLibre's `fully`: every source loaded, basemap
 *   tiles included) and "map idle".
 * "Stations drawn" is not taken from `fully`, which waits for all sources,
 * so it would mostly measure basemap tile loading.
 */
object StartupProbe {
    private var mapWatched = false
    private var stationsWatched = false

    /** Call once the MapView exists. */
    fun watchMap(mapView: MapView) {
        if (!BuildConfig.PERF_LOG || mapWatched) return
        mapWatched = true
        var first = true
        lateinit var frames: MapView.OnDidFinishRenderingFrameListener
        frames = MapView.OnDidFinishRenderingFrameListener { fully, _, _ ->
            if (first) {
                first = false
                PerfLog.mark("map first frame")
            }
            if (fully) {
                PerfLog.mark("map fully rendered")
                mapView.post { mapView.removeOnDidFinishRenderingFrameListener(frames) }
            }
        }
        mapView.addOnDidFinishRenderingFrameListener(frames)
        lateinit var idle: MapView.OnDidBecomeIdleListener
        idle = MapView.OnDidBecomeIdleListener {
            PerfLog.mark("map idle")
            mapView.post { mapView.removeOnDidBecomeIdleListener(idle) }
        }
        mapView.addOnDidBecomeIdleListener(idle)
    }

    /** Call right after the stations were handed to the map for the first time. */
    fun watchStations(mapView: MapView, map: MapLibreMap) {
        if (!BuildConfig.PERF_LOG || stationsWatched) return
        stationsWatched = true
        var framesWithout = 0
        var queryNanos = 0L
        lateinit var frames: MapView.OnDidFinishRenderingFrameListener
        frames = MapView.OnDidFinishRenderingFrameListener { _, _, _ ->
            val box = RectF(0f, 0f, mapView.width.toFloat(), mapView.height.toFloat())
            val start = System.nanoTime()
            val shown = StationLayers.hasRenderedStations(map, box)
            queryNanos += System.nanoTime() - start
            if (shown) {
                PerfLog.mark(
                    "stations drawn (after $framesWithout frames without; " +
                        "queries ${queryNanos / 1_000_000} ms in all)",
                )
                mapView.context.findActivity()?.reportFullyDrawn()
                mapView.post { mapView.removeOnDidFinishRenderingFrameListener(frames) }
            } else {
                framesWithout++
            }
        }
        mapView.addOnDidFinishRenderingFrameListener(frames)
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
