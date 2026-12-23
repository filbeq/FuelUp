package io.github.filbeq.fuelup.map

import android.content.res.Resources
import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.Geo
import io.github.filbeq.fuelup.data.MapArea
import io.github.filbeq.fuelup.data.UserPosition
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.ProjectedMeters
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * Where the map is looking. Saved across screen rotation. [bearing] is the map's
 * rotation (degrees clockwise from north) and [tilt] its tilt (degrees); both 0
 * for a flat, north-up map.
 */
data class MapCamera(
    val latitude: Double,
    val longitude: Double,
    val zoom: Double,
    val bearing: Double = 0.0,
    val tilt: Double = 0.0,
) {
    companion object {
        /** The whole of Italy, islands included, on a phone screen. */
        val Italy = MapCamera(latitude = 41.8, longitude = 12.6, zoom = 4.6)

        val Saver = Saver<MapCamera, DoubleArray>(
            save = { doubleArrayOf(it.latitude, it.longitude, it.zoom, it.bearing, it.tilt) },
            // Three values: saved by a version that kept no rotation or tilt.
            restore = { MapCamera(it[0], it[1], it[2], it.getOrElse(3) { 0.0 }, it.getOrElse(4) { 0.0 }) },
        )
    }
}

/** Pixels of the map covered at each edge (controls, sheet, side panel): the rest is the free area. */
data class AreaInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Lets the screen ask what ground the map shows, at the moment it needs it: an
 * answer kept from the last camera stop is wrong once the layout has changed
 * over a map that stayed still (issue #20).
 */
class MapViewport {
    internal var source: ((AreaInsets) -> MapArea?)? = null

    /** The corners of the part of the map inside [insets], or null before the map is ready. */
    fun freeArea(insets: AreaInsets): MapArea? = source?.invoke(insets)
}

/**
 * A one-off camera move asked for by the screen. [id] tells two identical
 * requests apart (e.g. tapping "my location" twice).
 */
data class CameraCommand(val id: Long, val move: CameraMove)

sealed interface CameraMove {
    /**
     * Show the whole circle of [radiusKm] around a point, centred in the free
     * part of the map (inside [insets]) and [marginDp] clear of its edges and of
     * [buttons], see [CircleFrame].
     */
    data class FitCircle(
        val lat: Double,
        val lon: Double,
        val radiusKm: Double,
        val insets: AreaInsets,
        val buttons: List<CornerButton>,
        val marginDp: Int,
    ) : CameraMove

    /** Centre a point in the free area inside [topPx], [bottomPx] and [leftPx], zoomed in to at least [minZoom]. */
    data class Show(
        val lat: Double,
        val lon: Double,
        val minZoom: Double,
        val topPx: Int,
        val bottomPx: Int,
        val leftPx: Int = 0,
    ) : CameraMove

    /**
     * If the point is (or is about to be) hidden under the side panel, the
     * [leftPx] at the left of the map, or under the controls, the [topPx] at
     * the top, pan just enough to bring it out; else don't move.
     */
    data class Reveal(val lat: Double, val lon: Double, val leftPx: Int, val topPx: Int) : CameraMove

    /**
     * If the point isn't in the free part of the map (inside [insets]), pan just
     * enough to bring it in, clear of the edges; same zoom. Else don't move.
     */
    data class BringIntoView(val lat: Double, val lon: Double, val insets: AreaInsets) : CameraMove

    /**
     * Frame all [points] (`[lat, lon]` pairs, e.g. a municipality's stations) in the free
     * area inside [topPx], [bottomPx] and [leftPx], zoomed in at most to [maxZoom].
     */
    class FitPoints(
        val points: List<DoubleArray>,
        val maxZoom: Double,
        val topPx: Int,
        val bottomPx: Int,
        val leftPx: Int = 0,
    ) : CameraMove

    /** Back to north up and no tilt, around the same centre (the compass button). */
    data object ResetNorth : CameraMove
}

/**
 * MapLibre's classic [MapView] inside Compose.
 *
 * MapView is an old-style Android view that must be told about the screen's
 * lifecycle (start/resume/pause/stop/destroy); this composable does that, so the
 * rest of the app can treat the map like any other composable. All MapLibre glue
 * lives in this file.
 */
@Composable
fun MapLibreMap(
    styleUrl: String,
    /** Colour shown until the map's first frame, see [MapProvider.loadColor]; read once, when the map is created. */
    loadColor: Int,
    camera: MapCamera,
    onCameraIdle: (MapCamera) -> Unit,
    /** Stations as GeoJSON (see [StationLayers.buildGeoJson]); null = none yet. */
    stationsGeoJson: String?,
    stationColors: StationColors,
    labelFont: String,
    mapLabels: MapLabels,
    /** Language for place names on the map, see [LabelLanguage]. */
    labelLanguage: String,
    /** Station drawn as selected (highlight ring), or null. */
    selectedStationId: Int?,
    /** Where the selected station is when it has no marker of its own, or a missing favourite's last known spot (`lat` to `lon`); else null. */
    selectedOffMap: Pair<Double, Double>?,
    /** Stations marked with the favourite star. */
    favoriteIds: Set<Int>,
    /** Called with the id of a tapped station. Taps on clusters zoom in. */
    onStationClick: (Int) -> Unit,
    /** A tap that hit no station and no cluster. */
    onMapTapEmpty: () -> Unit,
    /** The user started moving the map (drag, pinch, a tap on a cluster), as opposed to the app. */
    onUserMovedCamera: () -> Unit,
    /** The map's rotation (degrees clockwise from north, 0–360) and tilt (degrees), on every camera frame. */
    onBearingTilt: (bearing: Float, tilt: Float) -> Unit,
    /** The user's position (null = unknown or not asked), see [UserLocationLayers]. */
    userPosition: UserPosition?,
    /** "Near me" search circle around [userPosition], or null. */
    searchRadiusKm: Double?,
    /** Colours (ARGB) of the search circle, accuracy disc and centre dot, and the circle's fill opacity, see [UserLocationLayers]. */
    locationColor: Int,
    locationFillAlpha: Float,
    locationDot: Int,
    locationDotRing: Int,
    /** Connected to the map once it's ready, see [MapViewport]. */
    viewport: MapViewport,
    /** A point to watch (the selected station, `lat` to `lon`), or null. */
    watchedPoint: Pair<Double, Double>?,
    /** What covers the map's edges, for [onWatchedVisible]. */
    watchedInsets: AreaInsets,
    /**
     * Whether [watchedPoint] is in the free part of the map (inside [watchedInsets]):
     * whenever the camera stops, and when the point or the insets change.
     */
    onWatchedVisible: (Boolean) -> Unit,
    /** Latest camera move asked for, or null. */
    cameraCommand: CameraCommand?,
    /** A [CameraMove.FitPoints] has ended, also with nothing to move; not called if the user or another move cut it short. */
    onPointsFramed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val currentOnCameraIdle = rememberUpdatedState(onCameraIdle)
    val currentOnPointsFramed = rememberUpdatedState(onPointsFramed)
    val currentColors = rememberUpdatedState(stationColors)
    val currentOnStationClick = rememberUpdatedState(onStationClick)
    val currentOnMapTapEmpty = rememberUpdatedState(onMapTapEmpty)
    val currentOnUserMovedCamera = rememberUpdatedState(onUserMovedCamera)
    val currentOnBearingTilt = rememberUpdatedState(onBearingTilt)
    val currentWatchedPoint = rememberUpdatedState(watchedPoint)
    val currentWatchedInsets = rememberUpdatedState(watchedInsets)
    val currentOnWatchedVisible = rememberUpdatedState(onWatchedVisible)
    val currentLocationColor = rememberUpdatedState(locationColor)
    val currentLocationFillAlpha = rememberUpdatedState(locationFillAlpha)
    val currentLocationDot = rememberUpdatedState(locationDot)
    val currentLocationDotRing = rememberUpdatedState(locationDotRing)
    // The style currently on screen, once fully loaded (null while loading).
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    val mapView = remember {
        val options = MapLibreMapOptions.createFromAttributes(context)
            .camera(
                CameraPosition.Builder()
                    .target(LatLng(camera.latitude, camera.longitude))
                    .zoom(camera.zoom)
                    .bearing(camera.bearing)
                    .tilt(camera.tilt)
                    .build(),
            )
            // The style's own background while loading, not MapLibre's beige (a light
            // flash before the dark map, issue #9).
            .foregroundLoadColor(loadColor)
            // Credits are shown by our own attribution bar (see MapProvider).
            .attributionEnabled(false)
            .logoEnabled(false)
            // Our own compass button replaces it (MapLibre's sat under the search bar).
            .compassEnabled(false)
        PerfLog.time("MapView created") { MapView(context, options).apply { onCreate(null) } }.apply {
            StartupProbe.watchMap(this)
            getMapAsync { map ->
                PerfLog.mark("map ready")
                viewport.source = { insets -> if (width == 0 || height == 0) null else freeArea(map, width, height, insets) }
                map.addOnMapClickListener { latLng ->
                    val style = map.style?.takeIf { it.isFullyLoaded } ?: return@addOnMapClickListener false
                    val point = map.projection.toScreenLocation(latLng)
                    var station = false
                    val hit = StationLayers.handleTap(map, style, point, resources.displayMetrics.density) {
                        station = true
                        currentOnStationClick.value(it)
                    }
                    when {
                        !hit -> currentOnMapTapEmpty.value()
                        // A cluster tap zooms in: the user moved the map, as with a gesture.
                        !station -> currentOnUserMovedCamera.value()
                    }
                    hit
                }
                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) currentOnUserMovedCamera.value()
                }
                val reportBearingTilt = {
                    val position = map.cameraPosition
                    currentOnBearingTilt.value(position.bearing.toFloat(), position.tilt.toFloat())
                }
                map.addOnCameraMoveListener { reportBearingTilt() }
                // A map rebuilt turned or tilted hasn't moved yet: the compass still has to show.
                reportBearingTilt()
                map.addOnCameraIdleListener {
                    if (width == 0 || height == 0) return@addOnCameraIdleListener
                    // The place in the middle of the view, not the camera's target: after
                    // fitting the "near me" circle the camera keeps padding (top controls,
                    // sheet), so its target is off-centre, and a map rebuilt from it (e.g.
                    // after rotation, without padding) would show a shifted view.
                    val centre = map.projection.fromScreenLocation(PointF(width / 2f, height / 2f))
                    val position = map.cameraPosition
                    currentOnCameraIdle.value(
                        MapCamera(centre.latitude, centre.longitude, position.zoom, position.bearing, position.tilt),
                    )
                    currentWatchedPoint.value?.let { point ->
                        currentOnWatchedVisible.value(isInFreeArea(map, point, width, height, currentWatchedInsets.value))
                    }
                }
            }
        }
    }

    // Changing the app language recreates the screen, so the language is fixed here.
    LaunchedEffect(mapView, styleUrl) {
        loadedStyle = null
        mapView.getMapAsync { map ->
            PerfLog.mark("style requested")
            map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
                PerfLog.mark("style loaded")
                LabelLanguage.apply(style, labelLanguage)
                // Added first, so it lies under the stations.
                UserLocationLayers.addBelowStations(style, currentLocationColor.value, currentLocationFillAlpha.value)
                // A new style starts empty: add our source and layers every time.
                StationLayers.addTo(style, currentColors.value, labelFont, density, mapLabels)
                UserLocationLayers.addAboveStations(style, currentLocationDot.value, currentLocationDotRing.value, density)
                PerfLog.mark("our layers added")
                loadedStyle = style
            }
        }
    }

    LaunchedEffect(loadedStyle, stationsGeoJson) {
        loadedStyle?.let { StationLayers.setData(it, stationsGeoJson) }
        if (loadedStyle != null && stationsGeoJson != null) {
            mapView.getMapAsync { map -> StartupProbe.watchStations(mapView, map) }
        }
    }

    LaunchedEffect(loadedStyle, selectedStationId) {
        loadedStyle?.let { StationLayers.setSelected(it, selectedStationId) }
    }

    LaunchedEffect(loadedStyle, favoriteIds) {
        loadedStyle?.let { StationLayers.setFavorites(it, favoriteIds) }
    }

    LaunchedEffect(loadedStyle, selectedOffMap) {
        loadedStyle?.let { StationLayers.setSelectedOffMap(it, selectedOffMap) }
    }

    LaunchedEffect(loadedStyle, userPosition, searchRadiusKm) {
        loadedStyle?.let { UserLocationLayers.setData(it, userPosition, searchRadiusKm) }
    }

    LaunchedEffect(watchedPoint, watchedInsets) {
        val point = watchedPoint ?: return@LaunchedEffect
        mapView.getMapAsync { map ->
            if (mapView.width > 0 && mapView.height > 0) {
                currentOnWatchedVisible.value(isInFreeArea(map, point, mapView.width, mapView.height, watchedInsets))
            }
        }
    }

    LaunchedEffect(cameraCommand) {
        val move = cameraCommand?.move ?: return@LaunchedEffect
        mapView.getMapAsync { map -> moveCamera(map, move, mapView.width, mapView.height) { currentOnPointsFramed.value() } }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        // Replays ON_START/ON_RESUME if the screen is already started.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewport.source = null
            // The map is leaving the screen (or the activity is closing):
            // walk it down to "destroyed" in the order MapView expects.
            val state = lifecycle.currentState
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    // TalkBack: our own words, in the app's language, instead of MapLibre's
    // English-only "Showing a Map created with MapLibre…".
    val description = stringResource(R.string.map_description)
    AndroidView(factory = { mapView }, modifier = modifier, update = { it.contentDescription = description })
}

