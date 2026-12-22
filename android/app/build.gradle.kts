import java.util.Properties

/**
 * versionCode derived from versionName "MAJOR.MINOR.PATCH": MAJOR * 10000 +
 * MINOR * 100 + PATCH (0.1.0 -> 100, 1.2.3 -> 10203). Android only installs an
 * update with a higher versionCode, so this grows with every release as long as
 * MINOR and PATCH stay below 100.
 */
fun versionCodeOf(versionName: String): Int {
    val parts = versionName.split(".").map { it.toIntOrNull() }
    require(parts.size == 3 && parts.all { it != null && it in 0..99 }) {
        "versionName must be MAJOR.MINOR.PATCH with numbers 0-99, was '$versionName'"
    }
    val (major, minor, patch) = parts.map { it!! }
    return major * 10000 + minor * 100 + patch
}

/**
 * Release signing, kept out of git. CI passes environment variables (from the
 * repository secrets); locally, android/keystore.properties (git-ignored) holds
 * the same values. With neither, the release APK is built unsigned.
 * The keystore is PKCS12, so the key's password is the keystore's password.
 */
val keystoreProperties = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun signingValue(envName: String, propertyName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotEmpty() } ?: keystoreProperties.getProperty(propertyName)

val releaseStoreFile = signingValue("RELEASE_KEYSTORE_FILE", "storeFile")

val appVersionName = "0.3.1" // bump for every release, see DEVELOPMENT.md "Releases"

/**
 * The daily "is there a newer version?" question to GitHub (DEVELOPMENT.md
 * "Update notice"). -PupdateCheck=false leaves it out of a release build: a
 * Play Store build must be built that way.
 */
val updateCheck = providers.gradleProperty("updateCheck").getOrElse("true").toBoolean()

/**
 * The same check in FuelUp Dev (debug and measure builds): off, because its link
 * leads to the release app, unless -PreleasesUrl=... says where to ask.
 * -PinstalledVersion=0.3.0: the version to compare with, instead of the real one.
 */
val testReleasesUrl = providers.gradleProperty("releasesUrl").getOrElse("")
val testAppVersion = providers.gradleProperty("installedVersion").getOrElse("")

fun com.android.build.api.dsl.ApplicationBuildType.updateCheckForDev() {
    buildConfigField("boolean", "UPDATE_CHECK", "${testReleasesUrl.isNotEmpty()}")
    buildConfigField("String", "TEST_RELEASES_URL", "\"$testReleasesUrl\"")
    buildConfigField("String", "TEST_APP_VERSION", "\"$testAppVersion\"")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.filbeq.fuelup"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.filbeq.fuelup"
        minSdk = 26
        targetSdk = 36
        versionName = appVersionName
        versionCode = versionCodeOf(appVersionName)
        // Other addresses for the data, in debug builds only (see below).
        buildConfigField("String", "TEST_PAGES_URL", "\"\"")
        buildConfigField("String", "TEST_MIMIT_URL", "\"\"")
        buildConfigField("String", "TEST_RELEASES_URL", "\"\"")
        buildConfigField("String", "TEST_APP_VERSION", "\"\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = signingValue("RELEASE_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("RELEASE_KEY_ALIAS", "keyAlias")
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        debug {
            // Installed as a separate app ("FuelUp Dev", badged icon in
            // src/debug/res), so testing never touches the release install and
            // its data. The Kotlin package (namespace) is unchanged.
            applicationIdSuffix = ".debug"
            // Debug builds only carry MapLibre's native code for 64-bit ARM phones
            // (~25 MB instead of ~62 MB per install). For an x86_64 emulator, add
            // "x86_64" here.
            ndk { abiFilters += "arm64-v8a" }
            buildConfigField("boolean", "PERF_LOG", "true")
            // -PpagesUrl=http://127.0.0.1:8099/ -PmimitUrl=...: download from the
            // test server on the PC (DEVELOPMENT.md "Testing failed downloads").
            buildConfigField("String", "TEST_PAGES_URL", "\"${providers.gradleProperty("pagesUrl").getOrElse("")}\"")
            buildConfigField("String", "TEST_MIMIT_URL", "\"${providers.gradleProperty("mimitUrl").getOrElse("")}\"")
            updateCheckForDev()
        }
        release {
            // R8: removes unused code (incl. the debug-only branches behind
            // BuildConfig.DEBUG), shortens names, and drops unused resources.
            // Keep rules: proguard-rules.pro (libraries bring their own).
            isMinifyEnabled = true
            isShrinkResources = true
            // One APK for every real phone: 64-bit and 32-bit ARM (budget phones
            // can run a 32-bit Android). x86/x86_64 (emulators, Chromebooks) would
            // add ~26 MB; reconsider for a Play Store bundle, where each phone
            // downloads only its own ABI.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("boolean", "PERF_LOG", "false")
            buildConfigField("boolean", "UPDATE_CHECK", "$updateCheck")
        }
        // Release-like build for timing measurements (DEVELOPMENT.md "Measuring
        // start-up"): R8 and resource shrinking like release, not debuggable,
        // profileable (src/measure/AndroidManifest.xml). Installed as FuelUp Dev
        // over the debug build (same id and debug key, data kept), so the
        // release app is never touched. Never published.
        create("measure") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            ndk {
                abiFilters.clear()
                abiFilters += "arm64-v8a"
            }
            // PerfLog on: timings in logcat (FuelUpPerf).
            buildConfigField("boolean", "PERF_LOG", "true")
            updateCheckForDev()
        }
    }

    // FuelUp Dev's name and DEV badge for the measure build too.
    sourceSets.getByName("measure").res.directories.add("src/debug/res")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // No x86_64 on purpose: see the ABI filters in buildTypes.
        disable += "ChromeOsAbiSupport"
    }

    androidResources {
        // Only the app's own languages (like res/xml/locales_config.xml): library
        // texts (e.g. Material's) then never appear in a third language, or in
        // a test pseudo-locale, next to the app's English or Italian.
        localeFilters += listOf("en", "it")
    }

    buildFeatures {
        compose = true
        buildConfig = true // the About screen shows BuildConfig.VERSION_NAME
    }
}

// The measure build is for timings only: its unit tests would repeat the
// release ones (CI's `./gradlew test`).
androidComponents {
    beforeVariants(selector().withBuildType("measure")) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // In-app language (also on Android < 13) and the light/dark setting.
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // Window size classes: side panel instead of the bottom sheet on wide screens.
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.maplibre.android)
    // Compile-only: the request log of debug/measure builds (map/MapRequestLog.kt)
    // uses the OkHttp that MapLibre already ships. Keep the version equal to
    // MapLibre's (DEVELOPMENT.md "Measuring start-up").
    compileOnly(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":core"))
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}
