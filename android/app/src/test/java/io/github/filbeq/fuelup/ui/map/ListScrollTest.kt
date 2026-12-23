package io.github.filbeq.fuelup.ui.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the "near me" and area lists stand after their rows change (issue #29). */
class ListScrollTest {
    private val petrol = "PRICE petrol 5"
    private val diesel = "PRICE diesel 5"

    @Test
    fun aNewChoiceAlwaysShowsTheFirstRows() {
        assertTrue(listGoesToTop(petrol, diesel, atTop = false))
        assertTrue(listGoesToTop(petrol, diesel, atTop = true))
    }

    @Test
    fun newPricesOrPositionKeepAListAtItsTop() {
        assertTrue(listGoesToTop(petrol, petrol, atTop = true))
    }

    @Test
    fun newPricesOrPositionLeaveAScrolledListAlone() {
        assertFalse(listGoesToTop(petrol, petrol, atTop = false))
    }

    /**
     * A rotation or a restored app: the saved choice, then no prices, then the
     * same fuel's. As in MapScreen, "no prices" is never remembered as the choice.
     */
    @Test
    fun aRestoredListKeepsItsScroll() {
        assertFalse("prices not read yet", listGoesToTop(petrol, null, atTop = false))
        assertFalse("the same fuel's prices", listGoesToTop(petrol, petrol, atTop = false))
        assertFalse("nothing was saved", listGoesToTop(null, petrol, atTop = false))
    }
}
