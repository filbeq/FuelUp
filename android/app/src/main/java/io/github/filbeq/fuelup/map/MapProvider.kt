package io.github.filbeq.fuelup.map

import androidx.annotation.StringRes
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.isDark

/**
 * Colours (ARGB) of a style's streets and buildings, for a map drawn by the
 * app itself (the tutorial's illustrations), so it looks like the real one.
 */
data class SketchColors(val background: Int, val block: Int, val street: Int, val streetCasing: Int, val water: Int)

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
    /** Streets and buildings of the two styles, for [sketchColors]. */
    val lightSketch: SketchColors,
    val darkSketch: SketchColors,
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

/** Colours for a drawn map that looks like the style [styleUrl] picks. */
fun MapProvider.sketchColors(mode: MapStyleMode, darkTheme: Boolean): SketchColors =
    if (mode.isDark(darkTheme)) darkSketch else lightSketch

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
    // From the same layers: building, road_minor and its casing, water (liberty);
    // building and highway_minor over the background, water (fiord, which has no
    // minor casing: highway_major_casing). Parks and the orange major-road casing are
    // left out on purpose: the drawn map sits next to the price colours.
    lightSketch = SketchColors(
        background = 0xFFF8F4F0.toInt(),
        block = 0xFFDCD9D6.toInt(),
        street = 0xFFFFFFFF.toInt(),
        streetCasing = 0xFFCFCDCA.toInt(),
        water = 0xFF9EBDFF.toInt(),
    ),
    darkSketch = SketchColors(
        background = 0xFF45516E.toInt(),
        block = 0xFF283052.toInt(),
        street = 0xFF586589.toInt(),
        streetCasing = 0xFF5A678C.toInt(),
        // fiord's water (#38435C) all but vanishes at this size: a step lighter.
        water = 0xFF4A5C85.toInt(),
    ),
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
