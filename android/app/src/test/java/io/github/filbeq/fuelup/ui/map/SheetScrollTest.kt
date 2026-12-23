package io.github.filbeq.fuelup.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Drags that start on the list's rows: when the finger lifts, the sheet is let go once (issue #33). */
class SheetScrollTest {
    private val sheet = MapSheetState(SheetStop.Collapsed).apply {
        place(mapOf(SheetStop.Hidden to 2400f, SheetStop.Collapsed to 1500f, SheetStop.Expanded to 100f), minimised = false)
    }
    private val releases = mutableListOf<Float>()
    private val scroll = SheetScroll(sheet) { releases += it }

    private fun drag(y: Float) = scroll.onPreScroll(Offset(0f, y), NestedScrollSource.UserInput)

    /** As Compose does at the end of every gesture: the list flings with what is left. */
    private fun lift(velocity: Float) = runBlocking {
        val left = velocity - scroll.onPreFling(Velocity(0f, velocity)).y
        scroll.onPostFling(Velocity.Zero, Velocity(0f, left))
    }

    @Test
    fun aFlickUpReleasesTheSheetOnceWithItsSpeed() {
        drag(-80f)
        lift(-1800f)
        assertEquals(listOf(-1800f), releases)
    }

    @Test
    fun aDragDownReleasesItOnceToo() {
        scroll.onPostScroll(Offset.Zero, Offset(0f, 80f), NestedScrollSource.UserInput)
        lift(900f)
        assertEquals(listOf(900f), releases)
    }

    @Test
    fun aGestureCutShortDoesntSwallowTheNextRelease() {
        drag(-80f)
        // A new touch before the list has flung: no onPostFling.
        runBlocking { scroll.onPreFling(Velocity(0f, -1800f)) }
        scroll.onPostScroll(Offset.Zero, Offset(0f, 40f), NestedScrollSource.UserInput)
        lift(700f)
        assertEquals(listOf(-1800f, 700f), releases)
    }
}