/** The corners of the map inside [insets] (the whole map if they leave nothing), clockwise from the top left. */
private fun freeArea(map: MapLibreMap, width: Int, height: Int, insets: AreaInsets): MapArea {
    val fits = insets.left + insets.right < width && insets.top + insets.bottom < height
    val left = if (fits) insets.left.toFloat() else 0f
    val top = if (fits) insets.top.toFloat() else 0f
    val right = if (fits) (width - insets.right).toFloat() else width.toFloat()
    val bottom = if (fits) (height - insets.bottom).toFloat() else height.toFloat()
    return MapArea(
        listOf(PointF(left, top), PointF(right, top), PointF(right, bottom), PointF(left, bottom)).map {
            val latLng = map.projection.fromScreenLocation(it)
            doubleArrayOf(latLng.latitude, latLng.longitude)
        },
    )
}

/** True if [point] (`lat` to `lon`) is in the free part of the map, its selection ring whole. */
private fun isInFreeArea(map: MapLibreMap, point: Pair<Double, Double>, width: Int, height: Int, insets: AreaInsets): Boolean {
    val screen = map.projection.toScreenLocation(LatLng(point.first, point.second))
    return KeepInView.inside(screen.x, screen.y, width, height, insets, RING_RADIUS_DP * Resources.getSystem().displayMetrics.density)
}

