import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension

// Top-level build file: plugin versions come from gradle/libs.versions.toml.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kover) apply false
}

// Code coverage of the unit tests: ./gradlew -Pcoverage coverage
// (DEVELOPMENT.md "Code coverage"). Measurement only, no thresholds. Without
// -Pcoverage the plugin isn't applied at all, so tests, lint and release
// builds never depend on it. :cli is left out: a thin wrapper without tests.
if (providers.gradleProperty("coverage").isPresent) {
    val kover = "org.jetbrains.kotlinx.kover"
    val measured = listOf(":core", ":app")

    fun KoverProjectExtension.excludeNoise() {
        reports.filters.excludes.classes(
            // Generated: Android, kotlinx.serialization, the Compose compiler.
            "*.BuildConfig",
            "*.R",
            "*.R\$*",
            "*\$\$serializer",
            "*.ComposableSingletons\$*",
            "*\$DefaultImpls",
            // Logging for debug and measure builds, not in the release app.
            "io.github.filbeq.fuelup.PerfLog*",
            "io.github.filbeq.fuelup.map.StartupProbe*",
            "io.github.filbeq.fuelup.map.MapRequestLog*",
        )
    }

    apply(plugin = kover)
    measured.forEach { path ->
        project(path) {
            apply(plugin = kover)
            configure<KoverProjectExtension> { excludeNoise() }
        }
    }
    configure<KoverProjectExtension> {
        excludeNoise()
        merge {
            projects(*measured.toTypedArray())
            // :core's tests + the app's debug unit tests (the release ones are
            // the same tests again).
            createVariant("unit") {
                add("jvm", optional = true)
                add("debug", optional = true)
            }
        }
    }

    tasks.register("coverage") {
        group = "verification"
        description = "Runs the unit tests and writes HTML and XML coverage reports."
        dependsOn(
            "koverHtmlReportUnit",
            "koverXmlReportUnit",
            ":core:koverHtmlReport",
            ":core:koverXmlReport",
            ":app:koverHtmlReportDebug",
            ":app:koverXmlReportDebug",
        )
    }
}
