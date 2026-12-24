---
paths:
  - "android/**/fuelup/MainActivity.kt"
  - "android/**/fuelup/ui/{FuelUpApp,BackStack}*.kt"
  - "android/**/fuelup/ui/settings/**"
  - "android/**/fuelup/ui/about/**"
  - "android/**/fuelup/ui/map/MapViewModel*.kt"
  - "android/**/fuelup/data/{AppSettings,SettingsSwitches}*.kt"
  - "android/**/fuelup/data/{MemoryPrefs,ReadOnlyPrefs,SlowFirstSave}.kt"
  - "android/app/src/main/res/values/themes.xml"
  - "android/app/src/main/res/xml/locales_config.xml"
---

# App shell: navigation, settings, start-up

- **Navigation:** Navigation 3 (`androidx.navigation3`). The back stack is a
  saved list of `@Serializable` screens (`MapRoute`, `SettingsRoute`,
  `AboutRoute`, `TutorialRoute`) in `ui/FuelUpApp.kt`; system Back pops it. The
  map's ViewModel, camera and selected station live above the navigation, so
  they survive other screens. The station sheet is part of the map screen and
  gets Back first.
- **Map kept alive:** `MapScreen` is composed outside `NavDisplay`, underneath
  it; the `MapRoute` entry is an empty placeholder and other screens are drawn
  over the map, so Back never rebuilds the MapView (was ~1.3 s of style + data
  reload). While covered (`covered` = back-stack top isn't the map) the map's
  Back handler is off and its semantics are cleared (TalkBack). The MapView is
  **not** paused while covered: MapLibre draws only on change (CPU ~0% behind
  Settings), and pausing it flashed dark on Back after the app had been in the
  background (seen in a screen recording).
- **Settings:** gear button top right → Settings → About, and "Rivedi il
  tutorial" (#25). Theme: switch "follow system theme" + "dark theme" (enabled
  only when the first is off); map style: "automatic map style" + "dark map",
  same pattern. Turning an automatic switch off keeps what is on screen (no
  flip). Language: dropdown (system / Italiano / English).
- **Saved settings:** theme and map style saved in SharedPreferences
  (`AppSettingsStore`, same file as the fuel choice); the saved theme is applied
  before the first frame, and `SettingsViewModel` reads the settings when it is
  created (not in a coroutine), so the map's first style is the saved one
  (issue #9). Choices are saved one at a time, in order
  (`limitedParallelism(1)`).
- **AppCompat:** `MainActivity` is an `AppCompatActivity` with an AppCompat
  DayNight window theme, so `AppCompatDelegate` can switch the app language
  (`setApplicationLocales`, stored by AppCompat's
  `AppLocalesMetadataHolderService` on Android < 13 and by the system on 13+, in
  sync with the system per-app picker) and light/dark (`setDefaultNightMode`).
  Compose and Material 3 are unaffected. The in-app language setting works on
  every Android version; on 13+ it is the same setting as the system's.
- Settings/About content is capped at 600 dp, centred
  (`Modifier.readableWidth()`). They keep their top bar, with Back.
- **`MapViewModel`** takes its stores, dispatcher and scope in the constructor
  (built by `MapViewModel.Factory`), so `MapViewModelTest` tests the ViewModel
  itself on the JVM.
- **Start-up order** (issue #10): one background block in `MapViewModel.init`
  was tried and left out: stations ~0.2 s sooner, but the first frame 58 ms
  later, and still 22.5 ms later at background thread priority (limit: 20 ms).
  Don't redo it as is. Numbers: DEVELOPMENT.md "Measuring start-up"; ideas left:
  #14.
