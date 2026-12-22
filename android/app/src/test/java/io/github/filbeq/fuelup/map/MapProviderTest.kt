package io.github.filbeq.fuelup.map

import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.isDark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapProviderTest {
    private val provider = OpenFreeMap

    @Test
    fun chosenStyleIgnoresTheAppTheme() {
        for (darkTheme in listOf(false, true)) {
            assertEquals(provider.darkStyleUrl, provider.styleUrl(MapStyleMode.DARK, darkTheme))
            assertEquals(provider.lightStyleUrl, provider.styleUrl(MapStyleMode.LIGHT, darkTheme))
        }
    }

    @Test
    fun automaticStyleFollowsTheAppTheme() {
        assertEquals(provider.darkStyleUrl, provider.styleUrl(MapStyleMode.AUTOMATIC, darkTheme = true))
        assertEquals(provider.lightStyleUrl, provider.styleUrl(MapStyleMode.AUTOMATIC, darkTheme = false))
    }

    @Test
    fun darknessMatchesTheLoadedStyle() {
        // Cluster colours and status bar icons (isDark) must agree with the style on screen.
        for (mode in MapStyleMode.entries) {
            for (darkTheme in listOf(false, true)) {
                val dark = provider.styleUrl(mode, darkTheme) == provider.darkStyleUrl
                assertEquals("$mode, darkTheme=$darkTheme", dark, mode.isDark(darkTheme))
            }
        }
    }

    @Test
    fun loadColourIsTheBackgroundOfTheLoadedStyle() {
        // Issue #9: no light colour before the dark map (and the reverse).
        for (mode in MapStyleMode.entries) {
            for (darkTheme in listOf(false, true)) {
                val expected = if (provider.styleUrl(mode, darkTheme) == provider.darkStyleUrl) provider.darkBackground else provider.lightBackground
                assertEquals("$mode, darkTheme=$darkTheme", expected, provider.loadColor(mode, darkTheme))
            }
        }
    }

    @Test
    fun backgroundsAreOpaqueAndDarkOnlyForTheDarkStyle() {
        assertEquals(0xFF, provider.lightBackground ushr 24)
        assertEquals(0xFF, provider.darkBackground ushr 24)
        assertTrue(luma(provider.lightBackground) > 200)
        assertTrue(luma(provider.darkBackground) < 100)
    }

    private fun luma(argb: Int): Double =
        0.299 * (argb shr 16 and 0xFF) + 0.587 * (argb shr 8 and 0xFF) + 0.114 * (argb and 0xFF)

    @Test
    fun sketchColoursFollowTheLoadedStyle() {
        // The tutorial's drawn map looks like the map the user will see.
        for (mode in MapStyleMode.entries) {
            for (darkTheme in listOf(false, true)) {
                val expected = if (provider.styleUrl(mode, darkTheme) == provider.darkStyleUrl) provider.darkSketch else provider.lightSketch
                assertEquals("$mode, darkTheme=$darkTheme", expected, provider.sketchColors(mode, darkTheme))
            }
        }
        assertEquals(provider.lightBackground, provider.lightSketch.background)
        assertEquals(provider.darkBackground, provider.darkSketch.background)
    }
}