private fun moveCamera(map: MapLibreMap, move: CameraMove, width: Int, height: Int, onPointsFramed: () -> Unit) {
    val density = Resources.getSystem().displayMetrics.density
    when (move) {
        is CameraMove.FitCircle -> {
            val bounds = LatLngBounds.Builder()
                .includes(Geo.circle(move.lat, move.lon, move.radiusKm, points = 16).map { LatLng(it[1], it[0]) })
                .build()
            if (width == 0 || height == 0) return
            val square = CircleFrame.place(width, height, move.insets, move.buttons, move.marginDp * density)
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, square.left, square.top, square.right, square.bottom))
        }
        is CameraMove.Show -> {
            val zoom = maxOf(map.cameraPosition.zoom, move.minZoom)
            // Centred in the free area: the padding is set every time, since a
            // circle fit leaves its own (a different sheet height) behind.
            val position = CameraPosition.Builder()
                .target(LatLng(move.lat, move.lon))
                .zoom(zoom)
                .padding(move.leftPx.toDouble(), move.topPx.toDouble(), 0.0, move.bottomPx.toDouble())
                .build()
            map.animateCamera(CameraUpdateFactory.newCameraPosition(position))
        }
        is CameraMove.FitPoints -> {
            val side = (FIT_MARGIN_DP * density).toInt()
            val padding = intArrayOf(move.leftPx + side, move.topPx + side, side, move.bottomPx + side)
            val first = move.points.firstOrNull() ?: return
            // One station (or all at one spot): no area to fit, centre it.
            val fitted = if (move.points.all { it[0] == first[0] && it[1] == first[1] }) {
                null
            } else {
                map.getCameraForLatLngBounds(
                    LatLngBounds.Builder().includes(move.points.map { LatLng(it[0], it[1]) }).build(),
                    padding,
                )
            }
            val position = CameraPosition.Builder()
                .target(fitted?.target ?: LatLng(first[0], first[1]))
                .zoom(minOf(fitted?.zoom ?: move.maxZoom, move.maxZoom))
                // Set every time, like Show: a circle fit leaves its own padding behind.
                .padding(padding[0].toDouble(), padding[1].toDouble(), padding[2].toDouble(), padding[3].toDouble())
                .build()
            // Not the camera's "idle" event: after a drag that cuts the move short, that comes
            // before "the user moved" and the list would open for the wrong place (issue #35).
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(position),
                object : MapLibreMap.CancelableCallback {
                    override fun onCancel() = Unit

                    override fun onFinish() = onPointsFramed()
                },
            )
        }
        CameraMove.ResetNorth -> {
            val position = CameraPosition.Builder(map.cameraPosition).bearing(0.0).tilt(0.0).build()
            map.animateCamera(CameraUpdateFactory.newCameraPosition(position), 400)
        }
        is CameraMove.Reveal -> {
            val station = LatLng(move.lat, move.lon)
            val point = map.projection.toScreenLocation(station)
            // Some room beside the panel and under the controls, so the marker isn't squeezed against them.
            val margin = REVEAL_MARGIN_DP * density
            val dx = KeepInView.shiftInto(point.x, move.leftPx + margin, Float.POSITIVE_INFINITY)
            val dy = KeepInView.shiftInto(point.y, move.topPx + margin, Float.POSITIVE_INFINITY)
            pan(map, station, dx, dy)
        }
        is CameraMove.BringIntoView -> {
            val station = LatLng(move.lat, move.lon)
            val point = map.projection.toScreenLocation(station)
            val insets = move.insets
            if (width == 0 || height == 0) return
            if (KeepInView.inside(point.x, point.y, width, height, insets, RING_RADIUS_DP * density)) return
            // Like Reveal, clear of the edges so the marker isn't squeezed against them.
            val margin = REVEAL_MARGIN_DP * density
            val dx = KeepInView.shiftInto(point.x, insets.left + margin, width - insets.right - margin)
            val dy = KeepInView.shiftInto(point.y, insets.top + margin, height - insets.bottom - margin)
            pan(map, station, dx, dy)
        }
    }
}

