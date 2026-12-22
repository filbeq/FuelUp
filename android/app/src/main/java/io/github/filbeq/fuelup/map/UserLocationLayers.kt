package io.github.filbeq.fuelup.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import io.github.filbeq.fuelup.data.Geo
import io.github.filbeq.fuelup.data.UserPosition
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.roundToInt

/**
 * The user's position and the "near me" search radius. The position is drawn
 * honestly: a translucent disc as big as the reported accuracy (with
 * approximate location, ~1–2 km across), plus a small centre mark, never a
 * precise-looking dot. The disc and the circle are added before
 * [StationLayers] ([addBelowStations]), so they lie under the stations; only the
 * small centre mark goes on top ([addAboveStations]), since a nearby cluster
 * would otherwise cover exactly where you are. Taps still reach the stations.
 */
object UserLocationLayers {
    private const val SOURCE_ID = "fuelup-user"
    private const val ACCURACY_FILL_ID = "fuelup-user-accuracy"
    private const val RADIUS_FILL_ID = "fuelup-user-radius-fill"
    private const val RADIUS_LINE_ID = "fuelup-user-radius"
    private const val CENTRE_ID = "fuelup-user-centre"
    private const val CENTRE_IMAGE = "fuelup-user-centre"
    private const val KIND = "k"
    private const val ACCURACY = "accuracy"
    private const val RADIUS = "radius"
    private const val RADIUS_AREA = "radius-area"
    private const val CENTRE = "centre"

    /** The accuracy disc's opacity: visible over the circle's fill without an outline. */
    const val ACCURACY_OPACITY = 0.2f
    /** The circle's dashed line: its width, and dash and gap as multiples of the width (MapLibre's unit). */
    const val CIRCLE_LINE_DP = 1.75f
    const val CIRCLE_DASH = 2.5f
    const val CIRCLE_GAP = 2f
    /** Radii of the centre dot and of the ring around it. */
    const val DOT_DP = 5.5f
    const val DOT_RING_DP = 8f

    /** Points per circle: enough to look round also when zoomed in on the edge. */
    private const val CIRCLE_POINTS = 256

    private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    /**
     * The search circle (dashed line, fill of [fillAlpha]) and the accuracy disc,
     * in [color]. MapLibre stretches the dashes while zooming and shortens them
     * again at each whole zoom level.
     */
    fun addBelowStations(style: Style, color: Int, fillAlpha: Float) {
        // Tolerance 0: by default MapLibre simplifies shapes, and a small accuracy disc
        // was left with 16 corners, however many points it had.
        style.addSource(GeoJsonSource(SOURCE_ID, EMPTY, GeoJsonOptions().withTolerance(0f)))
        val accuracy = eq(get(KIND), literal(ACCURACY))
        val radius = eq(get(KIND), literal(RADIUS))
        val area = eq(get(KIND), literal(RADIUS_AREA))
        style.addLayer(FillLayer(RADIUS_FILL_ID, SOURCE_ID).withFilter(area).withProperties(fillColor(color), fillOpacity(fillAlpha)))
        style.addLayer(
            FillLayer(ACCURACY_FILL_ID, SOURCE_ID).withFilter(accuracy).withProperties(fillColor(color), fillOpacity(ACCURACY_OPACITY)),
        )
        style.addLayer(
            LineLayer(RADIUS_LINE_ID, SOURCE_ID).withFilter(radius)
                .withProperties(lineColor(color), lineWidth(CIRCLE_LINE_DP), lineDasharray(arrayOf(CIRCLE_DASH, CIRCLE_GAP))),
        )
    }

    /**
     * "You are here": small on purpose, so it never looks more precise than the
     * disc. A symbol rather than a circle, so it takes part in label placement:
     * a price label or "from" pill that would run into it is left out instead of
     * being drawn half-covered. Station icons are unaffected.
     */
    fun addAboveStations(style: Style, dot: Int, ring: Int, density: Float) {
        style.addImage(CENTRE_IMAGE, centreMark(dot, ring, density))
        style.addLayer(
            SymbolLayer(CENTRE_ID, SOURCE_ID)
                .withFilter(eq(get(KIND), literal(CENTRE)))
                .withProperties(iconImage(CENTRE_IMAGE), iconAllowOverlap(true)),
        )
    }

    /** A dot in [dot] on a slightly larger disc in [ring]. */
    private fun centreMark(dot: Int, ring: Int, density: Float): Bitmap {
        val size = (2 * DOT_RING_DP * density).roundToInt()
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val c = size / 2f
        paint.color = ring
        canvas.drawCircle(c, c, DOT_RING_DP * density, paint)
        paint.color = dot
        canvas.drawCircle(c, c, DOT_DP * density, paint)
        return bitmap
    }

    /** Shows [position] (null = nothing) and, if given, the search circle of [radiusKm]. */
    fun setData(style: Style, position: UserPosition?, radiusKm: Double?) {
        val source = style.getSourceAs<GeoJsonSource>(SOURCE_ID) ?: return
        source.setGeoJson(buildGeoJson(position, radiusKm))
    }

    fun buildGeoJson(position: UserPosition?, radiusKm: Double?): String {
        if (position == null) return EMPTY
        val features = buildList {
            if (radiusKm != null) add(polygon(RADIUS_AREA, Geo.circle(position.lat, position.lon, radiusKm, CIRCLE_POINTS)))
            add(polygon(ACCURACY, Geo.circle(position.lat, position.lon, position.accuracyMeters / 1000.0, CIRCLE_POINTS)))
            if (radiusKm != null) add(line(RADIUS, Geo.circle(position.lat, position.lon, radiusKm, CIRCLE_POINTS)))
            add(
                """{"type":"Feature","geometry":{"type":"Point","coordinates":[${position.lon},${position.lat}]},""" +
                    """"properties":{"$KIND":"$CENTRE"}}""",
            )
        }
        return """{"type":"FeatureCollection","features":[${features.joinToString(",")}]}"""
    }

    private fun polygon(kind: String, ring: List<DoubleArray>) =
        """{"type":"Feature","geometry":{"type":"Polygon","coordinates":[${coordinates(ring)}]},"properties":{"$KIND":"$kind"}}"""

    private fun line(kind: String, ring: List<DoubleArray>) =
        """{"type":"Feature","geometry":{"type":"LineString","coordinates":${coordinates(ring)}},"properties":{"$KIND":"$kind"}}"""

    private fun coordinates(ring: List<DoubleArray>) = ring.joinToString(",", "[", "]") { "[${it[0]},${it[1]}]" }
}
