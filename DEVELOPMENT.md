# Development guide

How the project is organised and how to build, run and publish it. For what the
app is, see the [README](README.md).

```
android/    Android app (Kotlin, Jetpack Compose, MapLibre), plus the data
            pipeline: android/core (cleaning, shared by the app) and
            android/cli (the command line that builds the published data)
pipeline/   Python freshness alarm (is the published data up to date?), and
            the documentation of the cleaning rules and the JSON format
.github/    GitHub Actions: CI on code changes, the workflow that publishes
            the data to GitHub Pages (with the freshness alarm), releases
```

## Data pipeline

The cleaning code is Kotlin in `android/core` (plain JVM, no Android), used by
the app (which downloads MIMIT directly) and by the `fuel-data` command line in
`android/cli`, which builds what GitHub Pages publishes. Until 22 Oct 2026 this
was a Python pipeline; the Kotlin port gave identical output on 182 days of
MIMIT's archive. Run from `android/`:

```sh
./gradlew :core:test :cli:installDist          # tests, then build the CLI
cli/build/install/fuel-data/bin/fuel-data      # download MIMIT data, write out/stations.json + out/meta.json

# rebuild from files already downloaded (no network)
cli/build/install/fuel-data/bin/fuel-data --prices data/prezzo_alle_8.csv \
                                          --stations data/anagrafica_impianti_attivi.csv
# options: --data-dir DIR (downloads, default data/), --out DIR (default out/)
```

