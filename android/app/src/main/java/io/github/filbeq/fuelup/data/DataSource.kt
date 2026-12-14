package io.github.filbeq.fuelup.data

import io.github.filbeq.fuelup.BuildConfig

/**
 * Where the station data comes from. `BuildConfig.TEST_*` are always empty
 * except in debug builds made for the test server (DEVELOPMENT.md "Testing
 * failed downloads").
 */
object DataSource {
    /** The copy published by the FuelUp data workflow (GitHub Pages). */
    val BASE_URL = BuildConfig.TEST_PAGES_URL.ifEmpty { "https://filbeq.github.io/FuelUp/" }
    const val META_FILE = "meta.json"
    const val STATIONS_FILE = "stations.json"

    // MIMIT's own files, downloaded and cleaned on the phone. Since 16 Oct 2026
    // MIMIT answers only Italian IP addresses (issue #4).
    private val MIMIT_URL = BuildConfig.TEST_MIMIT_URL.ifEmpty { "https://www.mimit.gov.it/images/exportCSV/" }
    val MIMIT_PRICES_URL = MIMIT_URL + "prezzo_alle_8.csv"
    val MIMIT_STATIONS_URL = MIMIT_URL + "anagrafica_impianti_attivi.csv"
}

/** Where the data on screen came from. */
enum class DataOrigin {
    /** Downloaded from MIMIT and cleaned on the phone. */
    MIMIT,
    /** The copy published by FuelUp on GitHub Pages. */
    PAGES,
}
