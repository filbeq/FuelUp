package io.github.filbeq.fuelup.map

import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.isDark
import org.junit.Assert.assertEquals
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
}
