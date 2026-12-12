package io.github.filbeq.fuelup.map

import androidx.annotation.StringRes
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.isDark

/** One credit line required by a map provider, with the page it links to. */
data class MapAttribution(@StringRes val label: Int, val url: String)

/** Where map styles/tiles come from, and whom we must credit for them. */
data class MapProvider(
    val lightStyleUrl: String,
    val darkStyleUrl: String,
    /**
     * Background colours (ARGB) of the two styles, shown by the map until it
     * has drawn its first frame (instead of MapLibre's default beige).
     */
    val lightBackground: Int,
    val darkBackground: Int,
    /** A font the style's glyph server provides, for our own labels (cluster counts). */
    val labelFont: String,
    val attributions: List<MapAttribution>,
)

/** The style to load for a map-style setting and the current app theme. */
fun MapProvider.styleUrl(mode: MapStyleMode, darkTheme: Boolean): String = when (mode) {
    MapStyleMode.AUTOMATIC -> if (darkTheme) darkStyleUrl else lightStyleUrl
    MapStyleMode.LIGHT -> lightStyleUrl
    MapStyleMode.DARK -> darkStyleUrl
}

/** The colour the map shows while loading: the background of the style [styleUrl] picks. */
fun MapProvider.loadColor(mode: MapStyleMode, darkTheme: Boolean): Int =
    if (mode.isDark(darkTheme)) darkBackground else lightBackground

/** OpenFreeMap: free vector tiles from OpenStreetMap data, no API key needed. */
val OpenFreeMap = MapProvider(
    lightStyleUrl = "https://tiles.openfreemap.org/styles/liberty",
    // "fiord" (dark blue-grey) rather than "dark": clearly more readable on a phone
    // at night (compared on a Redmi Note 9 Pro, October 2026).
    darkStyleUrl = "https://tiles.openfreemap.org/styles/fiord",
    // Copied from each style's "background" layer (background-color), as of
    // December 2026. OpenFreeMap may retouch them; they only need to be close,
    // since they show for ~100 ms at start-up before the map draws itself.
    lightBackground = 0xFFF8F4F0.toInt(),
    darkBackground = 0xFF45516E.toInt(),
    labelFont = "Noto Sans Bold",
    attributions = listOf(
        MapAttribution(R.string.attribution_openfreemap, "https://openfreemap.org"),
        MapAttribution(R.string.attribution_openmaptiles, "https://www.openmaptiles.org"),
        MapAttribution(R.string.attribution_osm, "https://www.openstreetmap.org/copyright"),
    ),
)

/**
 * The provider used by the whole app (map, attribution bar, About screen).
 * To switch provider, define another [MapProvider] and change this line.
 */
val CurrentMapProvider: MapProvider = OpenFreeMap
