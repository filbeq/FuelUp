package io.github.filbeq.fuelup.ui.tutorial

import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.PriceClass
import io.github.filbeq.fuelup.data.PriceRanking
import io.github.filbeq.fuelup.data.ServiceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialExamplesTest {
    private val choices = FuelChoice.SELECTABLE.flatMap { fuel -> ServiceMode.entries.map { FuelChoice(fuel, it) } }

    @Test
    fun eachExampleIsInItsOwnClassForEveryFuel() {
        // The words under the markers must match how the app would class those prices.
        for (choice in choices) {
            val prices = TutorialExamples.pricesMilli(choice)
            val average = TutorialExamples.averageMilli(choice)
            val thresholds = PriceRanking.THRESHOLDS.getValue(choice.fuel)
            assertEquals(listOf(PriceClass.CHEAP, PriceClass.AVERAGE, PriceClass.EXPENSIVE), prices.keys.toList())
            prices.forEach { (priceClass, milli) ->
                assertEquals("$choice $priceClass", priceClass, PriceRanking.classify((milli - average).toDouble(), thresholds))
            }
        }
    }

    @Test
    fun pricesArePlausible() {
        for (choice in choices) {
            val average = TutorialExamples.averageMilli(choice)
            assertTrue("$choice $average", average in 500..3_000)
        }
    }

    @Test
    fun theStationSellsTheChoiceAtTheAveragePrice() {
        val reported = java.time.Instant.parse("2026-12-20T07:00:00Z")
        for (choice in choices) {
            val (details, ranked) = TutorialExamples.station("Via Roma", choice, reported)
            assertEquals("Via Roma", details.displayName)
            assertEquals(TutorialExamples.averageMilli(choice), ranked.priceMilli)
            assertEquals(PriceClass.AVERAGE, ranked.priceClass)
            val row = details.rows.single()
            assertEquals(choice.fuel, row.kind)
            assertEquals(TutorialExamples.averageMilli(choice), row.preferred?.priceMilli)
        }
    }
}