MIMIT answered only Italian IP addresses from 16 Oct to 3 Dec 2026 (issue
#4); since then GitHub's runners reach it again, with occasional timeouts. The
download works from home either way. Exit code 1 (and nothing written) when a
download fails or the data looks broken.

`data/` and `out/` are whatever you last downloaded and built: before
analysing the data, rebuild it or use the published file
(https://filbeq.github.io/FuelUp/stations.json). An old `out/` misses later
pipeline fixes (it once still held the stations dropped for misplaced
coordinates). Cleaning rules, safety checks and the JSON
format are documented in [pipeline/README.md](pipeline/README.md).

## Continuous integration

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on pushes to `main`
and on pull requests **that change code**: anything under `android/` or
`pipeline/`, or `ci.yml` itself, except `.md` files. Docs-only commits and
changes to the other workflows start nothing (those workflows have manual dry
runs instead). "Run workflow" in the Actions tab runs it by hand. A newer push
cancels the older run; Gradle's cache is kept between runs.

| Job | Checks |
|---|---|
| Freshness alarm tests | `python -m unittest` in `pipeline/` |
| App, core and CLI tests, lint | `./gradlew test lint assembleRelease` in `android/` (JDK 21; the Gradle wrapper is validated; the release APK is built unsigned, to catch R8 problems early) |

**Pipeline/app contract:** `BuildTest.outputMatchesTheAppFixture` in
`android/core` builds the published files from the core's test CSVs and
compares them, byte for byte, with the app's test fixture
(`app/src/test/resources/fixtures/*.json`), which the app's tests parse. When it
fails, the published format changed: if that was intended, run
`./gradlew :core:test -PupdateAppFixture` (rewrites the fixture), then
`./gradlew test` to see whether the app still reads it, and commit both.

Run the same checks locally before pushing:

```sh
(cd pipeline && python3 -m unittest)
(cd android && ./gradlew test lint assembleRelease)
```

### Code coverage

[Kover](https://github.com/Kotlin/kotlinx-kover) measures which lines and
branches the unit tests run. There are no thresholds: it only reports.

```sh
cd android
./gradlew -Pcoverage coverage      # runs the tests, writes all the reports
python3 tools/coverage-summary.py  # optional: per-module and per-package table
```

| Report | HTML | XML |
|---|---|---|
| Merged (both below) | `android/build/reports/kover/htmlUnit/index.html` | `android/build/reports/kover/reportUnit.xml` |
| `:core`, its own tests | `android/core/build/reports/kover/html/index.html` | `android/core/build/reports/kover/report.xml` |
| `:app`, debug unit tests | `android/app/build/reports/kover/htmlDebug/index.html` | `android/app/build/reports/kover/reportDebug.xml` |

`:cli` is left out (a thin wrapper without tests), and so are generated classes
and the debug-only logging (list in `android/build.gradle.kts`). UI code is
counted, and there are no UI tests, so `:app`'s total is low by nature: read
the per-package numbers.

Kover is applied only with `-Pcoverage`: normal tests, CI and release builds
don't load it.

On GitHub, [`coverage.yml`](.github/workflows/coverage.yml) does the same on
release tags (`v*`), not on ordinary pushes. To start it by hand: Actions tab →
**Coverage** → **Run workflow**, or

```sh
gh workflow run coverage.yml
```

The run's summary shows the table (lines % and branches %, with covered/total);
the HTML and XML reports are its `coverage-reports` artifact, kept 14 days. The
job has `continue-on-error`, so if it breaks the run stays green.

## Data publishing (GitHub Pages)

The workflow [`.github/workflows/publish-data.yml`](.github/workflows/publish-data.yml)
builds the data with the CLI and deploys it to GitHub Pages. The data is never
committed to the repository. Jobs:

1. **check** (~20 s): compares MIMIT's extraction date with the published
   `dataDate` and decides whether to build.
2. **build**: `./gradlew :core:test :cli:installDist`, then the CLI. If the
   tests or the CLI fail, nothing is deployed and the previous data stays
   online.
3. **deploy** to Pages.
4. **alarm**: the freshness check (see below).
5. **resumed**: after a gap, a comment on issue #4 (see below).

**Schedule:** 07:10, 08:40, 10:10 and 13:10 UTC. MIMIT publishes around 08:45
Italian time (its file was dated 07:45 UTC every day from 3 to 20 Dec 2026). GitHub starts scheduled runs late: about 5 hours in October 2026, when it
also dropped about half of them; 5 to 21 hours on 6–20 Dec 2026, when it
dropped none. So there are four tries; once one has published, the others stop
after `check`. With December's delays the copy of day D went online 5.4 to 20
hours after MIMIT's file: from about 14:10 Italian time on D+1 at best, to
about 04:30 on D+2. 13:10 UTC is after the alarm's 14:00 Italian
deadline in summer and winter time.

| Situation | What the scheduled runs do |
|---|---|
| New MIMIT data | the first run builds and deploys; the later ones skip |
| MIMIT unreachable (it blocked GitHub from 16 Oct to 3 Dec 2026; occasional timeouts since) | every run: no build, green, with a warning "MIMIT blocks GitHub" in the run summary. Phones in Italy download from MIMIT directly; the Pages copy is the fallback for the others |
| MIMIT reachable, but builds keep failing for over a day (published data older than the day before yesterday) | **backoff**: only the first run that starts each day builds (it reads today's earlier runs with `gh run list`), so one failure email a day |
| Publishing works again after such a gap | the `resumed` job comments on issue #4, so the owner gets a notification |

A manual run (Actions tab → **Publish fuel data** → **Run workflow**, branch
`main`) always builds, e.g. to republish a fix for the same date. Its
`dry_run_published_date` input publishes nothing and only runs the alarm with
a fake published date. When a real run is green, check:

| File | URL |
|---|---|
| Station data | https://filbeq.github.io/FuelUp/stations.json |
| Metadata (data date, counts, checksum) | https://filbeq.github.io/FuelUp/meta.json |

```sh
curl -s https://filbeq.github.io/FuelUp/meta.json   # dataDate = date the prices refer to
```

**One-time setup:** repository Settings → Pages → Build and deployment →
Source: "GitHub Actions".

GitHub disables scheduled workflows in public repositories after 60 days without
commits; re-enable it from the Actions tab if that happens.

### Freshness alarm

The publish workflow's last job, `alarm`, **fails** when MIMIT can be reached
and:

- MIMIT has had newer prices for more than 3 hours and they are not published, or
- by 14:00 Italian time the published data doesn't hold yesterday's prices (this
  also catches MIMIT itself not publishing).

It doesn't run after a successful deploy (the data is new by construction, and
Pages can serve the old `meta.json` for a few minutes) or in a run the backoff
stopped. MIMIT unreachable is never a failure: from GitHub nothing can be
checked then, and phones in Italy don't depend on the Pages copy. The owner's
own phone ("Aggiornamento in ritardo") and a CLI run from home are the
canaries for a MIMIT format change.

**What emails the owner** (GitHub emails about failed runs: Settings →
Notifications → Actions; scheduled runs notify whoever last changed the cron
lines):

| Event | Emails |
|---|---|
| Build, CLI or deploy fails while MIMIT is reachable | one per run on the first day (≤ 4), then one a day (backoff) |
| Alarm fails (see above) | in the same run, so the same email |
| MIMIT unreachable from GitHub | none (green runs with a warning) |
| Publishing works again after a gap | a notification for the comment on issue #4 |
| CI fails on a code push or PR | one per failing run, to the pusher |
| Release workflow fails | one per tag |
| GitHub drops every scheduled run of a day | none: nothing ran, so nothing failed (known gap) |

The README badge shows the last scheduled publish run, so red means "something
we publish is broken", not "phones lack prices".

Rules and tests: `pipeline/fuel_pipeline/freshness.py`,
`pipeline/tests/test_freshness.py`. To try it: a manual publish run with an old
date (e.g. `2026-09-30`) as `dry_run_published_date` (if MIMIT doesn't
answer GitHub, it ends green with the warning). Or locally, from `pipeline/` (MIMIT
answers from Italy):

```sh
python3 -m fuel_pipeline.freshness needs-publish                       # what the check job decides
python3 -m fuel_pipeline.freshness check                               # real check
python3 -m fuel_pipeline.freshness check --published-date 2026-09-30   # dry run
```

## Android app

### Toolchain

| Item | Version |
|---|---|
| Gradle (wrapper, checksum-pinned) | 9.8.0 |
| Android Gradle Plugin (Kotlin built in) | 9.4.1 |
| Kotlin / Compose compiler plugin | 2.4.20 |
| Compose BOM (Material 3) | 2026.09.00 |
| MapLibre Native for Android | 13.6.1 |
| SDK levels | min 26, target 36, compile 37 |

Versions live in `android/gradle/libs.versions.toml`. Requirements: Android
Studio (or JDK 17+ and the Android SDK with platform 37 for command-line builds).

### Open in Android Studio

File → Open → select the **`android/`** folder (not the repository root) →
Trust project → wait for the Gradle sync to finish.

### Build from the command line

```sh
cd android
./gradlew assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew lint                 # also checks that every string is translated
./gradlew installDebug         # install on the connected phone (as "FuelUp Dev")
./gradlew assembleRelease      # minified release APK, see "Releases"
./gradlew assembleMeasure      # release-like "FuelUp Dev" for timings, see "Measuring start-up"
```

No API keys are needed: the map uses OpenFreeMap tiles.

### Run on a phone

1. On the phone: Settings → About phone → tap **Build number** (on Xiaomi:
   **MIUI version**) seven times to unlock Developer options.
2. Developer options → enable **USB debugging**. On Xiaomi also enable
   **Install via USB** (MIUI may ask you to sign in to a Mi account).
3. Connect the phone with a USB cable and tap **Allow** on the "Allow USB
   debugging?" prompt (tick "Always allow from this computer").
4. Check it is visible: `adb devices` should list it as `device`.
5. Android Studio ▶ Run with the phone selected, or `./gradlew installDebug`.

Debug builds install as a separate app, **FuelUp Dev** (id
`io.github.filbeq.fuelup.debug`, "DEV" badge on the icon), next to the release
app (`io.github.filbeq.fuelup`). Each has its own data, settings and
favourites; `adb` commands for testing (`run-as`, `am start`, `pm`) use the
`.debug` id.

If `adb devices` shows nothing although the cable is connected: unlock the
phone, look for the "Allow USB debugging?" prompt, or turn USB debugging off
and on again.

**Testing languages:** in the app, gear button → Settings → Language (works on
every Android version). On Android 13+ the same choice also appears in the
system's Settings → Apps → FuelUp → Language.

### Testing on the phone

How to drive the owner's phone from adb. The safety rules (which app, snapshot
and restore, Wi-Fi only, screenshots) are in CLAUDE.md "Phone and tests".

- **What to snapshot, restore and diff:** `shared_prefs/settings.xml`,
  the AppCompat language record in `files/`, system `accelerometer_rotation`,
  `user_rotation`, `font_scale` (and radios if airplane mode is used).
- Landscape on the phone: `uiautomator` bounds can be clipped/offset near the
  edges (credits, gear); check against a screenshot before tapping there. MIUI
  resets `user_rotation` to 0 when the (portrait-only) launcher comes to front.
- Drive the phone by element text (`uiautomator dump`, tap the node's bounds
  centre), not fixed coordinates: layouts move (sheets, panels). A reinstall
  closes the app.
- Mobile data: `settings get global mobile_data` reads 0 even when it is on
  (dual SIM). Read `mUserMobileDataState` in `dumpsys telephony.registry`. To
  go offline: `svc data disable` + `svc wifi disable`, check that a ping
  fails before starting the app, restore Wi-Fi first.
- App settings live in `shared_prefs/settings.xml`; edit them for tests with
  `adb shell "run-as io.github.filbeq.fuelup.debug sed -i '…' shared_prefs/settings.xml"`
  (quote the whole command, or the device shell treats `<` as a redirect).

### Code map

| Path (under `android/app/src/main/`) | What it does |
|---|---|
| `java/…/MainActivity.kt` | Entry point: initialises MapLibre, sets the theme |
| `java/…/ui/FuelUpApp.kt` | Screens and back stack (Navigation 3: settings, About, the replayed tutorial drawn over the map, which stays alive underneath); keeps the camera and the selected station |
| `java/…/ui/settings/SettingsScreen.kt` | Theme, map style and language choices, "Update data now" with the data source; links to the tutorial and About |
| `java/…/ui/settings/SettingsViewModel.kt` | Saves theme/map style; applies theme and language through AppCompat |
| `java/…/data/AppSettings.kt` | Theme and map-style settings and their SharedPreferences store |
| `java/…/data/Tutorial.kt` | When the first-run tutorial shows (not yet / started / seen) and its store |
| `java/…/ui/map/MapScreen.kt` | Full-screen map, station sheet (non-modal) or side panel on wide windows, credits that follow them, status bar icons |
| `java/…/ui/map/MapSheet.kt` | Our bottom sheet over the map: drag, scrolling content, handle ("Sheet behaviour") |
| `java/…/ui/map/SheetSettle.kt` | Where the sheet goes when let go: rules and thresholds, plain Kotlin |
| `java/…/ui/map/CompassButton.kt` | Compass button above the my-location button (only while the map is rotated or tilted) |
| `java/…/ui/map/MapTopControls.kt` | Search bar, settings button, date pill and fuel button over the top of the map (one row or two) |
| `java/…/ui/map/MapSearch.kt` | The search bar and its results (full screen, or dropping down on wide windows) |
| `java/…/data/StationSearch.kt` | Offline search over stations and municipalities: matching and ranking |
| `java/…/data/Favorites.kt` | Favourite stations: list operations, re-registered stations, their SharedPreferences store |
| `java/…/ui/map/FavoritesList.kt` | The favourites in the empty search |
| `java/…/data/PlaceNames.kt` | Municipality names in Italian title case ("Reggio nell'Emilia") |
| `java/…/ui/map/SidePanel.kt` | The side panel (station details, "near me" list) on wide windows |
| `java/…/ui/WindowSize.kt` | Wide-window test (Material window size classes) and the 600 dp content width for Settings/About |
| `java/…/map/MapLibreMap.kt` | MapLibre `MapView` inside Compose (all MapLibre glue) |
| `java/…/ui/map/MapOverlays.kt` | Where the credits, the my-location button and the compass are over the map, to draw them and to keep the near-me circle clear of them |
| `java/…/map/CircleFrame.kt` | Screen maths: the largest place for the near-me circle in the free map, clear of the corner buttons |
| `java/…/map/KeepInView.kt` | Screen maths: is a point in the free part of the map, how far to pan it in |
| `java/…/map/MapProvider.kt` | Map style URLs, their background colours (shown while the map loads) and credits: change `CurrentMapProvider` to switch provider |
| `java/…/ui/map/MapViewModel.kt` | Loads the cache, then refreshes in the background |
| `java/…/ui/map/DataStatusCard.kt` | The date pill: data date, "Loading…" at start-up, offline / error / update messages over saved prices |
| `java/…/ui/tutorial/TutorialScreen.kt` | The tutorial (first run, and replayed from Settings): six pages drawn with the app's own components; only the fuel panel (page 2) works |
| `java/…/ui/tutorial/DrawnMap.kt` | The invented town drawn under the tutorial's components, in the map style's colours |
| `java/…/ui/tutorial/TutorialExamples.kt` | Example prices and the example station for the tutorial, per fuel |
| `java/…/ui/tutorial/TutorialViewModel.kt` | Whether the app opens on the tutorial; started / seen |
| `java/…/data/AppUpdate.kt` | Newer versions of the app: version comparison, which GitHub release counts, the once-a-day rule, what is saved |
| `java/…/ui/update/UpdateViewModel.kt` | Runs that check and remembers which version had its notice |
| `java/…/ui/update/UpdateNotice.kt` | The "New version available" dialog, when it may show, opening the release page |
| `java/…/ui/map/FirstRunCard.kt` | The first download (no prices on the phone): percentage and bar, "Preparing prices…", error + Retry |
| `java/…/data/DownloadProgress.kt` | One whole percentage over one or two files being downloaded |
| `java/…/data/DataDateLabel.kt` | How the data date reads ("yesterday", or weekday and date) and when it counts as late |
| `java/…/ui/map/DataDateText.kt` | That wording in the app language (date pill, Settings) and the clock that updates it |
| `java/…/data/StationData.kt` | Kotlin mirror of the published JSON (schema v1) + parser |
| `java/…/data/StationRepository.kt` | Picks the source (published copy or MIMIT), downloads, cleans MIMIT's files with `:core`, validates, file cache |
| `java/…/data/RefreshPolicy.kt` | When to contact a server |
| `java/…/data/DataSource.kt` | The two sources: the published copy (GitHub Pages) and MIMIT's two files; `DataOrigin` |
| `java/…/data/RemoteFetcher.kt` | HTTP downloads (`HttpURLConnection`, gzip, timeouts, `Range` for MIMIT's date line, file sizes for the progress) |
| `java/…/map/StationLayers.kt` | Stations as clustered markers (count in the circle, "from" price pill), selection ring, tap handling (cluster or pill → zoom in, station → select) |
| `java/…/map/LabelLanguage.kt` | Map place names in the app language |
| `java/…/map/StationIcons.kt` | Marker icons per price class (colour + shape), also used by the legend |
| `java/…/data/FuelChoice.kt` | Chosen fuel/mode, its price per station, saved choice |
| `java/…/data/PriceRanking.kt` | Price comparison with nearby stations (constants in one place) |
| `java/…/ui/map/FuelSelector.kt` | Fuel selector button over the map and its bottom sheet (fuel, Self/Servito, legend) |
| `java/…/ui/station/StationDetails.kt` | Station + prices per fuel, from the cached data (pure Kotlin) |
| `java/…/ui/station/PriceFormat.kt` | Price numbers and "days since reported" |
| `java/…/ui/station/StationSheet.kt` | Station sheet content and the Navigate (`geo:`) intent |
| `java/…/data/UserLocation.kt` | One position on request (LocationManager, no Google services) |
| `java/…/data/Geo.kt` | Distances and circles as the crow flies |
| `java/…/data/Nearby.kt` | "Near me" list: stations within a radius, sorted; saved radius/sort |
| `java/…/ui/map/AutoCamera.kt` | Whether the app may still move the map, or the user has moved it since |
| `java/…/ui/map/NearMeViewModel.kt` | "Near me" state: permission answers, position, radius/sort |
| `java/…/ui/map/NearMePanel.kt` | Sheet messages while locating, or why there is no position |
| `java/…/ui/map/NearbyList.kt` | The "near me" list in the sheet, also used for the area list |
| `java/…/data/MapArea.kt` | The part of the map the area list covers; its size limit |
| `java/…/ui/map/SearchAreaButton.kt` | "Search this area" over the map |
| `java/…/map/UserLocationLayers.kt` | Accuracy disc and search circle on the map |
| `java/…/PerfLog.kt` | Timings in logcat (`FuelUpPerf`) and Perfetto sections; debug and measure builds only |
| `java/…/map/StartupProbe.kt` | Start-up milestones of the map ("stations drawn", basemap complete, idle); debug/measure only |
| `java/…/map/MapRequestLog.kt` | Logs MapLibre's network requests (style, tiles); debug/measure only |
| `java/…/ui/about/AboutScreen.kt` | Data source, notices, map credits |
| `java/…/ui/theme/` | Fixed FuelUp light/dark palette |
| `res/values/strings.xml`, `res/values-it/strings.xml` | English and Italian text |
| `res/xml/locales_config.xml` | Languages offered in Android 13+ settings |
| `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | What Android backs up: only the favourites |

The data pipeline, outside the app module (both plain Kotlin/JVM, no Android):

| Path (under `android/`) | What it does |
|---|---|
| `core/src/main/kotlin/…/core/MimitFile.kt` | Reads MIMIT's files: header date, pipe-separated rows, format errors |
| `core/…/Stations.kt`, `core/…/Prices.kt` | Parse and clean the two files (quirks, drops, bounds) |
| `core/…/Fuels.kt` | Fuel names → enum, unit, standard/special |
| `core/…/Build.kt` | Join, misplaced-coordinate check, safety checks, JSON output |
| `core/…/DropReport.kt` | What was dropped, by reason, with sample ids |
| `core/src/test/` | Unit tests on fixture CSVs with the real quirks; the golden test against the app's fixture |
| `cli/src/main/kotlin/…/cli/Main.kt` | `fuel-data`: download (3 attempts), clean, write `out/`; run by the publish workflow |

### Station data: download, cache, refresh

On start the app shows the cached data at once, then decides whether to
contact a server (`data/RefreshPolicy.kt`, `data/StationRepository.kt`). There
are two sources: **MIMIT's two CSV files** (7.5 MB, not compressed), cleaned on
the phone by `android/core`, and **FuelUp's published copy** on GitHub Pages
(1.5 MB compressed), built from the same files by the same code. MIMIT
answered only Italian IP addresses from 16 Oct to 3 Dec 2026 (issue #4); the
published copy is the fallback whenever it doesn't answer. It was stale while MIMIT also blocked
GitHub (16 Oct to 3 Dec 2026); since then it follows MIMIT with the publish
workflow's delays (see "Data publishing"). So a phone in Italy that first opens the
app on a day before the copy is deployed downloads from MIMIT and needs nothing
more that day: Settings then says "scaricati dal Ministero (MIMIT)", as
expected.

1. The cache already holds **yesterday's** data → no network at all: MIMIT
   publishes day D's prices on the morning of D+1, so nothing newer exists.
   Otherwise a server is asked at most **once an hour** (Retry ignores this
   limit); no cache → always.
2. **Published copy first:** fetch its `meta.json` (≈400 bytes). If it holds
   the newest possible date, download it (if date or checksum differ from the
   cache) and stop there.
3. **Else MIMIT:** read only the first line of the prices file
   (`Range: bytes=0-63`, `Estrazione del YYYY-MM-DD`, 0.3–0.4 s). If MIMIT's
   date is newer than both the cache and the published copy, download both
   files at the same time (issue #19: ~2 s sooner; if one fails, the other is
   stopped), clean them (same safety checks as the publish workflow: a
   suspicious file is refused), and write `stations.json` + `meta.json` as
   if downloaded.
   Same date on both sides → the copy, it's smaller.
4. **If one fails, the other** (issue #18), when it is newer than the cache:
   the copy if MIMIT gave no answer (as from abroad) or its files failed the
   checks; MIMIT if the copy couldn't be downloaded or failed its checks, at
   step 2 as well as at step 3. Each source is downloaded at most once per
   refresh. GitHub's CDN did serve an empty `stations.json` with HTTP 200 (14 Dec
   2026, from one location only, a day after the deploy).
5. A copy older than the cache is never downloaded. Every download is checked (size, SHA-256, schema version, date) and parsed
   before it replaces the cache (`files/data/` in the app's private storage),
   so a bad download never breaks what the app has. A `schemaVersion` the app
   doesn't know → keep the cache and ask the user to update the app.

The cache also records where it came from (`origin`, missing = published
copy) and when a server last answered (`last_meta_check`). Settings → Data
shows the source ("Fonte: scaricati dal Ministero (MIMIT)" / "Fonte: copia
pubblicata da FuelUp"). About explains both sources. It adds the note "The
Ministry only answers connections from Italy…" only when a block is plausible
and the sentence is true (issue #15): in the last refresh that contacted a
server, MIMIT gave no answer while the published copy's site did (also with an
HTTP error or a bad file), the outcome isn't "offline", and the prices on
screen are the copy's. A refresh that doesn't need MIMIT clears it; one that
makes no request keeps it. From Italy, a MIMIT outage looks the same as a
block. When nothing could be downloaded, the outcome is "offline" if neither
source answered or the connection broke off during a download, "failed" if a
server's answer was the problem (HTTP error, empty or wrong file), and "up to
date" only if no newer prices were seen.

**Users abroad.** Foreign tourists in Italy on their home SIM (roaming usually
exits through the home country), VPN users and Italians on foreign Wi-Fi reached
only the published copy during the block (GitHub's runners, outside Italy, reach
MIMIT again since 3 Dec 2026; not checked from a phone abroad). Italians roaming in the EU usually exit through
Italy. When the copy is late (all through MIMIT's block of GitHub, 16 Oct to
3 Dec 2026; by GitHub's scheduling delays since), they see the copy's date with
the neutral "Update delayed" line, plus the note in Settings. The app never
uploads anything from phones to fill the gap.

**An Italian host, if ever needed:** a small Italian VPS would run a scheduled
script (cron) that executes the CLI and publishes the result; how it
publishes, and with which narrowly scoped credential, is decided then. It
never becomes a self-hosted GitHub runner: the repository is public, and
GitHub advises against self-hosted runners for public repositories (any pull
request could run code on the machine).

**Data date label** (`data/DataDateLabel.kt`, the date pill). In Italian time:
"Prezzi di ieri" / "Yesterday's prices" when the data is yesterday's (the newest
MIMIT publishes), else the short weekday and date ("Prezzi di mar 06/10" /
"Prices of Tue, Oct 6"). No time: it is always 08:00, which About explains.
Short weekday so that in portrait the pill's texts stay on one line
beside the widest fuel button on a ~393 dp phone at 100% font (checked on the
phone with a Wednesday). "Update data now" in Settings uses the same
words ("Già aggiornato (prezzi di ieri)", `ui/map/DataDateText.kt`). Between midnight and the morning publication the day
before yesterday is still the newest, so it gets no warning. Only data older
than what should exist by now adds a neutral second line, "Nuovi prezzi in
ritardo" / "Update delayed": yesterday's prices from 14:00 Italian time (the
staleness alarm's deadline, `pipeline/fuel_pipeline/freshness.py`), the day
before's until then. The pill re-reads the clock at midnight, at 14:00 and when
the app comes back to the front. Unit tests cover midnight, the deadline and
both clock changes. About says that MIMIT publishes each morning the prices in
force at 08:00 on the previous day. To see the other states on a phone, shift
`Instant.now()` in `DataStatusCard.kt` for a test build (don't commit it).

**The pill wraps beside the fuel button** (issue #13, `MapTopControls`). In
portrait a long pill text takes more lines inside the pill; the button doesn't
move when the text changes. The button goes under the pill only when the room
left beside it is under a minimum: **6.8 × the pill's title size + 40 dp**
(margins and padding), 135 dp at 100% font and 168 dp at 130%. So its place
depends on the screen width, the font scale and the chosen fuel, never on the
text.

- The minimum is the longest word that can't be broken, "Caricamento…": 6.5
  title sizes in the Redmi's Roboto, 6.6 in Android 16's. It is counted in
  text sizes because `sp` values don't scale alike: at 130% Compose draws 14 sp
  as 18.8 dp (non-linear scaling, on Android 11 too). At 6.5 the Redmi at 130%
  would keep "· Servito" beside, but the word would break with a wider Roboto.
- The minimum doesn't count the spinner. The date and spinner are in a
  `FlowRow`, so the spinner goes under a date that leaves it no room (in a `Row`
  it would get no width). A wrapped date takes the whole width, so the spinner
  then has a line of its own.
- The first-run card has its own rule (below).

Width of the fuel button with its margins, measured on the Redmi (1080 px,
density 2.75, 22 Dec 2026), in px (Italian / English):

| Font | Petrol served | Diesel served | Petrol self | Diesel self | Methane | LPG | LNG |
|---|---|---|---|---|---|---|---|
| 100% | 534 / 495 | 529 / 499 | 479 / 444 | 474 / 448 | 376 / 395 | 316 / 316 | 319 / 319 |
| 130% | 632 / 583 | 623 / 586 | 560 / 514 | 551 / 517 | 421 / 447 | 342 / 342 | 345 / 345 |

The pill's text has the screen width less the button and 110 px (40 dp). At
100% on the Redmi that is at least 436 px (Italian) or 471 px (English), 370 /
405 px next to the spinner. The texts at 100% font:

| State | Text | Width |
|---|---|---|
| Start-up, reading the cache (`ReadingCache`) | "Caricamento…" / "Loading…" | 256 / 170, spinner row |
| Data shown, offline | "Offline: prezzi salvati" / "Offline: saved prices" | 377 / 366 |
| Data shown, check failed | "Verifica non riuscita" / "Update check failed" (Settings → Data says it in full) | 364 / 355 |
| Newer app needed | "Aggiorna l'app" / "Update the app" | 259 / 274 |
| Late | "Nuovi prezzi in ritardo" / "Update delayed" | 398 / 276 |
| Longest date | "Prezzi di dom 01/01" / "Prices of Mon, May 10" | 350 / 394, also with the refresh spinner |

Those widths were computed with the phone's Roboto (`/system/fonts`) and the
Material 3 type styles, calibrated on screen. A new or reworded pill text needs
its longest word checked against the minimum.

**What wraps.** "Date" is the long form, "Prezzi di dom 20/12" / "Prices of
Mon, May 30"; "late" is the second line. Cells not named stay on one line;
wrapped texts take two lines. 360 and 393 dp are screen widths.

| Screen, font, fuel | Italiano | English |
|---|---|---|
| 393, 100%, any | nothing | nothing |
| 360, 100%, served | date, late, offline, check failed | date; Diesel also "Yesterday's prices" + spinner |
| 360, 100%, self | date + spinner | date + spinner |
| 393, 130%, served | **button under**, nothing | "Yesterday's prices", date, offline, check failed |
| 393, 130%, self | date, late, offline, check failed | date, offline, check failed; "Yesterday's prices" + spinner |
| 360, 130%, served | **button under**, nothing | **button under**, nothing |
| 360, 130%, self | **button under**, nothing | "Yesterday's prices", date, offline, check failed |
| 360, 130%, Methane | date, late, offline, check failed | date, offline, check failed; "Yesterday's prices" + spinner |
| 360, 130%, LPG / LNG | date + spinner | date + spinner |
| 393, 130%, Methane | nothing | date (2 px short: may fit) |
| 393, 130%, LPG / LNG | nothing | nothing |

"+ spinner" means the date fits but the spinner goes under it. The pill is
tallest while refreshing late data: date (2 lines), spinner, "late" (2 lines).
At 360 dp that is about 116 dp at 100% with a served fuel (96 dp without the
spinner), and about 145 dp at 130% with Methane (124 dp without).

The top controls' height is the camera's top inset. The map doesn't move when
the pill grows: framings read the height when they are asked for. The one
exception is the few seconds after a rotation or theme change, while the
selected station is being kept in view (see "Wide screens").

Checked on 22 Dec 2026 with the test server:
- Emulator at 360 × 640 dp (API 36). Italian "Benzina · Servito" at 100%:
  yesterday, long date, spinner, late, late + spinner, offline, check failed,
  update required. Then 130% (both petrol modes under, Metano beside), English
  dark at 100% and 130%, and the wide layout at 640 × 360 and 1280 × 800.
  Screenshots before and after a pill change: identical below the controls.
- Redmi (393 dp): at 100% the search bar, pill and fuel button are
  pixel-identical to the build before; at 130% "Benzina · Servito" (late, with
  spinner, yesterday, a start-up recording with "Caricamento…"), "Gasolio ·
  Servito" and "Benzina · Self".

In the table, these were seen on screen: 360 dp at 100% Italian served (all
four texts) and English served dates; 360 dp at 130% the buttons under, the
Methane date and "late", English self dates; 393 dp Italian at 130% served,
and self date and "late". The other cells are computed from the measured
widths, among them all of 393 dp English at 130%.

**First-run progress** (issue #19, `ui/map/FirstRunCard.kt`). When there are
no prices on the phone (first start, or a cache that can't be read) and the
start-up has read the cache, a card takes the date pill's place:

| State | Italiano | English |
|---|---|---|
| Downloading (+ bar) | "Download prezzi… 42%" | "Downloading prices… 42%" |
| Size unknown (indeterminate bar) | "Download prezzi…" | "Downloading prices…" |
| Files in: checks, cleaning, reading, ranking, map data | "Preparazione prezzi…" | "Preparing prices…" |
| No answer (+ Retry) | "Nessuna connessione" | "No connection" |
| Failed (+ Retry) | "Download non riuscito" | "Download failed" |
| Newer app needed | "Aggiorna l'app" | "Update the app" |

- The percentage is one number for the whole download: MIMIT's two files
  together (their `Content-Length`, sent by MIMIT), or the copy's
  `stations.json` against `meta.json`'s `bytes` (counted after gzip is undone:
  Android drops the `Content-Length` of a compressed answer). Whole percents,
  never going back; shown once both sizes are known (a fast file may already be
  done by then, so it doesn't always start at 0 %). A fallback to the other
  source (rule 4) starts again from 0 %: rare, and honest. "Preparing" lasts
  from the last byte until the map has the stations (MIMIT path: ~3.5–4 s of
  cleaning, parsing, ranking and map data on the Redmi, see "Performance").
- The ViewModel keeps the progress only while no prices are on screen: a
  background refresh over saved prices doesn't recompose the map screen at
  every percent.
- Errors are in `colorScheme.error` (the accepted exception: no prices on
  screen), Retry under the text, on the right: beside it, the text wrapped
  mid-word at 130% font. The normal start-up keeps the "Caricamento…" pill, so
  the card never flashes when there is a cache (checked with a screen recording).
- Layout (`MapTopControls`): portrait, the card fills the row beside the fuel
  button; with less than 180 dp left (its margins included) the fuel button
  goes under it, on the right. Wide: in the pill's place, centred between gear
  and fuel button, at most 480 dp. The fuel button stays usable: a fuel picked
  during the download is the one ranked when the prices arrive, also if it is
  picked while they are being ranked (issue #31): `MapUiState.prices` holds the
  prices together with the fuel they are for (`rankedChoice`), which lists,
  station details and search show; only the fuel button follows the tap at once. `topControlsPx`
  includes the card, so camera fits keep clear of it.
- TalkBack: the text line is a polite live region and stays one node in every
  state, so a phase change is announced; the percent text is hidden from it
  (the bar's own progress semantics carry the number), so not every percent is.
  Not yet heard with TalkBack on a phone.
- Checked on the Redmi (21 Dec 2026, test server with `rate=300`): MIMIT and
  copy paths, failure → Retry, no connection → Retry, fuel button during the
  download, 130% font (at 100% the card is ~200 dp beside "Benzina · Self";
  at 130% 181 dp, so "Download prezzi…" wraps beside the button), dark,
  landscape, English.

**Update data now** (Settings → Data) skips rule 1: it always asks, then
follows rules 2–5, and shows the outcome (updated / already up to date /
offline / error) and when a server was last checked.

Timeouts: 10 s to connect, 30 s per read; a timeout counts as no answer.

**Known limitation:** because of rule 2, a dataset **republished for the same
date** (for example after fixing a pipeline bug) does not reach phones that
already have that date by themselves. They get the fix with the next day's
data, or at once with **Update data now** in Settings. Publishing a fix under a
new date is not possible (the date is the price date).

**Test fixture:** the app's unit tests parse files built by `android/core`
itself. After changing the JSON format, run
`./gradlew :core:test -PupdateAppFixture` and commit the result (CI and the
publish workflow fail until you do; see *Continuous integration*).

### Testing failed downloads

`android/tools/test-server.py` plays both data sources on the PC, with failures
chosen while it runs (an empty file, a wrong checksum, no answer…). Only a
debug build made for it uses it; every other build has the real addresses built
in, and only debug builds allow plain HTTP, to 127.0.0.1. From `android/`:

```bash
# real files, once: MIMIT's CSVs in data/, the copy built from them in out/
./gradlew :cli:installDist && cli/build/install/fuel-data/bin/fuel-data
tools/test-server.py --mimit data --copy out     # leave it running
adb reverse tcp:8099 tcp:8099                    # the phone reaches the PC over USB
./gradlew :app:installDebug -PpagesUrl=http://127.0.0.1:8099/ -PmimitUrl=http://127.0.0.1:8099/mimit/

curl 'http://127.0.0.1:8099/set?copy=empty&mimit=silent'   # change the behaviour
```

The modes are listed at the top of the script. `delay=20` makes each data file
wait 20 s, to try the app while the first download runs; `rate=300` sends each
data file at 300 KB/s (MIMIT's two files in ~13 s, the uncompressed copy in
~18 s), to watch the first-run card's percentage. Turning the radios off
doesn't cut this build off (`adb reverse` goes over USB): remove the reverse
instead, or use a plain debug build for a real offline test. Without `-PmimitUrl` the app
uses the real MIMIT. The server prints every request, so a file downloaded twice
shows. When done: `adb reverse --remove tcp:8099` and a plain
`./gradlew :app:installDebug`. The server also plays GitHub's list of releases
("Update notice" below).

### Update notice

Issue #7: the app tells the user when a newer version is on GitHub. Rules in
`data/AppUpdate.kt` and `ui/update/`, all unit-tested.

- **When it asks**: 3 s after the app comes to the front (`FuelUpApp`), once per
  calendar day in Italy. Not every 24 hours: opening the app a little earlier
  each morning would skip days. It looks at nothing about the prices, so it
  also runs when they are current or can't be downloaded.
- **When the day counts as done** (key `updateCheckedOn`): GitHub answered,
  whatever it said (the list, 403/429, 5xx, unreadable text). No answer
  (offline, timeout, cut connection): it asks again the next time the app comes
  to the front. A failure shows nothing and keeps the version found before.
- **Limit**: 60 anonymous requests an hour per IP address, shared by everyone
  behind it (mobile networks). Used up: the news comes a day later. An ETag
  doesn't help, a 304 uses the quota too without a login (measured 22 Dec
  2026); a token would be a secret in the APK.
- **Which release**: `/releases?per_page=10`, not `/releases/latest`, which
  skips pre-releases (404 while every version is 0.x). Ignored: drafts, tags
  other than `vX.Y.Z`, no uploaded `.apk`, a page that isn't exactly
  `github.com/filbeq/FuelUp/releases/tag/<tag>`. The highest version wins
  (GitHub documents no order). Only the version is saved (`updateVersion`) and
  the link is rebuilt from it: no address from the network is ever opened.
- **Notice**: a Material dialog. A card would take room on the map: at the top it
  changes the height the near-me circle is framed under, at the bottom it
  meets the list or the side panel. Once per version, counted when it appears
  (`updateNoticeShown`), and only for a version above the last one shown, so a
  withdrawn release brings no old notice back. Back is "Not now"; a tap beside
  it does nothing (a tap meant for the map would lose the only notice).
- **It waits** (`mayShowUpdateNotice`) while the tutorial, Settings or About is
  on top, the first download is running, the search, the fuel panel or a
  station is open, or near me is locating or explains a problem. **Errors don't
  hold it back**: "No connection" on a first run, a failed refresh and "Update
  the app" are when an update may be the cure.
- **Settings**: first row while a newer version is known, also after "Download"
  or before the notice. Read when Settings opens, so it never pushes the
  switches down under a finger.
- **Play Store**: build with `-PupdateCheck=false`: no request, dialog or row.
  Checked on the release APK: `api.github.com` is no longer in it.

**Testing.** Off in FuelUp Dev (debug and measure), since the link leads to the
release app. `-PreleasesUrl=` turns it on; `-PinstalledVersion=0.3.0` is the
version it compares with (nothing else changes). From `android/`:

```bash
# test server: add to the two addresses of "Testing failed downloads"
./gradlew :app:installDebug -PreleasesUrl=http://127.0.0.1:8099/releases …
curl 'http://127.0.0.1:8099/set?release=0.11.0&releases=ok'   # or draft, noapk, badlink, badjson, 403, 500, silent
# the real GitHub, without the PC (the measure build too: it allows no plain HTTP)
./gradlew :app:installDebug -PinstalledVersion=0.3.0 \
  "-PreleasesUrl=https://api.github.com/repos/filbeq/FuelUp/releases?per_page=10"
# see the notice again
P=io.github.filbeq.fuelup.debug; adb shell am force-stop $P
adb shell "run-as $P sed -i '/name=\"update/d' shared_prefs/settings.xml"
```

The page of an invented version is GitHub's 404: only its address is checked.

Checked on the Redmi (22 Dec 2026): light, dark, 130% font, landscape, English;
rotation and system theme change with the notice open; Back, "Not now", tap
beside it; over a failed first download (then Retry: fails, then downloads),
over a failed refresh (then "Update data now" works), over "Update the app"; waits
for the tutorial, first download, search, Settings, fuel panel, station; one
request a day for each server mode, two for two tries without an answer;
0.11.0 noticed after 0.10.0; row gone with `installedVersion=0.10.0`.
Screen recording: circle, list and controls stay where they are. Measure build
with the real API: finds 0.3.1 and opens its page. Start-up, measure build,
2 × 8 starts each: stations drawn at 2.13 / 2.20 s (median) without the change,
2.13 / 2.25 s with it: within the noise.
Not checked: TalkBack; Android 12+; a real 403; a published release noticing the
next one (possible only after the version following 0.4.0).

### First-run tutorial

Issue #19, `ui/tutorial/`. On a first run six pages explain the app while the
prices download underneath; nothing in it shows the download (the first-run
card does, once it is closed). Page 6 has two ways in: "Vedi i distributori
vicini" / "Show stations near me" (filled: asks for the location and opens
the map near the user, below) and "Inizia senza posizione" / "Start without
location" (text button: just the map). Skip (pages 1–5) closes it too. Bottom
row: "Indietro" / "Back" (from page 2), page dots centred, "Avanti" / "Next"
(pages 1–5).

| # | Illustration (the app's own component) | Title / line (Italiano · English) |
|---|---|---|
| 1 | The app's icon (launcher pump on the brand blue, in a circle) | Benvenuto in FuelUp · Welcome to FuelUp / I prezzi dei carburanti, sulla mappa. · Fuel prices, on the map. |
| 2 | Fuel panel (`FuelChoicePanel`: tiles + Self/Servito), **working** | Il tuo carburante · Your fuel / Scegli quello che usi. · Pick the one you use. |
| 3 | Three markers (`StationIcons`), example price and class word under each | Verde conviene, rosso no · Green is cheap, red isn't / Rispetto ai distributori vicini. · Compared with nearby stations. |
| 4 | Date pill (`DataDatePill`, yesterday 08:00) 1.25× with the fuel button beside it, dimmed | Prezzi di ieri alle 8:00 · Yesterday's prices at 8:00 / Si aggiornano da soli ogni giorno. · They update by themselves every day. |
| 5 | Search bar, an invented starred station (`StationSheetHeader`, "Esempio" / "Example" above, silent for TalkBack) | Cerca e salva i preferiti · Search and save favourites |
| 6 | Near-me preview: the position as the map draws it (accuracy disc, centre mark), the near-me circle, four example stations (cheap, two average, expensive) with prices of the chosen fuel; the two buttons | Pronto? · Ready? |

- **When** (`data/Tutorial.kt`): key `tutorial` in `settings.xml`, `NONE` →
  `STARTED` (written when shown) → `SEEN` (Skip or either page 6 button). Shown when
  `STARTED`, or `NONE` with no saved prices (`StationRepository.hasCache`:
  meta.json and stations.json exist). So users updating from an older version
  (prices, no key) never see it; one closed halfway (Back on page 1, swiped
  away, even after the download finished) sees it again; once seen, a later
  first run without prices (failed download, cleared cache) shows only the
  card. Decided when `TutorialViewModel` is created (main thread, like the
  settings), so the first frame is already the tutorial.
- **Where**: an overlay in `FuelUpApp`, over the map and the navigation, not a
  back-stack entry: Back goes to the previous page, and on page 1 isn't
  handled, so the system's own Back leaves the app. While it is open the map
  counts as covered (no Back handler, hidden from TalkBack, status bar icons
  follow the app theme). Page kept across rotation and process death
  (`rememberPagerState`).
- **Fuel choice (page 2)**: the same panel as the fuel sheet, calling
  `MapViewModel.setChoice`, so a choice is saved and used exactly as if made
  on the map (also while the first download runs: the prices arrive ranked
  for it). Skipping keeps the default (Benzina · Self). Pages 3–5 show the
  choice: example prices (`TutorialExamples`: national medians of 20 Dec
  2026 per fuel and mode, ±3 c for cheap/expensive, checked against
  `PriceRanking.classify` in a unit test) and its unit (€/kg for methane).
- **Drawn map** (`DrawnMap`): an invented town (turned street grid, uneven
  blocks of buildings, a river, two curved main roads), fixed so every start
  draws the same; each page looks at a different part. No image, no tiles,
  no real place. Colours come from the map style the app will show
  (`MapProvider.sketchColors`: liberty/fiord's background, building, minor
  road and casing, water; fiord's water a step lighter, it vanished at this
  size). No parks: green would read as a price colour.
- **Show-only components** (`ShowOnly`, all but page 2's panel): a transparent
  layer on top of each component takes its touches (no tap, no ripple, the
  search field never focuses), while the pager and page scroll above it still
  get the swipes; focus can't enter it and TalkBack skips it (the page's title
  says what it is). Swipes over page 2's tiles turn the page without choosing.
- **Layout**: every page has the same illustration area (60% of the page,
  at most 460 dp, more only if its content needs it) and the same top margin
  (a third of the spare height), so titles stay at one height while swiping.
  Portrait and tablets: one column, at most 600 dp wide; a wide but short
  window: illustration left, text right. Phones (smallest width < 600 dp) are
  held in portrait while the tutorial is open (`PortraitOnPhones` in `FuelUpApp`: released
  when it closes, kept across the recreation a rotation causes), so this
  is only for windows that ignore the lock (split screen); tablets turn
  freely (Android ignores orientation locks there from targetSdk 36 anyway). Each page
  scrolls when it doesn't fit (landscape phone page 5 at 130% font). Margins
  are narrow (12 dp page, 8 dp map, 8 dp card sides): with 16/12/12, at 130%
  font "Methane" didn't fit its tile and the example price wrapped. Page 4's
  pair shrinks below 1.25× when it doesn't fit ("Benzina · Servito").
- **Show stations near me** (page 6, the filled button): asks for the
  location permission only on this tap (the tutorial's own launcher, coarse +
  fine like the my-location button). Granted, or already granted (no
  dialog): the tutorial closes (`SEEN`) and `FuelUpApp` raises
  `nearMeRequest`, a saved counter; `MapScreen` runs `openNearMe()` for each
  new value (the same function as the my-location button) and saves the last
  one handled, so a rotation or a restored process doesn't run it again. So
  issue #17's rules hold: the circle is framed at once (map on the user, card
  at the top while the download runs), framed again when the list is
  measured, unless the user moved the map meanwhile ("Cerca in questa zona"
  then). Refused: the tutorial closes, the app starts as usual (no panel, no
  denial message). A second tap while the dialog is open asks again, and Android
  answers that one at once with an empty result: ignored (`locationAnswer`,
  issue #32), the real answer still comes. The launch fix (permission already granted at start) is
  separate and unchanged, so with the permission already granted "Inizia
  senza posizione" also opens on the user, list on its first two stations, as any start.
- **Replay** (issue #25): Settings → "Rivedi il tutorial" / "Replay the
  tutorial" opens the same `TutorialScreen` (`replay = true`) as a back-stack
  screen (`TutorialRoute`), not the overlay: with the overlay, Back on page 1
  would have closed Settings underneath. Back on page 1, Skip and page 6's
  "Chiudi" / "Close" return to Settings; "Show stations near me" leaves only
  the map in the back stack and raises `nearMeRequest`, so the map asks for the
  permission and explains a refusal. The `tutorial` key is never written.
  `ui/BackStack.kt` ignores a second tap on a screen fading out (unit-tested).
  A station sheet left expanded under Settings is lowered for near me. Opened
  in landscape, Settings comes back at the top (it is laid out in portrait
  first, which cuts the scroll position; accepted). Checked on the Redmi
  (22 Dec 2026): every way out, double taps, page 2's choice, theme switch,
  process death, 130% font, near me from both orientations with the permission
  granted, accepted, refused once and for good; not on a tablet. To get the
  permission dialog back on the Redmi: app info → Permessi app →
  Geolocalizzazione → "Chiedi ogni volta" (clears `USER_FIXED`).
- **Portrait lock**: it belongs to the activity and outlives a recreation, so
  it is set from whether the tutorial is open, never put back to "what it was
  before". Until 22 Dec 2026 a tutorial opened in landscape, or a theme change
  while it was open, left the app stuck in portrait. To test it, check in
  `logcat -b events` that the activity really was recreated
  (`wm_relaunch_resume_activity`): MIUI resets `user_rotation` to 0.
- **Near-me preview** (page 6, `NearMeIllustration`): drawn like the map's
  `UserLocationLayers`, from the same constants (dashed circle, light fill,
  accuracy disc, ringed dot) and in the same `LocationColor*`, by the map
  style's darkness (`mapDark`), not the app theme; circle radius 40% of the
  illustration's shorter side, stations placed as fractions of it (icon
  centre on the spot), prices only (page 3 explained the colours).
  Show-only. At 130% font on the Redmi both buttons stay well above the
  bottom row, so the illustration keeps the other pages' height.
- **Reset for a test** (FuelUp Dev only; move the real cache aside, don't delete it):

  ```bash
  P=io.github.filbeq.fuelup.debug
  adb shell am force-stop $P
  adb shell "run-as $P mv files/data files/data.real"     # once; later: rm -rf files/data
  adb shell "run-as $P sed -i '/name=\"tutorial\"/d' shared_prefs/settings.xml"
  ```

  With prices in the cache a missing key means "existing user" (no
  tutorial): to see it again over a cache, set the key to `STARTED`. With the
  test server (`delay=15`, `rate=400`) the download is still running when the
  tutorial closes. Afterwards: `rm -rf files/data`, `mv files/data.real
  files/data`. The tablet emulator needs the test URLs on `127.0.0.1` with
  `adb reverse` (the debug network config allows plain HTTP to that host only;
  `10.0.2.2` fails as "no connection").
- Checked on the Redmi (22 Dec 2026): all pages light/dark app theme × light/
  dark map style, IT/EN, 130% font, landscape; page 2 choices (GPL, Metano,
  Gasolio · Servito) saved and shown on pages 3–5 and on the map; GPL chosen
  during the download → map ranked for GPL; Skip on page 1 → Benzina · Self;
  Skip, "Inizia ora" (now "Inizia senza posizione") before and after the data; Back through the pages and on
  page 1; closed halfway after the data arrived; rotation and process death
  keep the page; system dark mode switched mid-tutorial; swipes over the
  components turn pages, taps on show-only ones change nothing (screenshots
  compared, no keyboard); users with prices and no key: no tutorial; seen +
  failed download: card only; screenrecord of a whole first run. Pixel Tablet
  emulator: portrait, landscape, Skip → card in the wide layout → prices.
  Bottom row (22 Dec): pages 2 and 5 light/dark, 130% font, landscape (before
  the lock); Back from page 5 to 4. Portrait lock (22 Dec): tutorial opened with landscape asked stays
  portrait, closes into landscape (screenrecord: the usual rotation, no
  flash), the map then turns both ways; tablet emulator: tutorial turns,
  requested orientation stays unspecified. uiautomator reports the bottom
  row as `[0,0][0,0]` on the Redmi: it clips at 2254 px (MIUI's display
  height without the navigation area); taps there work.
- "Use my location" (now "Vedi i distributori vicini") checked on the Redmi (22 Dec 2026, test server
  `delay=25&rate=150`, permission revoked with `pm revoke` on the `.debug` id):
  grant before the data → map on the user at once, card on top, list and
  re-fit when the prices arrive; grant then drag before the data → map stays,
  "Cerca in questa zona"; "Inizia ora" (now "Inizia senza posizione") then the my-location button: same as
  from the tutorial; grant after the data; refuse → Italy, no panel, `SEEN`;
  already granted (`pm grant`) → no dialog, near me; then landscape: side
  panel, no second locate. Screenrecords kept local. Android 11 has no `pm
  clear-permission-flags`: one refusal there sets `USER_FIXED` (the dialog
  never comes again); `pm grant` restores the grant, not the flags.
  After the button rework (22 Dec): page 6 light and dark, 130% font (both
  buttons fit), each button once (permission already granted).
- **TalkBack** (checked with the owner on the Redmi, 22 Dec 2026, TalkBack in
  Italian). Order on each page: Salta → title (heading) → line → the page's
  working panel (page 2 only) → Indietro → "Pagina 2 di 6" → Avanti; the text
  comes first even where the illustration is above it (traversal group with
  `traversalIndex = -1`; on the text block alone it had no effect). The page
  number is announced by itself after Next/Back (live region on the dots).
  Page 2's tiles: radio buttons, "1 di 5", "elemento selezionato" on a double
  tap, choice saved; Self/Servito a group of 2. Illustrations and the map
  behind say nothing. First-run card: "Download prezzi…" once (not every
  percent), "Preparazione prezzi…", "Download non riuscito" once, "Riprova,
  pulsante"; after Retry "Download dei prezzi" is heard twice (focus moves
  to the card when the button goes; accepted). The map says "Mappa dei
  distributori" / "Fuel station map" (`map_description`; MapLibre's own was
  English-only). Testing tips: on the Redmi adb taps/swipes don't move
  TalkBack's focus and TalkBack doesn't log its speech, so the owner drives
  and reports; TalkBack's own tutorial opens the first time it is switched
  on; switch it off with `settings put secure enabled_accessibility_services
  ''` (quoted: a bare empty value is "Bad arguments") and
  `accessibility_enabled 0`, then check `dumpsys accessibility` shows no
  bound service. Auto-rotate was found switched on three times during these
  sessions, each time TalkBack had been on: check it and restore it.

### Performance (measured)

Debug build on a Redmi Note 9 Pro (Android 11), 21.5k stations, 1 Oct 2026.
Release builds will be faster.

| What | Result |
|---|---|
| Download `stations.json` (gzip, Wi-Fi) | 0.4–1.1 s |
| Parse `stations.json` (background thread) | 0.55–0.9 s (one outlier 1.2 s) |
| Build GeoJSON for the map (background) | 55–135 ms |
| Hand GeoJSON to MapLibre (main thread) | 15–25 ms |
| Map labels in the app language (main thread) | 4–60 ms per style load |
| Java heap kept by the data | ~11 MB |
| Whole app memory (PSS) with map + data | ~225 MB (Java 30, native 59, graphics 65, debug code 55) |
| UI frames while the cache is parsed | 1–2% janky, 99th percentile 15–36 ms |
| Map frames while panning (SurfaceFlinger) | steady 16.7 ms (60 fps), none missed |
| Cold start | see "Measuring start-up" below (the old "one ~750 ms frame" was a debug build) |
| Build the search index (background, once per download) | ~1 s, +5 MB Java heap (3 Oct 2026) |
| Search per keystroke (21.5k stations) | 4–10 ms; up to ~70 ms for a 2-letter query matching thousands (3 Oct 2026) |
| Back from Settings/About to the map | before: map rebuilt, 1.04–2.16 s (median 1.27 s, 10 runs) until fully drawn; now: no redraw needed, the map is complete in every frame of the ~0.5 s fade (3 Oct 2026) |

**Direct download from MIMIT vs the published copy** (debug build, same
phone, Wi-Fi, 22 Oct 2026):

| | From MIMIT | From the published copy |
|---|---|---|
| Download | 7.5 MB: prices 1.6–4.3 s + stations 1.8–3.6 s | 1.5 MB: 0.4–0.8 s |
| Date check | 0.27–0.39 s (first line, `Range`) | `meta.json` ~0.5 s |
| Cleaning (`:core`) | 2.6–2.7 s (parse stations ~0.9–1.0 s, prices ~1.2–1.3 s, join ~0.2 s, write ~0.3–0.4 s) | – |
| Parse the result | 0.53–0.55 s | 0.6–0.7 s |
| Whole refresh | 7.2–11.6 s | ~2 s |
| Java heap right after cleaning | 44–62 MB (16 MB kept afterwards) | 16 MB kept |
| CPU per cold start (whole app) | 16.5–19.9 s | 10.8–11.0 s |
| Battery (batterystats estimate) | 2.13 mAh over 5 runs, incl. the launch GPS fix | 0.67 mAh over 3 runs |

A direct refresh costs about 6–8 s more CPU, under 0.25 mAh (~0.005% of the
battery), once a day at most. The first port cleaned in 18.5 s on the phone:
regexes, `BigDecimal` (slow on Android) and too many distance calls in the
misplaced check were replaced by exact equivalents.

**On mobile data** (debug build, same phone, 4G, one refresh, 12 Dec 2026):
10.5 s from the first request to the cache replaced: published-copy check
0.42 s, MIMIT date 0.36 s, prices 3.36 s (3.94 MB) + stations 2.84 s (3.58 MB),
i.e. 7.5 MB in 6.2 s (~1.2 MB/s), cleaning 2.93 s, parse 0.56 s. Like Wi-Fi
(7.2–11.6 s); the app stays usable on the cached data meanwhile.

**The two MIMIT files in parallel** (issue #19, debug build, same phone,
Wi-Fi, 21 Dec 2026, first runs with no cache, old and new build alternating;
the copy was made older than MIMIT on the test server so the app used the real
MIMIT). Before, the stations file started only after the prices file had
arrived; now both start together, and each takes about as long as it did
alone, so the pair costs as much as the slower one:

| Median (min–max), 3 pairs | One after the other | In parallel |
|---|---|---|
| Both files (3.94 + 3.58 MB) | 3.94 s (3.68–5.08) | 1.99 s (1.77–2.29) |
| Whole refresh | 7.82 s (7.64–8.98) | 6.10 s (5.82–6.23) |
| App start → stations on the map | 12.3 s (12.2–13.6) | 10.7 s (10.5–11.2) |

The cleaning (2.9–3.2 s) is unchanged. Only 3 of the 5 planned pairs ran:
the phone ran out of storage for further installs. If one file fails, the
other download is stopped (its stream is closed) and the first failure
decides the result, as before.

To see the timings yourself: `adb logcat -s FuelUpPerf` (debug and measure builds).
Debug builds also enable StrictMode, which logs any disk or network access on
the main thread (MapLibre's own start-up shows up there; our code doesn't).

### Measuring start-up

Debug builds are debuggable and not minified, and `PerfLog.timeWithHeap`
forces garbage collections in them: their timings are not representative.
Measure with the **measure** build type instead: R8 and resource shrinking
like release, not debuggable, `profileable` (Perfetto can look inside),
signed with the debug key and installed as FuelUp Dev over the debug build
(same id and key, so its cache and settings are kept). The release app is never
touched. `BuildConfig.PERF_LOG` turns the logging on in debug and measure
builds; it is `false` in release, so R8 removes all of it (checked: no
`FuelUpPerf` string in the release APK).

**Don't judge start-up speed by trying FuelUp Dev by hand.** The debug build
takes ~2.3 s to its first frame, and the first starts after any install
(debug or measure) are slower still, because nothing is compiled yet: a
measure build took 1.3–1.4 s on its first start after installing, ~0.5 s on
the next ones, ~0.41 s after the `speed-profile` compile (12 Dec 2026). Judge
start-up only on the measure build, after the warm-up launches and the
compile of the protocol below, with runs of the builds being compared
interleaved (A, B, A, B, …; at least 20 per build when looking for a small
difference).

What the log shows (`adb logcat -s FuelUpPerf ActivityTaskManager`), each line
with the time since the process started and the thread:
- milestones: `activity onCreate`, `MapView created`, `map ready`,
  `style requested` / `style loaded`, `our layers added`, `map first frame`,
  `cached stations ready for the map`, `setGeoJson`, **`stations drawn`**
  (the first frame in which our station or cluster layer has features on
  screen; it also calls `reportFullyDrawn()`, so logcat prints `Fully drawn`),
  `map fully rendered` (MapLibre's `fully`: every source loaded, basemap tiles
  included, so not used for "stations drawn"), `map idle`;
- durations: cache parse, price ranking, GeoJSON, search index, refresh and
  its result;
- every network request MapLibre makes (`http 200 style liberty`, `http 304
  tile 9/272/186`, cancelled tiles). A style or tile MapLibre serves from its
  own cache makes no request: no style line before `style loaded` = style
  from the cache.

**The request log relies on OkHttp.** MapLibre fetches through OkHttp and
lets the app pass its own client (`HttpRequestUtil.setOkHttpClient`).
`MapRequestLog` passes one equal to MapLibre's default (a dispatcher with 20
requests per host), built lazily on the first request like MapLibre's, plus a
logging interceptor. OkHttp is a `compileOnly` dependency at **4.12.0, the
version MapLibre 13.6.1 ships**: when upgrading MapLibre, check its OkHttp
version (`./gradlew :app:dependencies --configuration releaseRuntimeClasspath
| grep okhttp`) and update `okhttp` in `libs.versions.toml` to match. A major
OkHttp bump could crash debug and measure builds at start-up; release builds
are unaffected (the code is removed).

**Protocol** (12 Dec 2026, see "Run on a phone" for the phone rules):
1. Snapshot the phone state while the debug build is installed (a
   non-debuggable app has no `run-as`): `settings.xml`, favourites, cache date,
   rotation, font scale, network.
2. The cache must hold yesterday's data, so the launch makes no network call
   (check `refresh result: UpToDate` and no `download` line in each run).
3. `./gradlew :app:assembleMeasure`, then `adb install -r
   app/build/outputs/apk/measure/app-measure.apk`; three warm-up launches, then
   `adb shell cmd package compile -f -m speed-profile io.github.filbeq.fuelup.debug`
   (the state nightly dexopt gives a daily user).
4. Each run: `adb logcat -c`, stream `adb logcat -v threadtime FuelUpPerf:D
   ActivityTaskManager:I '*:S'` to a file (the phone's 256 KiB log buffer
   loses early lines otherwise), `adb shell am start -W -S -n
   io.github.filbeq.fuelup.debug/io.github.filbeq.fuelup.MainActivity`
   (`-S` = force-stop first: true cold start; `TotalTime` = first frame),
   wait 10 s. 10 runs per map style (switch in Settings through the UI).
5. Optional: a Perfetto trace of one run (atrace categories am, wm, gfx, view,
   dalvik, binder_driver, res, `atrace_apps` = the Dev id; on Android 11 the
   config must come through stdin: `cat cfg | adb shell perfetto --txt -c - -o
   /data/misc/perfetto-traces/x.pftrace --background`); read it locally with
   the `perfetto` Python package (`trace_processor`).
6. `./gradlew installDebug` (debuggable again, data kept), restore and diff
   the snapshot.

For comparing builds, two more rules (13 Dec 2026): so that Android doesn't
verify each of the many installs, turn "Verify apps over USB" off with the
owner's OK (`settings put global verifier_verify_adb_installs 0`) for the runs
only, and delete the key right after (a `trap` in the script does it even if a
run fails); and never lock the phone from adb (`KEYCODE_SLEEP`): it then needs
the owner's PIN.

Not controllable without root: the page cache (files may already be in RAM)
and CPU frequency, hence min–max next to the median.

**Results** (measure build, Redmi Note 9 Pro, Android 11, 21.3k stations (data of 11 Dec),
Gasolio Self, location granted (launch fix), mobile data, style and tiles from
MapLibre's cache, 10 runs light map + 10 dark, 12 Dec 2026; light and dark
differ by less than the spread, so all 20 together). "t" = time since the
process started.

| Phase | Median (min–max), ms | Thread |
|---|---|---|
| Process start → `activity onCreate` (t) | 68 (62–92) | main |
| MapLibre init | 13 (12–15) | main |
| MapView created (t) | 159 (144–189) | main |
| Style load, requested → loaded (from cache) | 49 (33–148) | MapLibre |
| Our layers added (t) | 385 (343–532) | main |
| **First frame** (`am start` `TotalTime`) | **466 (421–598)** | |
| Cache parse starts (t) | 370 (313–425) | background |
| Cache parse | 384 (331–661) | background |
| Price ranking | 298 (239–471) | background |
| GeoJSON building | 51 (49–82) | background |
| Data ready for the map (t) | 1152 (1010–1521) | |
| Data ready → `setGeoJson` called | 100 (73–161) | main (waits for a frame) |
| `setGeoJson` | 21 (21–56) | main |
| `setGeoJson` → stations on screen (MapLibre parses and clusters the GeoJSON) | 372 (320–678) | MapLibre worker |
| **Stations drawn** (t) | **1634 (1488–2096)** | |
| `Fully drawn` (logcat) | 1727 (1565–2211) | |
| Basemap complete, MapLibre `fully` (t) | 1424 (1233–1669) | MapLibre |
| Map idle (t) | 2154 (1823–2434) | MapLibre |
| Search index (starts with the data, in parallel) | 652 (582–904) | background |

The probe that detects "stations drawn" queries the map once per frame until
it finds a station: 13–51 ms of main-thread time in all, spread over ~20
frames (measurement overhead, included above).

Where the time goes: the first frame (~0.47 s) is not the problem; the
**station data path is the critical path**: cache parse (~0.38 s) + ranking
(~0.3 s) + MapLibre's own GeoJSON parse and clustering (~0.37 s), plus two
waits:
- the cache parse starts only at ~+370 ms although the ViewModel exists by
  ~+160 ms: `MapViewModel.init` returns to the main thread between its
  `withContext(Dispatchers.IO)` steps (fuel choice, favourites, cache), and the
  main thread is busy with the first frame. The Perfetto trace shows the
  background threads idle from ~+180 to ~+300 and ~+320 to ~+350 ms;
- data ready → `setGeoJson` ~0.1 s (the state reaches the map at the next
  frame, with MapLibre already busy).
While MapLibre clusters the stations, the search index (~0.65 s) and the JIT
run in parallel on the same cores (trace: MapLibre worker 290 ms CPU, search
386 ms, JIT 292 ms in that window). With the dark map the style was requested
twice at start-up (`style requested` twice, the first cancelled; light map:
once); fixed since (issue #9).

**Tried: one background block for the start-up data** (issue #10, 12–13 Dec
2026). Reading the favourites, parsing the cache, ranking and building the
GeoJSON in one go, without returning to the main thread in between, starts the
parse ~135 ms sooner and puts the stations on the map ~0.2 s sooner, but the
work then runs beside the first frame and makes it later. Limits fixed before
measuring: first-frame median at most 20 ms later than M, and at most 2 more
first frames over 450 ms. Builds: **P** = before #9; **M** = main before this
work; **N** = one block; **N2** = N with the block at background thread
priority; **F** = M plus the fixes that went in (see below), without the
block. Dark map, Benzina Self on 12 Dec, Gasolio Self on 13 Dec, 20 runs per
build, interleaved within each session (compare builds only inside a session:
M itself moved between 410 and 451 ms). Median (min–max), ms:

| Session | Build | First frame | > 450 ms | Cache parse starts | Data ready | Stations drawn |
|---|---|---|---|---|---|---|
| 12 Dec | P | 425 (364–654) | 4 | 303 (261–464) | 1071 (1005–1786) | 1546 (1476–2261) |
| | M | 410 (387–473) | 4 | 257 (240–274) | 1041 (930–1171) | 1578 (1494–1750) |
| | N | **468** (417–520) | **15** | 125 (112–150) | 854 (742–1005) | 1394 (1217–1893) |
| 13 Dec, mobile data | M | 451 (406–479) | 10 | 278 (248–329) | 1124 (922–1431) | 1680 (1515–3326) |
| | N2 | **474** (434–552) | **18** | 143 (126–192) | 883 (740–1172) | 1435 (1311–1732) |
| 13 Dec, Wi-Fi | M | 412 (381–874) | 5 | 283 (236–567) | 1076 (900–1872) | 1630 (1388–2490) |
| | F | 430.5 (375–846) | 5 | 265 (238–619) | 1052 (873–2211) | 1584 (1387–3191) |

- N and N2 fail both limits, so the block is not in the app. N2's median
  misses by only 2.5 ms, but N2 was slower than M in 17 of 20 pairs, by 41 ms
  in the median pair.
- F passes (+18.5 ms, same number of slow frames), though close to the
  limit; slower than M in 13 of 20 pairs, by 11.5 ms in the median pair. It
  brings no speed-up and none was intended: it is the ViewModel refactor, its
  tests and two start-up fixes (a fuel picked before the cache is ready stays
  picked; near-me order and radius are read when `NearMeViewModel` is created).
- Not tried: starting the block only after the first frame.

### Fuel choice and price colours

**Fuel choice.** The button on the right of the map shows the current choice
and opens a bottom sheet with tiles for the standard product of each type
(Benzina, Gasolio, GPL, Metano incl. L-GNC, GNL); special products like
"Blue Super" don't count.
Self/Servito only for petrol and diesel: on 30/09/2026, LPG, methane and LNG were
89–97% served-only (GPL self: 152 of 4,530 stations). Stations not selling the
choice are removed from the map, so clusters and their "from" prices only count
relevant stations. Saved in `SharedPreferences`; default Benzina self.

**Comparison** (`data/PriceRanking.kt`). For each station, the median price of
its **25 nearest** stations selling the same fuel/mode **within 50 km**, then the
difference in cents:

| Difference from the local median | Class | Marker |
|---|---|---|
| ≥ 2 c below | cheap | green `#009E73`, down chevron |
| within ±2 c | average | light grey, plain |
| ≥ 2 c above | expensive | vermillion `#D55E00`, up chevron |
| ≥ 35 c below (petrol/diesel; GPL 20 c, methane/LNG 50 c) | to verify | grey, "?" |
| fewer than 5 neighbours within 50 km | not compared | hollow |

Why this way (all measured on 30/09/2026 data):
- **Nearest stations, not the visible area:** colours must not change while
  panning; it depends only on the data and the fuel choice. The 25th
  neighbour is ~2–3 km away in cities, ~8 km in the median case, ~18 km in the
  countryside, so it adapts to density, unlike a fixed radius or provinces.
- **Cents, not ranks:** prices are clumped. Agip Eni sells petrol at exactly 1.990
  at 3,171 of 3,847 stations, 10–20 c under local prices. Percentiles would
  call a station 1 c above an Eni "expensive".
- **Groups:** motorway stations are compared only with each other (8 nearest,
  100 km), since their median is ~5.5 c higher. **Livigno** (duty-free, ~50 c
  cheaper) is compared only with itself; otherwise every Livigno station would be
  "to verify".
- **To verify:** the brand-priced stations sit at 10–20 c below; from ~35 c
  it's mostly scattered unbranded stations at 1.56–1.62 €/l. Petrol self: 103
  stations flagged, diesel self: 115 (~0.5%). Flagged prices stay visible but
  are never coloured cheap and never become a cluster's "from" price.
- Result for petrol self, ordinary roads: 36% cheap, 26% average, 37%
  expensive. The band and outlier thresholds are per fuel in
  `PriceRanking.THRESHOLDS`, ready to be tuned separately.

**Colour-blind safety.** Shape always carries the class; colour is extra. The
light grey for "average" differs in lightness from both colours, checked with
protanopia/deuteranopia/tritanopia simulations of screenshots.

**Performance** (Redmi Note 9 Pro, debug build): ranking all stations for a
fuel takes 200–260 ms on a background thread (spread over the CPU cores), plus
~35 ms to build the map data; nothing is recomputed while panning.

**Debug builds are arm64-only** (~26 MB instead of ~62 MB). To use an x86_64
emulator, add `"x86_64"` to `abiFilters` in `app/build.gradle.kts` for that
build only (don't commit it).

### Near me

The my-location button (bottom right of the map) finds the user once and lists
the stations around them that sell the chosen fuel.

**At launch**, if the location permission is already granted (it is never
asked at launch), the app opens on the user: a 5 km circle framed, the list
on its first two stations (issue #26; before 0.4.0 lowered to its header), or on its header where the circle would be too small (issue #48). A last known position up to 10 minutes old is used at
once; a fresh one is then asked for in the background and, when it arrives,
updates the position, the list and the search distances. The map is framed
again only if the fresh position is more than 500 m away and the user hasn't
moved the map meanwhile (next paragraph). The 5 km is for that view only: the saved radius comes
back with the button. Nothing is shown while locating, and a failure (no
position, location off) simply leaves the usual start. It happens once per
start, not after a rotation. `adb logcat -s FuelUpPerf` shows `launch fix`.

**Framing the circle** (issue #26, `map/CircleFrame.kt`). The circle is whole
and centred in the free map: under the top controls, above the sheet as it is
now (two stations or header) or beside the panel, 16 dp from their edges and
clear of the my-location button, the compass and the credits line. 16 dp was
chosen on phone screenshots over 24 and 32. Where all these are comes from
`ui/map/MapOverlays.kt`, both to draw them and to frame the circle. The credits
count with their measured height (issue #46): one line of text, or two on a
narrow phone or with large text; a tall list hides them, and then they don't
count. Their height is known from the first frame, before any framing. The free
map isn't known until the new list has been measured, so the circle waits for it and is framed once. Before, it was
framed with the previous sheet's height: with no station in 5 km, 105 px of it
were under the list. It also waits for the position itself: while it is being
found only an earlier one is known, and in the side panel layout, or with no
prices yet, the map went there first (issue #36). With no prices yet (first download) it is framed at once
on an estimate, and again when the list is there.

*Cost of waiting*, measure build on the test phone, 15 + 15 launches in
alternating rounds, medians: the map reaches the user after 1423 ms instead of
901 (+522; per round +864, +549, +476), because the list needs the prices read
and ranked. The last camera move ends at 1423 ms instead of 1366: before, the
map reached the user sooner but was then framed a second time. It is over the
0.5 s limit set beforehand; the owner accepted it (2026-12-22) for a single,
right move. A faster start (see "Measuring start-up") shortens it too.

*Where it fits* (`MapOverlaysTest`: 360–430 dp wide, 640–930 high, no bar,
gesture bar or three buttons, heights measured on an Android 16 emulator,
23 Dec 2026). At 100% font, always; the smallest is 90 dp across (70 with
"Benzina · Servito"), on 360 × 640 dp with three buttons. At 130% the list's
title and rows wrap, and above two stations there is often no room: up to
690–845 dp of height on a 393 dp wide screen with three buttons, depending on
language and Self/Served (the test lists every limit). There the circle is tiny
or behind the list until the list is dragged to its header, where it fits (one
exception, in the test). Beside the side panel it always fits, except on screens
up to 660 dp wide with three buttons at the side: 8 dp clear instead of 16.

*Opening on the header* (issue #48, `MapOverlays.opensOnHeader`). Where the
circle above two stations would be under 100 dp across (`SMALLEST_CIRCLE`,
chosen by the owner), near me opens its list on the header, at launch and with
the location button. At 100% font that is up to 645–670 dp of height, nearly
always with three buttons; at 130% many phones, on 393 dp wide screens up to
685–835 dp with no bar and 730–885 with three buttons (every limit is in
`MapOverlaysTest`). Decided once per opening, when the list has been measured
and before the circle is framed: until then the sheet waits where it is
(`decidingStop` in `MapScreen`), so it opens at its stop and the map moves once.
Nothing later decides again: another radius, order or fuel, new prices or a
rotation leave the list where the user put it. Never in the side panel; but a
list on its header stays so when the phone is turned, as one lowered by hand.

**Never against the user** (`ui/map/AutoCamera.kt`, issue #17). The latest user
action wins: a camera move the app makes some time after it was asked for
happens only if the user hasn't moved the map, or asked for another place,
since. That covers the position arriving (up to 20 s), the circle framed again
once the list is measured (when the first download ends), and the station or
town shown after the sheet settles. The user's moves are MapLibre's gestures
(`REASON_API_GESTURE`) and cluster taps; a search result, a list row and a tap
on a marker count too. The location button and another radius ask for the
circle again, so they always move the map. A circle
still waiting for its list is dropped for good when the user picks a station,
opens the search or an area list, closes near me or moves the map: closing the
station later doesn't move the map. When the circle isn't framed
because of this, "Search this area" shows. A new camera move that isn't
immediate must go through `AutoCamera` (`ask()`, then `stillWanted()`; a move
the app decides on its own, like keeping the selected station in view after a
rotation, takes `mark()`, which cancels nothing). To try
it: the test server with `delay=20` and an empty cache
(`adb shell run-as io.github.filbeq.fuelup.debug rm -rf files/data`).

**Permission.** Asked only when the button is tapped, foreground only (never
background). Approximate and precise are requested together: on Android 12+
the user picks, and approximate is enough. Approximate alone was tried first,
but on Android ≤ 11 such apps can't use GPS and the network source alone stayed
silent on the test phone. Without permission the app works as before; refused,
refused for good (button to the app's settings page), location off (button to
location settings) and "no position" each get an explanation in the sheet.

**Position** (`data/UserLocation.kt`). Read at launch (above; only if already
allowed) and once per tap of the button, no tracking, through the platform
`LocationManager` (no Google Play services):

1. A last known position at most **2 minutes** old is used at once.
2. Otherwise the fused, network and (if precise is allowed) GPS sources are
   asked together; the first answer wins.
3. Nothing within **20 s** → a last known position up to **30 minutes** old,
   else "no position".

The position stays in memory only: it is never saved or sent anywhere, so the
Play Store Data safety form declares nothing collected.

**On the map** (`map/UserLocationLayers.kt`). A translucent disc as large as
the reported accuracy with a small centre mark (no precise-looking dot), and
the search radius as a circle: a thin dashed line and a very light fill, so
roads and place names stay readable. Teal, in a shade per map darkness; the
one exception to "no green outside prices", for the circle, its dot and the
accuracy disc only (see the palette in `.claude/rules/ui-style.md`). The source has tolerance 0:
MapLibre's default simplification left a small accuracy disc with 16 corners. MapLibre stretches the dashes while zooming in
and shortens them again at each whole zoom level: its dash lengths can't be
fixed on screen. Disc and circle lie under the stations; the centre
mark is drawn above them, so price labels that would collide with it are left
out rather than half-covered. Shown only while "near me" is open.

**The list** (`data/Nearby.kt`, `ui/map/NearbyList.kt`). Radius 5, 10 or 20 km
as the crow flies (no roads); default 10 km: ~40 stations at the median place
and at least 3 in 99% of places (measured). Sort by price (default; ties by
distance, prices "to verify" always last) or by distance (ties by price).
Radius and sort are saved in `SharedPreferences`. Each row shows the price
class in icon and words, price, brand, distance (whole km when the fix is
worse than 500 m), a motorway badge and the report age.

**What a re-ordered list shows** (issue #29, `listGoesToTop`). The rows are
keyed by station, so by itself a `LazyColumn` keeps its first visible station in
view and new, better ones end up hidden above it. So: a choice of the user (fuel,
order, radius, another area) goes to the first row; new prices or a fresher
position do too if the list was at its top; a list scrolled down isn't moved.
The fuel in that rule is the one of the prices shown, not the one just picked:
the rows change a moment after the tap. A rotation or a restored app goes from
"no prices yet" to the saved fuel, which isn't a new choice: the scroll is kept.
`requestScrollToItem` is called as the new rows are applied (`DisposableEffect`,
not `LaunchedEffect`), so the old place never shows for a frame.

**Sheet behaviour.** Tapping a row opens that station (collapsed, with the
chosen fuel); Back returns to the list. Tapping empty map leaves the selected
station, or else lowers the list to its header (title, sort, radius) so the
circle on the map stays explained. Back: station → list → collapsed → closed.
Dragging never moves the map.

*Why the sheet is our own* (issue #26, `ui/map/MapSheet.kt`). A list rests in
four positions: full, first two stations, header, closed. Material's
`BottomSheetScaffold` (1.4.0) has three, so a drag down from two stations
closed the list. Ways tried on paper: refusing "closed" through
`confirmValueChange` (experimental, already deprecated in Foundation, also
called outside drags), closing and reopening on the header (a flash), moving
Material's peek height by hand (redraws the map screen at every frame). Ours is
~250 lines on Foundation's stable `AnchoredDraggableState`. It looks like
Material's (screenshots identical, light and dark), and the station sheet keeps
Material's rule (`SheetSettle.station`, compared in a unit test).

*Where a list settles* (`SheetSettle.list`; thresholds are constants there,
kept by the owner after trying them):

- One step in the drag's direction after 56 dp (`STEP_DP`), or when let go at
  125 dp/s or more (`SWIPE_DP_PER_SECOND`); less than both goes back, and so
  does a flick against the drag. Both are Material's values.
- Let go further along, it stops at the position nearest to that point.
- It closes with one step from the header, or by *where* it is let go: top edge
  in the lowest half of the header's height (`CLOSE_SHARE`), or finger there
  after a move at least as long as from two stations to that strip (~230 dp).
  So a long drag begun on a row of the full list can close it; one begun on a
  row with two stations showing can't. Speed alone never closes from above
  the header.
- Nothing listed: no header position, one step down closes.
- On rows, a drag down scrolls the list to its top first, then moves the sheet.

*One gesture, one release* (issue #33). Compose calls `onPostFling` even when
`onPreFling` has taken the whole speed; released there again, at speed 0, a sheet
flicked open by a row went back down. `SheetScroll` remembers that it has let go.

*The slide ends when the sheet arrives* (issue #40). While it slides, a touch
belongs to the sheet (`startDragImmediately`, as in Material), so a slide must not
outlast what is seen: its spring took 0.2 to 0.3 s more to come to rest, and a
sheet let go at the top slid "from the top to the top" for 0.45 s, taking the next
swipe from the list. `moveTo` stops within half a pixel of the stop, or past it.
Known and left: a swipe made while the sheet is still moving goes to the sheet,
and one that starts in the last pixels of its way down can be lost.

To test: `adb shell input swipe` needs ~0.3 s to start, so overlap two commands to
touch a moving sheet; the first very short swipe after a start may arrive with no
measurable speed and do nothing.

TalkBack: the handle says where the sheet is ("First stations"), a double tap
opens one step (closes from the full list), and the code gives it the actions
expand, collapse (one position each) and dismiss. Heard on the phone with the
owner (2026-12-22, Italian): "compresso, primi distributori, maniglia del
pannello, tocca due volte per espandi, azioni disponibili"; swiping up said
"Ignora" (TalkBack's own word for dismiss, not our "Chiudi"), swiping down
"Attiva". Expand and collapse weren't heard, so it isn't confirmed that the
header position can be reached with TalkBack; if they are missing there,
Compose's `customActions` with our own labels would list them.

### Area list

The sheet (or side panel) can also list the stations **in a part of the map**
instead of around the user: "Around Pisa (PI)" after a municipality search,
"In this area" after **Search this area**. It is the near-me list
(`NearbyList`) with another header: title, fuel and number of stations, the
same Price/Distance switch, no radius chips. Rows show the municipality, plus
the distance when the user's position is known (from launch or "near me");
without a position the Distance order counts from the middle of the area, and
the header says so. Same behaviour as near me: collapsed = header + 2 rows,
empty-map tap lowers it to its header, rotation and the side panel keep it, a
new fuel choice or new data updates it. Back: station → list → closed. The
my-location button switches back to near me; the user's position stays drawn
(no circle).

**Which area** (`data/MapArea.kt`): the free part of the map — below the top
controls, above a collapsed list (its measured height, else 40% of the map),
beside the side panel. Kept as four corners, so a rotated map works; a station
is in it if it is inside them (in Web Mercator, where the screen's edges are
straight lines).

**When it is read** (issue #20): from the map at the moment it's needed
(`MapViewport`), never kept from a camera stop. The layout changes over a map
that stays still (after a first download the list appears and is measured, but
the camera doesn't move), and a kept area then ends where the list used to be.
A new list has a height of its own (an area list is shorter than "near me", a
"zoom in" one has no rows), known only once it's laid out: in portrait the area
is read a second time after the sheet settles, unless the user has acted since.
Only once, because that height depends on the number of rows. So the station
count can change just after the list opens.

- **Municipality search:** the town's stations are framed above where the list
  will be, then the list shows that frame once the camera is there (so nearby
  towns' stations in the frame are listed; misfiled ones left out of the frame
  are not). "There" is the end of that camera move (`CancelableCallback.onFinish`,
  also called with nothing to move), with nothing else asked for since. Not the
  "idle" event: when a drag cuts the move short, MapLibre sends that *before* "the
  user moved" (issue #35). The title says "Around …", never just the town.
- **Search this area:** the list never changes while the map moves. After the
  user drags, pinches or taps a cluster with a list open (the area list, or
  "near me" with a position, also minimised), a button appears above the list,
  level with the my-location button (wide windows: centred in the free map);
  tapping it lists the area now in view. The app's own camera moves (opening a
  station from the list) don't show it.
- **Size limit: 80 km** (the area's longer side). Larger: "Zoom in to see
  prices", nothing listed; once the user zooms in enough the list fills in by
  itself. A size, not a zoom level: a tablet shows 2–4× more ground than a phone
  at the same zoom, and the largest towns are framed below zoom 10 (on a phone:
  Rome 8.8, its stations spanning 48 km; Naples 9.4, Genoa 9.6; 26 towns in
  all). Every town's frame fits (Rome ≈ 70 km). Measured on 6 Oct 2026
  (petrol self, a portrait phone's free area, centred on 300 random stations):

  | Zoom | Area | Stations: 10th pct / median / 90th pct |
  |---|---|---|
  | 8 | 89 × 100 km | 255 / 586 / 1,347 (too large) |
  | 9 | 45 × 50 km | 63 / 174 / 728 |
  | 10 | 22 × 25 km | 17 / 60 / 296 |
  | 11 | 11 × 12 km | 5 / 23 / 101 |
  | 12 | 6 × 6 km | 2 / 8 / 36 |

**Testing:** adb can't pinch, so zooming out to region scale can't be scripted.
For the "zoom in" path, temporarily set `MAX_SIDE_KM` to 10 (don't commit it),
search a town (its frame is over 10 km), then tap clusters to zoom in.

### Wide screens (landscape, tablets)

When the window is at least **600 dp wide** (Material's "medium" width class:
phones in landscape, tablets in both orientations, a wide split-screen half),
the station details and the "near me" list move from the bottom sheet to a
**side panel** (`ui/map/SidePanel.kt`). Width decides, not orientation
(`ui/WindowSize.kt`, `isWideWindow()`); portrait phones keep the sheet.

- **Left, 360 dp, floating** over the map with an 8 dp margin, like Google Maps.
  360 dp is about a portrait phone's width, so the sheet's contents fit as
  they are. 320 dp was tried on the phone in landscape: list rows wrapped to a
  third line and fewer fitted.
- The panel's height follows its content, so the **minimised** list (empty-map
  tap) is a short card with just the header; tapping the title brings it back.
- A **close button** (×) at the end of each header does what swiping the sheet
  away does. In the panel, the list's Price/Distance switch has its own line
  under the title.
- **Back:** station → list (same scroll) → closed. No collapsed/expanded step:
  the panel always shows everything.
- **Camera:** the near-me circle is framed beside the panel, a station picked
  from the list is centred in the free part of the map, and a station tapped
  where the panel opens is panned just enough to stay visible.
- **Overlays:** the panel opens under the search bar, which is aligned with it
  (see *Search*), so the top controls never move; the credits line moves to
  the right of the open panel; the my-location button stays on the right.
- **Rotation** keeps the content (station or list, minimised or not) and the
  scroll position. The sheet comes back collapsed or expanded as it was, or
  expanded if the panel was scrolled, so the position stays visible. The
  sheet state is built from the screen's own saved flags, not saved by itself:
  that would bring back how the sheet was before a stay in landscape.
- **Selected station across a rotation** (issue #16): the camera keeps the
  view's centre, zoom, rotation and tilt, so a station centred beside the panel would fall off
  a portrait screen, and one on the left of a portrait screen under the panel.
  The map reports, with MapLibre's own projection, whether the selected
  station is in the free part of the map (its 13 dp ring whole, beside the
  panel, between the top controls and a *collapsed* sheet: expanding the sheet
  isn't a move of the map), on every camera stop and whenever the station or
  the free area changes; only that flag is saved. On the rebuilt screen, a
  station that was in view and isn't any more is panned in with the smallest
  move (`CameraMove.BringIntoView`), 48 dp clear of the edges and above the
  credits line and my-location button; same zoom.
  The pan moves the camera target over the ground (MapLibre's projected
  metres), not by screen pixels, so it is exact on a tilted map too: a
  screen-pixel pan moved a station only 89% of the way at 30° and 57% at 60°
  (issue #21). One the user had moved out
  of view stays out. The move is retried for 5 s as the new layout settles
  (window insets arrive a frame late; a restored app loads its prices first),
  and dropped after any user action (`AutoCamera.mark()`). It ends while the
  new map is still drawing its style (~0.7 s blank after any rotation), so no
  slide is seen. Theme and language changes rebuild the screen too: a station
  still in view doesn't move. Checked on the phone (both directions, each
  edge, light and dark, screenrecords) and on the tablet emulator.
- **Settings and About** keep their content at most 600 dp wide, centred.

### Full-screen map

The map screen has no top bar: the map runs edge to edge, under the status
bar. Settings and About keep their own top bar with Back.

- **Surfaces:** everything floating over the map (search bar, gear, date
  pill, fuel button, bottom sheet, side panel) has one background,
  `floatingSurfaceColor()`: white in the light theme, a raised dark grey in the
  dark one, whatever the map style. The sheet's shadow matches the side panel's.
- **Top controls** (`ui/map/MapTopControls.kt`): the search bar (56 dp) with
  a round settings (gear) button beside it, the date pill and the fuel button
  (48 dp). Portrait: bar and gear on the first row, pill (left) and fuel button
  (right) on the second. Wide windows: one row (bar aligned with the side
  panel, gear, pill centred in the rest, fuel button at the right end); if the
  pill and the fuel button don't fit there, they move to a second row on the
  right. In portrait a long pill text wraps beside the fuel button, which goes
  under the pill only with large text on a narrow phone (see "Station data").
- **Compass:** MapLibre's own compass is turned off (it sat under the search
  bar). While the map is rotated or tilted, a small round button with a needle
  appears above the my-location button and moves with it; tapping it turns
  the map back to north up, flat. Rotation and tilt are saved with the camera
  (`MapCamera`), so they survive a screen rebuild (rotating the phone, theme,
  language). To test without two-finger gestures (adb can't make them),
  temporarily add a `map.addOnMapLongClickListener` in `MapLibreMap.kt` that
  animates to a bearing and tilt, and long-press with
  `adb shell input swipe x y x y 800` (don't commit it).
- **Status bar:** its icons follow the map (dark icons on the light map,
  light on the dark one; the app theme while Settings or About is open), over
  a faint wash of the map's own tone so place names don't mix with the clock.
  The full-screen search is a window of its own: Material picks its icons from
  `LocalContentColor`, so that is set around the whole of it (issue #30; it
  shows with the app dark and Android light).
- **Insets:** controls and side panel keep clear of the status bar, the camera
  cutout and a side navigation bar. The fully expanded sheet stops just below
  the status bar; a tall sheet covers the credits and the my-location button
  rather than pushing them up into the controls. With nothing open, the
  credits, the my-location button and the compass stay above a navigation bar
  at the bottom (gesture bar or three buttons); a rising sheet starts to move
  them only when it reaches them, so nothing jumps. The near-me circle counts
  that lift too (issue #47).
- **Camera:** the "near me" circle and a station picked from the list are
  framed below the controls; a tapped station under the panel's place or the
  controls is panned just enough to come out.

### Tablet emulator

No tablet needed: with the SDK command-line tools,

```sh
sdkmanager "system-images;android-36;google_apis;x86_64" emulator
avdmanager create avd -n fuelup_tablet -k "system-images;android-36;google_apis;x86_64" -d pixel_tablet
emulator -avd fuelup_tablet
```

Build with `x86_64` ("Fuel choice and price colours", last paragraph). `adb emu geo fix` didn't reach the app's
location sources there; a test provider does (for a second position run only the
last command: adding the provider again loses the app's pending request):

```sh
adb shell appops set com.android.shell android:mock_location allow
for p in gps network fused; do
  adb shell cmd location providers add-test-provider $p
  adb shell cmd location providers set-test-provider-enabled $p true
  adb shell cmd location providers set-test-provider-location $p --location 43.77,11.25 --accuracy 20
done
```

### Search

The search bar at the top of the map finds **stations** (name, brand,
address, municipality, province) and **municipalities**, offline, in the data
already on the phone (`data/StationSearch.kt`). No geocoding: an address that
isn't a station's isn't found.

**Matching.** Texts and queries are cut into words the same way: lowercase,
accents removed ("forli" = "Forlì"), split at anything that isn't a letter or
digit, apostrophes included ("sant elpidio" = "Sant'Elpidio"). Dotted
abbreviations become one word ("S.S." = "ss"). Every word typed must be the
**start** of a word of the target, in any order ("eni pisa", "piag viale").
On the data side only, some words are added so the full form also matches:
a lone "S." also counts as san / santo / santa / sant ("san ilario" finds
"S.ILARIO"), words joined at an apostrophe ("denza" finds "D'ENZA"), and
V.LE / C.SO / P.ZA / P.ZZA / F.LLI as viale / corso / piazza / fratelli.
Municipalities also match written without spaces ("santelpidio", "laquila");
the province code is a word too ("san giuliano pi"). Fewer than 2 letters: no results.

**Ranking.** Up to 5 municipalities: exact name, then names starting with the
text, then all words matching; bigger towns (more stations) first. Up to 50
stations: those matching every word **in full** before those matching only the
start of a longer word ("roma": stations in Rome before "ROMAIRONE"); then
stations selling the chosen fuel; then **nearest to the user** when the
position is known (launch or "near me"), else to the centre of the map. Rows
then show the distance (whole km from 10 km).

**Place or brand?** Municipalities come first only when the query is a place:
it is a municipality's exact name ("roma", "pisa", "apiro"), or more stations
lie in the matching municipalities than carry a brand matching it. Otherwise
the stations come first and the towns follow them. On the 2 Oct 2026 data:
"eni" (Agip Eni, 3,919 stations; no town), "api" (Api-Ip, 3,686, against
Apiro and Apice), "ip" (3,700, against Gazoldo degli Ippoliti) are brands;
"san" (486 towns against 106 stations of two "San…" brands), "bar", "reggio"
are places. Worked out from the data, so no list of brands in the code.

**Speed.** Each word of the data is stored once in a sorted list, and each
station keeps its words as numbers; the words starting with what was typed are
then one range of numbers (two binary searches), so checking a station is a few
integer comparisons. The index is built in the background after the map data,
once per download; each keystroke cancels the previous search.

**Results.** A municipality shows its number of stations and the cheapest
usable price of the chosen fuel (as a cluster's "from" price: no prices to
verify, no Livigno); tapping it frames its stations and opens the area list on
that frame (see *Area list*). Stations filed under the
wrong municipality (one "PISA" station is in Capannoli, 26 km away) would zoom
the map out, so the frame leaves out those more than **5× the median distance**
from the municipality's median point **and more than 10 km** away
(`Municipality.mainStations`). Towns with fewer than 3 stations keep all of them
(no telling which one is wrong). On the published 2 Oct 2026 data this leaves
out 177 stations in 133 municipalities, at most 87 km away. These are a
different error from the stations the pipeline drops (coordinates in another
province): the province is right but the municipality is wrong (e.g. an "ALA"
(TN) station 87 km from Ala, Pisa's Capannoli one), or the station is in an
outlying part of a large town (Rome's "COIL ANZIO", 47 km out). A station of the
same province is near each of them, so the pipeline's rule can't catch them. With a 5 km
floor, real outlying parts of compact towns were cut too. Pisa: the limit is
13 km, so Tirrenia (11 km, part of Pisa) stays and Capannoli goes. A station
shows the chosen fuel's price and class, like the "near me" rows; tapping it
selects it as a marker tap would. A station that doesn't sell the chosen fuel
has no marker: it is drawn as a hollow dot inside the selection ring.

**Layout.** Portrait: the search bar across the top with the gear on its
right; below, the date pill on the left and the fuel button on the right. Open,
the search covers the screen (Material 3 `ExpandedFullScreenSearchBar`; status
bar icons follow the app theme). Wide windows: one row; the search bar is as
wide as the side panel and aligned with it, the panel opens under it, and the
results drop down under the bar (`ExpandedDockedSearchBar`, at most ⅔ of the
height) with the map still in view, **only on windows at least 480 dp tall**
(tablets, `isTallWindow()`). Landscape phones use the full-screen search as in
portrait: the dropdown fitted one result above the keyboard. Back closes the keyboard, then the search.

### Favourites

The star after a station's name (sheet or side panel) adds it to the
favourites or removes it: outline = not a favourite, filled = favourite (shape,
not only colour; ink blue like the rest of the UI, since yellow would be close
to the price colours).

**Where they show.** When the search opens with nothing typed (like Google
Maps), the favourites come first, newest first: the chosen fuel's price and
class, municipality, report age, and the distance when "near me" has found the
user (whole km from 10 km). Tapping one opens it like a search result. On the
map, a favourite's marker has a small star at its top right, in the cluster
colour (dark blue on the light map, pale blue on the dark one) with an outline
in the opposite tone, so it can't be read as a price class; none on clusters.

**Stored** (`data/Favorites.kt`) as one JSON text in their own
SharedPreferences file, `favorites`, keyed by MIMIT's station id, with the last
name, brand, municipality, coordinates and data date seen. Nothing is sent
anywhere.

**Missing stations.** A favourite that isn't in the current data stays in the
list: "not in the data since <date>" (the last data date that had it), with a
star button to remove it; tapping it shows its last known spot as a hollow
dot. MIMIT gives a station a new id when it is registered again (e.g. a new
operator), at the same spot: if a station now sits at exactly the favourite's
coordinates (`StationsFile.stationsAt`, the same lookup as the sheet's "also at
this location"), the row offers "At this spot now: <name>", which moves the
star to it, in the same place in the list.

**Backup.** Android's Auto Backup (Google Drive, at most daily, end-to-end
encrypted with the screen lock on Android 9+) and phone-to-phone transfer
include **only** `favorites.xml` (`res/xml/backup_rules.xml` for Android 11 and
older, `res/xml/data_extraction_rules.xml` for 12+). So favourites come back
after a reinstall from the Play Store or on a new phone; the cached data,
settings and language don't. An `adb install` doesn't restore by itself; to
test: `adb shell bmgr backupnow io.github.filbeq.fuelup.debug`, uninstall,
install, `adb shell bmgr restore io.github.filbeq.fuelup.debug` (needs a backup transport on
the phone). Play's Data safety form counts as "collected" only what the app
itself sends off the phone; the backup is Android's, in the user's account, so
nothing is declared.

### Municipality names

MIMIT writes municipalities in capitals; the app shows them in Italian title
case (`data/PlaceNames.kt`): every word capitalised, also after a hyphen or an
apostrophe ("L'Aquila", "Antey-Saint-André"), except linking words (di, del,
della, nell', sul, in, la, li, …) unless they start the name ("Reggio
nell'Emilia", "La Spezia"). Station names and addresses stay as MIMIT writes them.

Checked against ISTAT's list of the 7,896 municipalities (3 Oct 2026): 15 differ.
Among those in the data (9):

| The app shows | Official name |
|---|---|
| Boffalora Sopra Ticino, Castelletto Sopra Ticino | … sopra Ticino |
| Appiano / Caldaro / Salorno / Termeno sulla Strada del Vino | … sulla strada del vino |
| Trodena nel Parco Naturale | Trodena nel parco naturale |
| Morra de Sanctis | Morra De Sanctis |
| San Giorgio la Molara | San Giorgio La Molara |

Not in today's data: Cortaccia, Cortina, Magrè and Montagna sulla strada del
vino, Sotto il Monte Giovanni XXIII ("Xxiii"), San Vincenzo La Costa. "Sopra"
is capitalised in 11 official names and lowercase in 2, so the rule keeps it
capitalised. 39 names in the data are not in today's ISTAT list (merged or
renamed municipalities, e.g. "CORIGLIANO CALABRO"), so they couldn't be checked.

### Localization rules

- No user-facing text in code: every string goes in `res/values/strings.xml`
  (English) **and** `res/values-it/strings.xml` (Italian). Lint fails the build
  if a translation is missing.
- Proper names (FuelUp, OpenFreeMap, …) are marked `translatable="false"`.
- When adding a language, add `res/values-xx/`, a line in
  `res/xml/locales_config.xml` and its code in `localeFilters`
  (`app/build.gradle.kts`; the APK keeps only those languages, also for the
  libraries' texts).

## Releases

The app is published as a signed APK on
[GitHub Releases](https://github.com/filbeq/FuelUp/releases) by
[`.github/workflows/release.yml`](.github/workflows/release.yml).

### Versions

`appVersionName` at the top of `android/app/build.gradle.kts` is the only
place to change: `MAJOR.MINOR.PATCH`, numbers 0–99. The `versionCode` Android
uses to accept an update is derived from it: `MAJOR × 10000 + MINOR × 100 +
PATCH` (0.1.0 → 100, 1.2.3 → 10203), so it grows with every release. While
`MAJOR` is 0 the GitHub Release is marked as a pre-release.

- MINOR + 1, PATCH back to 0: any new user-visible feature. PATCH + 1: only bug
  fixes and/or performance improvements. MAJOR stays 0 until the owner decides
  1.0.0 (stable app, or the first Play Store release).
- Never reuse or lower a version: phones refuse to install a lower
  `versionCode` over a higher one.

### Release build

`isMinifyEnabled` and `isShrinkResources` are on: R8 removes unused code
(including everything behind `BuildConfig.DEBUG`: StrictMode, `PerfLog`) and
unused resources, and renames classes. Libraries ship their own keep rules
(kotlinx.serialization, MapLibre, AndroidX); `android/app/proguard-rules.pro`
holds only rules that a release build or a release test proved necessary, each
with its reason. R8 bugs only show in release builds: after upgrading a library,
test a release build on a phone (checklist below).

The APK carries MapLibre's native code for `arm64-v8a` and `armeabi-v7a`
(~25 MB): every real phone, including budget phones with a 32-bit Android.
x86/x86_64 (emulators, Chromebooks) are left out: +26 MB.

Debug builds install as a separate app, **FuelUp Dev**
(`io.github.filbeq.fuelup.debug`), so the release app and its data are never
touched by testing.

### Signing key

Every release must be signed with the **same key**, forever: Android installs
an update only if its signature matches the installed app. Create it once:

```sh
mkdir -p ~/fuelup-keys
keytool -genkeypair -v -keystore ~/fuelup-keys/fuelup-release.jks \
  -storetype PKCS12 -alias fuelup -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=filbeq"
```

`keytool` (part of the JDK; Android Studio's is in `jbr/bin/`) asks for a
password; with PKCS12 the key uses the same password as the keystore.

**Back up** the file `fuelup-release.jks` **and** its password, in two places
off this computer (e.g. a password manager entry with the file attached, plus
an encrypted USB stick). The alias is `fuelup`. If the key is lost, no update
can be installed over existing installs (users must uninstall, losing their
favourites); if it leaks, someone else can sign "updates". Never put it in the
repository (`*.jks` and `keystore.properties` are git-ignored).

To build a signed release locally, create `android/keystore.properties`
(git-ignored) pointing to the key outside the repository:

```properties
storeFile=/home/<you>/fuelup-keys/fuelup-release.jks
storePassword=<password>
keyAlias=fuelup
```

then `./gradlew assembleRelease` → `android/app/build/outputs/apk/release/app-release.apk`
(without `keystore.properties`: `app-release-unsigned.apk`). Check it with
`$ANDROID_HOME/build-tools/<version>/apksigner verify --print-certs <apk>`.
CI reads the same values from environment variables (`RELEASE_KEYSTORE_FILE`,
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`).

### Repository secrets

On GitHub: repository → **Settings** → **Secrets and variables** → **Actions**
→ **New repository secret**, three times:

| Name | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | the key file as text: `base64 -w0 ~/fuelup-keys/fuelup-release.jks` (copy the whole output) |
| `RELEASE_KEYSTORE_PASSWORD` | the keystore password |
| `RELEASE_KEY_ALIAS` | `fuelup` |

Secrets can't be read back, only replaced. Workflows triggered by pull
requests from forks don't receive them.

**Dry run:** Actions → Release → **Run workflow** builds and signs the APK and
keeps it as a workflow artifact (7 days) without publishing anything. Its
signing-certificate SHA-256 (in the log) must match the local build's.

### Publishing a release

1. Bump `appVersionName` in `android/app/build.gradle.kts`.
2. Write `release-notes/<version>.md` (user-facing: what changed). The
   workflow appends install instructions, the APK's SHA-256 and the signing
   certificate's SHA-256.
3. Test a release build on a phone (below), commit, push, wait for CI.
4. Tag and push the tag: `git tag v<version> && git push origin v<version>`.
5. The workflow checks that the tag matches `appVersionName`, runs tests and
   lint, builds and signs the APK and creates the Release with
   `FuelUp-<version>.apk` and `mapping-<version>.txt` (R8's renaming map, to
   decode stack traces from crash reports with `retrace`).

### Release test checklist

Install the signed release APK (`adb install -r <apk>`) and check, with
`adb logcat -b crash` open: first start without cache (download, map, date);
restart from cache; every fuel and self/served, choice kept after restart;
station sheet (expand, Navigate, "Also at this location"); search (town,
station, brand); favourites (star, list, map star, kept after restart); near
me (permission, radius, sort, opening on the position at the next start);
Settings (theme, map style, language, Update data now, replay the tutorial); after
a new release, the update notice on the version before it; About; rotation and
side panel; compass; process death on Settings (Home, `adb shell am kill
io.github.filbeq.fuelup`, reopen: Settings is back; check the screen before
the kill, a Back too many leaves the app and the test proves nothing); offline
start.

Near me on three screens, on an emulator with a made-up position: the circle
whole, above the credits and clear of the location button. 393 × 785 dp with
three buttons (also at 130% font: the list opens on its header, without going
up and down), 360 × 640 dp, and 393 × 873 dp with no bar (API 36 can't hide its
gesture bar: use that). `adb shell wm size 1080x2160` with `wm density 440`,
`1080x1920` with `480`, `1080x2400` with `440`; the bar with `adb shell cmd
overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton`
(or `.gestural`). With `-gpu host` the emulator may crash after a few size changes:
start it again.

Start and reopen the app as its icon does, or Android stacks a second copy of
the screen and Settings seems lost after the kill:
`adb shell am start -a android.intent.action.MAIN -c
android.intent.category.LAUNCHER -f 0x10200000 -n
io.github.filbeq.fuelup/.MainActivity`. To repeat an update test,
`adb install -r -d <older apk>` went back from 0.4.0 to 0.3.1 with the data
kept (Redmi, Android 11): only when the owner asks. Compass: needs fingers.

Done for 0.4.0 on the tablet emulator (2026-12-22): one tutorial replay from
Settings in landscape (skipped when #25 was done): stays in landscape, all six
pages, "Close" → Settings, near me → the map.

### Before the Play Store

- **Name and package stay** (owner's decision, 2026-12-12): "FuelUp" and
  `io.github.filbeq.fuelup` (applicationId and Kotlin package) on the Play
  Store too. The other "FuelUp" there (`com.takeapp.fuelup`) is a fuel
  log/consumption tracker, a different purpose; a new applicationId would be
  a new app for Android (no update over the installed release, favourites
  lost). Before publishing: check the EU trademark databases (TMview/EUIPO)
  for "FuelUp"; the store listing must make the purpose (fuel prices map)
  clear. For Play to update a GitHub install, Play App Signing must use our
  own release key (signatures must match), which means uploading the private
  release key to Google (decide when publishing).
- Privacy policy URL (required for every app; the README's privacy section
  can become a page on GitHub Pages); Data safety form: nothing collected.
- Build with `-PupdateCheck=false` (no update notice from GitHub).
- Release signing (keystore kept out of git), release build check on all
  ABIs, store listing, screenshots, IODL 2.0 attribution in the listing.
- No background-location declaration is needed; location never leaves the phone,
  so the Data safety form declares nothing collected. The same holds for the
  backup of the favourites (Android's, not the app's): recheck Google's wording
  when filling the form in.

## History

What each step and release brought, and what was checked. Open work is on
[GitHub](https://github.com/filbeq/FuelUp/issues), in issues and milestones.
An idea with no issue yet: price history.

### Steps

1. Pipeline script producing clean JSON locally, with tests.
2. GitHub Action + GitHub Pages publishing.
3. Android skeleton: builds, runs, shows a MapLibre map (OpenFreeMap), i18n set
   up.
4. Load JSON, show clustered station markers (MapLibre GeoJSON clustering). Map
   labels follow the app language (`name:it` / `name:en`), falling back to the
   local name (`name`).
5. Station detail: prices per fuel, self/served, last update date.
6. Fuel filter + marker colors by relative price (cheap → expensive).
   - **6b** Settings screen (theme, map style, language incl. Android < 13) and
     a readable dark map style (fiord); Navigation 3 for map, settings and
     About.
   - **6c** UI fixes: settings switches + language dropdown, smaller translucent
     clusters sized by count, "Ink blue" palette (no green/orange/red in the
     UI).
   - **6d** Map fixes: drop stations placed in another province (pipeline), link
     stations at the same spot, cluster count + "from" price pill.
7. "Near me" with location permission: my-location button, accuracy disc,
   cheapest-nearby list (5/10/20 km, price/distance).
8. In parts:
   - 8.1: map kept alive across screens (no reload after Settings/About); camera
     stays put across rotation (no jump back to an old "near me" circle).
   - 8.2: fuel selector button + bottom sheet with coloured fuel tiles and
     legend, regular-size location FAB, "Update data now" in Settings.
   - 8.3: side panel on wide windows (landscape phones, tablets); checked on the
     phone and a Pixel Tablet emulator, incl. screenrecord of panel open/close
     and rotations.
   - 8.4: full-screen map, floating gear, status bar icons + scrim following the
     map; checked on the phone (light/dark map, portrait/landscape,
     screenrecords) and the tablet emulator.
   - 8.5: search (stations, municipalities) with a search bar on top of the map,
     municipality names in title case; checked on the phone (portrait/landscape,
     light/dark map, near-me interplay, screenrecord).
   - 8.6: favourite stations (star, empty-search list, map mark, re-registered
     stations, backup of the favourites file only); checked on the phone
     (light/dark map, landscape, near-me distances, faked missing and
     re-registered favourites). Backup restore itself untested (needs a Play
     Store install or `bmgr`).
   - 8.7: Navigate in the collapsed sheet, launch on the user's position, sheet
     shadow, one floating surface colour, brand searches by distance; checked on
     the phone (light/dark, landscape, launch logs) and the tablet emulator (no
     permission: no dialog at launch). The > 500 m re-frame path is unit-tested
     only (on the phone the fresh fix matched the last-known one).
   - 8.8: own compass button; checked on the phone in portrait and landscape.
   - 8.9 (issue #1): area list; checked on the phone (town search, Search this
     area, near me → area, fuel change, row → Back, landscape panel, dark; "zoom
     in" + auto-fill with a temporary 10 km limit, adb can't pinch).
   - 8.10 (issue #2): data date label; checked on the phone (after midnight, and
     "ieri" / late with a shifted test clock; About).
   - Publishing made robust: every 2 h with skip-if-unchanged, plus a staleness
     alarm (`check-data.yml`); both verified on GitHub on 2026-10-03 (replaced
     by the lean publish workflow on 2026-10-22).
9. First GitHub pre-release, 0.1.0: release build, signing, release workflow,
   licence, README done; release build tested on the phone on 2026-10-03
   ("Release test checklist" passed, no crash; R8 needed no keep rules; compass
   untested, adb can't rotate the map). Found and fixed on the way: black search
   results in the dark theme, library pseudo-locale texts. v0.1.0 published on
   2026-10-03 by the release workflow.

### Release log

Release 0.2.0 (2026-10-08): area list (8.9) and data date label (8.10);
tag `v0.2.0`, GitHub pre-release by the workflow, signed with the same
certificate as 0.1.0 (`a518a687…`). Installed with `adb install -r` over the
owner's 0.1.0 on the phone: an update (firstInstallTime kept), no crash;
fuel choice, theme, near-me radius/sort and cached prices kept (checked on
screen; the release app had no favourites, so their survival is untested).
Same day GitHub dropped every scheduled publish run after 00:58 UTC: the app
rightly showed "Aggiornamento in ritardo" at 14:28; needs a manual run of
"Publish fuel data" (Actions tab).

Release 0.3.1 (2026-12-13): start-up fixes (issues #9, #10, #11), shorter
pill texts, a failed check explained in Settings; #12 closed as not planned.
Tag `v0.3.1`, GitHub pre-release by the workflow, same certificate
(`a518a687…`). On 2026-12-14 the published APK was installed with
`adb install -r` over the owner's 0.3.0: an update (firstInstallTime kept);
favourites, fuel choice, theme, map style, language, near-me radius/sort and
cached prices kept (same screens before and after). Release checklist passed,
no crash. Not tested: first start without cache (would clear the owner's
data), permission request (already granted), compass (adb can't rotate the
map). Offline start was tested with mobile data off (Wi-Fi was already off),
not airplane mode. Found, both already in 0.3.0 (from the code): #15, #16.

Release 0.4.0 (2026-12-22): #7, #13, #15–#21, #25, #26, map credits
kept above the navigation bar, README rewritten with screenshots. Tag `v0.4.0`,
GitHub pre-release by the workflow, same certificate (`a518a687…`). Update over
the published 0.3.1 tested on an API 36 emulator with the signed dry-run APK
(ARM code translated; every file inside is identical to the published APK's):
favourite, fuel, theme and cached prices kept, no tutorial, no
crash. On 2026-12-23 the release checklist was done on the owner's phone with
the published APK, no crash: update over 0.3.1 (firstInstallTime, a favourite,
fuel, theme, map style, language, radius, order and prices kept, no tutorial),
then every item of "Release test checklist", compass and tilt
by the owner's fingers. The day's prices had come straight from MIMIT. Found,
fixed in 0.4.1: #29 (a list at its top hides better stations when it is re-ordered)
and #30 (dark status bar icons on the dark search screen, also in 0.3.1).
Not verified on the release app: first start without prices and refusing the
location permission (would touch the owner's data; done with FuelUp Dev);
the update notice (0.4.0 is the newest, so the check only had to stay silent,
and it did); a first download straight from MIMIT; Play Protect's wording.
The favourite of 14 Dec was missing before this test: no code path removes one
by itself, and the update kept one, so it counts as removed by hand or kept in
FuelUp Dev.

Release 0.4.1 (2026-12-23, bug fixes only): #29–#38 and #40. Tag `v0.4.1`,
GitHub pre-release by the workflow, same certificate (`a518a687…`). Before the
tag: the measure build (R8) tried on the phone as FuelUp Dev, no crash; update
over the published 0.4.0 on a temporary API 36 emulator with the signed dry-run
APK (every file inside identical to the published APK's): favourite, fuel, theme
and prices kept, no crash. The release checklist was not repeated on the
published APK. To confirm by the owner: the real update notice on the 0.4.0 of
the phone (left there on purpose), then the update itself.
Checked with failing-first unit tests (not #29's scroll, #30, #35, #37: no UI
tests), on the phone and on an API 36 emulator. #35 was reproduced only with the
animation slowed down; #34 can't be provoked on a device.

### Checks per issue

What the topic sections above don't say:

- #7: phones on 0.3.1 or older have no check: the first notice users can see is
  for the version after 0.4.0.
- #15: checked on the phone with the test server and with Wi-Fi and mobile data
  off (Settings on a first run while offline: unit-tested only).
- #16: checked on the phone (both directions, each edge, light and dark, panned
  away, theme change, screenrecords) and the tablet emulator. A user action in
  the ~70 ms before the move can't be made on the phone (the system's rotation
  animation takes the touches): unit-tested only.
- #17: checked on the phone with a delayed download (launch fix, location
  button, rotation, drag during the animation), and by hand with pinch,
  two-finger rotate, tilt and double-tap-and-drag. The re-frame after a fresher
  launch fix: checked on the emulator with #26.
- #18: MIMIT as fallback when the published copy fails, and no more crash on an
  impossible data date. Checked on the phone with the test server (each failure,
  and the real MIMIT over Wi-Fi).
- #19: checked on the phone with the test server (grant before and after the
  data, drag before the data → "Search this area", location button after "Inizia
  ora", refusal, already granted, landscape panel) and TalkBack with the owner.
- #20: it also affected town searches on a fresh start and after near me, not
  only the first download. Checked on the phone with the test server (old and
  new build, same steps); wide layout in phone landscape only.
- #21: checked on the phone (45°/30° through both rotations and a theme change,
  compass reset, station brought into view and `Reveal` at 60°, flat map as
  before; a language change not tried).
- #26: checked on the phone (radius in each position, 0/1 station, turned map,
  dark, landscape, 130% font, first download with the test server, station
  picked while the circle waits, recordings frame by frame; gestures tried by
  the owner) and the emulator (360 × 640 dp, tablet, fresh fix 4 km away).
- #4: the "Ministry only answers from Italy" note was checked with the test
  server only (#15), not on a real non-Italian network.
