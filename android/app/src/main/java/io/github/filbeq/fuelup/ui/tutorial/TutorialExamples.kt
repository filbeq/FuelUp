package io.github.filbeq.fuelup.ui.tutorial

import io.github.filbeq.fuelup.data.CompareGroup
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.FuelKind
import io.github.filbeq.fuelup.data.PriceClass
import io.github.filbeq.fuelup.data.RankedPrice
import io.github.filbeq.fuelup.data.ServiceMode
import io.github.filbeq.fuelup.ui.station.FuelRow
import io.github.filbeq.fuelup.ui.station.PriceInfo
import io.github.filbeq.fuelup.ui.station.StationDetails
import java.time.Instant

/**
 * Invented prices and a station for the tutorial's illustrations. Prices are
 * close to the real ones (medians of the data of 20 Dec 2026), so the examples
 * look right; they are never compared with anything.
 */
internal object TutorialExamples {
    /** How far the cheap and expensive examples are from the average one. */
    const val STEP_MILLI = 30L

    /** A typical price of [choice], in thousandths of a euro (per litre, per kg for methane and LNG). */
    fun averageMilli(choice: FuelChoice): Long {
        val self = !choice.modeApplies || choice.mode == ServiceMode.SELF
        return when (choice.fuel) {
            FuelKind.PETROL -> if (self) 1_869 else 2_049
            FuelKind.DIESEL -> if (self) 2_129 else 2_309
            FuelKind.LPG -> 839
            FuelKind.CNG -> 2_159
            FuelKind.LNG -> 2_149
            FuelKind.OTHER -> 1_869
        }
    }

    /** The example price of each class the tutorial shows: cheap, average, expensive. */
    fun pricesMilli(choice: FuelChoice): Map<PriceClass, Long> {
        val average = averageMilli(choice)
        return mapOf(
            PriceClass.CHEAP to average - STEP_MILLI,
            PriceClass.AVERAGE to average,
            PriceClass.EXPENSIVE to average + STEP_MILLI,
        )
    }

    /** The invented station [name] selling [choice] at the average price, reported at [reported]. */
    fun station(name: String, choice: FuelChoice, reported: Instant): Pair<StationDetails, RankedPrice> {
        val price = PriceInfo(averageMilli(choice), reported)
        val self = !choice.modeApplies || choice.mode == ServiceMode.SELF
        val details = StationDetails(
            id = -1,
            name = name,
            brand = "",
            motorway = false,
            address = "",
            municipality = "",
            province = "",
            lat = 0.0,
            lon = 0.0,
            rows = listOf(
                FuelRow(
                    name = "",
                    kind = choice.fuel,
                    std = true,
                    perKg = choice.fuel == FuelKind.CNG || choice.fuel == FuelKind.LNG,
                    self = price.takeIf { self },
                    served = price.takeIf { !self },
                ),
            ),
        )
        val ranked = RankedPrice(price.priceMilli, reported.epochSecond, CompareGroup.ROAD, PriceClass.AVERAGE, diffFromMedianMilli = 0.0)
        return details to ranked
    }
}