/**
 * Moves the map so that [point] ends [dx], [dy] pixels from where it is on screen
 * now, in 300 ms. The camera target moves over the ground by the distance from
 * the place now at the wanted pixels to [point]: exact on a turned or tilted map
 * too, where a pixel higher up the view covers more ground. Not scrollBy: it
 * doesn't end in a camera-idle event, so the camera saved for a rotation would
 * miss the move.
 */
private fun pan(map: MapLibreMap, point: LatLng, dx: Float, dy: Float) {
    if (dx == 0f && dy == 0f) return
    val projection = map.projection
    val screen = projection.toScreenLocation(point)
    val wanted = projection.getProjectedMetersForLatLng(projection.fromScreenLocation(PointF(screen.x + dx, screen.y + dy)))
    val from = projection.getProjectedMetersForLatLng(point)
    val target = projection.getProjectedMetersForLatLng(map.cameraPosition.target ?: return)
    val moved = ProjectedMeters(
        target.northing + from.northing - wanted.northing,
        target.easting + from.easting - wanted.easting,
    )
    map.animateCamera(CameraUpdateFactory.newLatLng(projection.getLatLngForProjectedMeters(moved)), 300)
}

private const val REVEAL_MARGIN_DP = 48

/** The selection ring's radius (see StationLayers): a station counts as visible when all of it is. */
private const val RING_RADIUS_DP = 13

/** Room around a framed municipality, so its outermost stations aren't squeezed against the edges. */
private const val FIT_MARGIN_DP = 32
