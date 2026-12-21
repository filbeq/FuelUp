package io.github.filbeq.fuelup.map

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class MapCameraTest {
    private fun save(camera: MapCamera) = with(MapCamera.Saver) { SaverScope { true }.save(camera) }!!

    @Test
    fun savedCameraKeepsRotationAndTilt() {
        val camera = MapCamera(latitude = 45.07, longitude = 7.69, zoom = 12.5, bearing = 45.0, tilt = 30.0)

        assertEquals(camera, MapCamera.Saver.restore(save(camera)))
    }

    @Test
    fun cameraSavedWithoutRotationAndTiltLoadsFlatAndNorthUp() {
        val restored = MapCamera.Saver.restore(doubleArrayOf(45.07, 7.69, 12.5))

        assertEquals(MapCamera(latitude = 45.07, longitude = 7.69, zoom = 12.5, bearing = 0.0, tilt = 0.0), restored)
    }
}
