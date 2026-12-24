# Fuel Price Map — Project Guide

Android app showing Italian fuel station prices on a map, built on the MIMIT
"Osservaprezzi Carburanti" open data. Personal use first, Play Store later:
build everything as if it will be published.

The owner is not an Android developer. Prefer simple, conventional solutions
over clever ones, explain non-obvious decisions briefly, and keep every change
small enough to be tested on a real phone before moving on.

Whenever a rule filters data or what the UI shows (cleaning, fuel choice,
ranking, search), count what it leaves out entirely and look at a few
examples before accepting it. #23 came from a step-6 filter ("standard
product per type") whose exclusions were never counted: stations selling
diesel only as HVO or another non-standard product were hidden.

## Repository & git workflow

- Monorepo on GitHub:
  ```
  /pipeline    Python freshness alarm; docs of cleaning rules + JSON format
  /android     Android app (Kotlin + Jetpack Compose); data pipeline in
               android/core (cleaning, shared with the app) + android/cli
  /.github     GitHub Actions workflows
  /release-notes  user-facing notes per app version (X.Y.Z.md)
  ```
- Commits: small and atomic, one logical change each. Messages in English,
  imperative mood, short subject line (≤ 60 chars), Conventional Commits prefix:
  `feat:`, `fix:`, `refactor:`, `chore:`, `docs:`, `test:`, `ci:`.
  Example: `feat(android): cluster station markers on map`.
- The commit that completes an issue says "Fixes #N" in its body.
- Docs: `README.md` is for users of the app (what it does, data notice,
  privacy, credits); developer instructions go in `DEVELOPMENT.md`.
- Never commit secrets (API keys, keystores, `local.properties`). Keep
  `.gitignore` up to date for both Python and Android/Gradle.
- Never post personal data or outgoing-mail text on GitHub (issues, comments,
  PRs, commits, files): no real name, contact details or email drafts. Keep
  drafts as local files outside the repo for the owner. Use the handle
  filbeq.
- All code, identifiers, comments, docs and commit messages in English.

## Data source (MIMIT open data)

- Two daily CSV files (URLs verified on the dataset page on 2026-10-01):
  - prices: `https://www.mimit.gov.it/images/exportCSV/prezzo_alle_8.csv`
  - stations: `https://www.mimit.gov.it/images/exportCSV/anagrafica_impianti_attivi.csv`
  - dataset page: https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti
  - metadata PDF: `Metadati_prezzi_carburanti_20260128.pdf`, linked from the
    dataset page: file dated 28 Jan 2026, format **in force since 10 Feb 2026**
    (as the dataset page states)
- **From 16 Oct to 3 Dec 2026 MIMIT answered only Italian IP addresses**
  (issue #4): from anywhere else, including GitHub's runners and other EU
  countries, the connection timed out, and the published copy stayed at
  15 Oct. Since 3 Dec GitHub's runners reach MIMIT again (55 of 60 checks on
  6–20 Dec; the rest timed out); other countries not checked. The app still
  downloads MIMIT directly, with FuelUp's published copy (GitHub Pages) as
  the fallback. The MIMIT email is not needed for now (draft kept locally,
  never on GitHub).
- Reporting rule (MIMIT, legal basis art. 51 L. 99/2009): operators report
  prices **weekly, and whenever a price rises or falls**. A price not
  re-reported for days is usually just unchanged: show its age neutrally,
  never as a warning. The pipeline's 8-day cut-off = one week + margin.
- Prices are those in force at **08:00 (Italian time) on the date in the
  `Estrazione del YYYY-MM-DD` header line**; the files are published the next
  morning. Always take the data date from the file, never from "today". It is
  NOT real time; the app must always show the data date clearly.
- Units: € per **litre** for petrol, diesel and LPG; € per **kg** for methane
  (CNG, incl. L-GNC) and LNG. Never assume €/l: every fuel carries its unit.
- Format (verified against the real files on 2026-10-01):
  - UTF-8 without BOM, LF line endings, field separator `|`, no quoting
  - line 1: `Estrazione del YYYY-MM-DD`; line 2: column names
  - prices: `idImpianto|descCarburante|prezzo|isSelf|dtComu` (~93k rows)
    - `prezzo`: dot decimal, 3 decimals (`2.049`)
    - `isSelf`: `1` self-service, `0` served
    - `dtComu`: `DD/MM/YYYY HH:MM:SS`, Italian local time (Europe/Rome)
  - stations: `idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine` (~24k rows)
    - `Tipo Impianto`: `Stradale` or `Autostradale` (motorway)
    - coordinates: decimal degrees, up to 15 decimals; entered voluntarily by
      operators and "not always verified" (metadata PDF)
- Known quirks (all seen in real data) — the parser must be defensive and log
  what it drops:
  - extra `|` inside fields (~110 station rows): a junk
    ` | gestori.prezzibenzina.it` suffix in the station name (once also in
    Gestore). Real separators can have spaces on both sides, so never split on
    `" | "`; rebuild the row using `Tipo Impianto` as an anchor.
  - tabs inside names/addresses; leading/trailing and double spaces everywhere;
    some empty station names
  - empty coordinates (with empty name) and coordinates padded with spaces;
    zero/out-of-Italy coordinates are possible, handle them too
  - coordinates copied from another registration (e.g. "8144 SORRENTO" drawn
    on top of a Ventimiglia station): the pipeline drops a station whose
    nearest same-province station is > 25 km away while another province's is
    over 3× closer (islands pass: nothing else is near them). The count
    varies by day: ~25 in Oct 2026, 40 on the data of 2026-12-20.
  - ~140 sites with two registrations at identical coordinates (often the same
    name, e.g. Sarni motorway areas with a separate diesel listing): both are
    kept; the station sheet links the other one ("Also at this location").
  - stale prices, some from 2013: drop prices older than 8 days. `dtComu` a few
    minutes after 08:00 of the data date is normal (extraction lag).
  - typo prices such as `0.100` or `8.888`: drop via per-fuel plausible bounds
  - ~60 distinct fuel names: the standard ones (Benzina, Gasolio, GPL, Metano,
    GNL, L-GNC) plus branded/"speciale" products, with case variants
    (`Gasolio artico` / `Gasolio Artico`, `F101` / `F-101`)
  - ~2.3k stations have no price at all
  - `Gestore` is often a person's name (sole traders): do not publish it
- License IODL 2.0: reuse and commercial use allowed, attribution mandatory.
  The app must show: "Fonte dati: Ministero delle Imprese e del Made in Italy —
  Osservaprezzi Carburanti" (localized), and state it is not an official app.

## Pipeline (/pipeline)

- Since 22 Oct 2026 (issue #4 step 5) the pipeline is Kotlin: cleaning in
  `android/core` (plain JVM, no dependencies, also used by the app), command
  line `fuel-data` in `android/cli` (from `android/`: `./gradlew :core:test
  :cli:installDist`, then `cli/build/install/fuel-data/bin/fuel-data`, or
  `--prices/--stations` on CSVs). Lines are split on `|` by hand (no
  quoting). The Python cleaning was removed after identical output on 182
  archive days; only `pipeline/fuel_pipeline/freshness.py` (monitoring,
  Python 3.12 stdlib) stays, run from `pipeline/`: `python3 -m unittest`.
- Before any data analysis, rebuild `out/` from current code (the CLI) or use
  the published `stations.json`; never a stale `out/` (git-ignored, rebuilt
  only by hand). A stale one once showed stations the pipeline already drops.
  JSON format and cleaning rules are documented in `pipeline/README.md`.
- Steps: download → parse both files → join on `idImpianto` → normalize fuel
  types → emit one compact JSON (plus a small `meta.json` with data date and
  schema version).
- Normalize `descCarburante` into a fixed enum: `PETROL`, `DIESEL`, `LPG`,
  `CNG`, `LNG`, `OTHER`; keep the original name for display of special fuels.
  Each fuel also has a unit (`L`/`KG`) and a `std` flag (standard fuel vs
  branded/special product). HVO products count as `DIESEL` (non-standard);
  `F101`/`F-101` stay `OTHER` until their fuel kind is confirmed.
- Times are compared in UTC (Python ignores UTC offsets when comparing
  datetimes that share a tzinfo, which breaks across DST changes).
- Refuse to write output when the data looks broken (different extraction
  dates, >10% of rows dropped, too few stations/prices), so a bad upstream
  file is never published.
- Unit tests with fixture rows that reproduce the real quirks
  (`android/core/src/test/resources/fixtures/`).
- Publishing (`.github/workflows/publish-data.yml`, lean since 22 Oct 2026):
  jobs check → build (`:core:test`, CLI) → deploy to Pages via
  `actions/deploy-pages` (never commit daily data to `main`) → alarm →
  resumed. Crons 07:10, 08:40, 10:10, 13:10 UTC: GitHub starts scheduled runs
  late (Oct 2026: ~5 h, ~half dropped; 6–20 Dec 2026: 5–21 h, none dropped,
  so the copy of day D went online 5.4–20 h after MIMIT's file, between
  ~14:10 Italian time on D+1 and ~04:30 on D+2); 13:10 is after the 14:00
  Italian deadline in both DST states. `check` (`freshness needs-publish`)
  skips the build when MIMIT's `Estrazione del` date equals the published `dataDate`, and when
  MIMIT is unreachable (green, warning; every run during the Oct–Dec block,
  occasional timeouts since). Backoff: MIMIT
  reachable but published data older than the day before yesterday (`stale`)
  → only the first scheduled run that starts each day builds (earlier runs
  read with `gh run list`), one failure email a day. `resumed`: after a
  stale gap, a successful deploy comments on issue #4 (notifies the owner).
  Manual run always builds; input `dry_run_published_date` = alarm only.
- Freshness alarm (`alarm` job, merged from the deleted `check-data.yml`):
  fails, so GitHub emails the owner, when MIMIT is reachable and has had newer
  prices for > 3 h, or yesterday's prices aren't published by 14:00 Italian
  time. Not after a successful deploy (Pages may serve the old meta.json for
  minutes), not in backed-off runs; MIMIT unreachable is never a failure.
  README badge = last scheduled publish run. Email table: DEVELOPMENT.md
  "Freshness alarm". Known gap: a day with every scheduled run dropped emails
  nothing.
- Version the JSON schema; the app must reject unknown major versions gracefully.
- CI (`.github/workflows/ci.yml`): pushes to `main` and PRs changing
  `android/**`, `pipeline/**` or `ci.yml`, never `.md`-only (docs commits run
  nothing); manual run possible; concurrency cancels superseded runs; Gradle
  cache via `setup-gradle`. Jobs: freshness tests, and `./gradlew test lint
  assembleRelease` (unsigned, catches R8 failures). Contract: the `:core`
  golden test `BuildTest.outputMatchesTheAppFixture` (regenerate the app
  fixture with `./gradlew :core:test -PupdateAppFixture`); the publish build
  runs it too. Code coverage (Kover, only with `-Pcoverage`, no thresholds):
  `.github/workflows/coverage.yml`, on `v*` tags and by hand; see
  DEVELOPMENT.md "Code coverage".

## Android app (/android)

- Kotlin, Jetpack Compose, Material 3, single-activity, MVVM
  (ViewModel + StateFlow). Package `io.github.filbeq.fuelup`, app name FuelUp.
  Debug builds: id `io.github.filbeq.fuelup.debug`, name "FuelUp Dev", "DEV"
  badge on the icon (`src/debug/res`), installed next to the release app.
- Toolchain: AGP 9 (Kotlin is built in: do not apply `org.jetbrains.kotlin.android`),
  Compose compiler plugin matching the Kotlin version, version catalog in
  `gradle/libs.versions.toml`. minSdk 26, targetSdk 36, compileSdk 37 (required
  by current AndroidX). Open/build the `android/` folder, not the repo root.
- Navigation (step 6b): Navigation 3 (`androidx.navigation3`). The back stack
  is a saved list of `@Serializable` screens (`MapRoute`, `SettingsRoute`,
  `AboutRoute`, `TutorialRoute`) in `ui/FuelUpApp.kt`; system Back pops it. The map's ViewModel,
  camera and selected station live above the navigation, so they survive other
  screens. The station sheet is part of the map screen and gets Back first.
- Map kept alive (step 8.1): `MapScreen` is composed outside `NavDisplay`,
  underneath it; the `MapRoute` entry is an empty placeholder and other screens
  are drawn over the map, so Back never rebuilds the MapView (was ~1.3 s of
  style + data reload). While covered (`covered` = back-stack top isn't the
  map) the map's Back handler is off and its semantics are cleared (TalkBack).
  The MapView is **not** paused while covered: MapLibre draws only on change
  (CPU ~0% behind Settings), and pausing it flashed dark on Back after the app
  had been in the background (seen in a screen recording).
- Settings (step 6b, controls 6c): gear button top right → Settings → About,
  and "Rivedi il tutorial" (#25).
  Theme: switch "follow system theme" + "dark theme" (enabled only when the
  first is off); map style: "automatic map style" + "dark map", same pattern.
  Turning an automatic switch off keeps what is on screen (no flip). Language:
  dropdown (system / Italiano / English).
  Theme and map style saved in SharedPreferences (`AppSettingsStore`, same file
  as the fuel choice); the saved theme is applied before the first frame,
  and `SettingsViewModel` reads the settings when it is created (not in a
  coroutine), so the map's first style is the saved one (issue #9).
- AppCompat (step 6b): `MainActivity` is an `AppCompatActivity` with an
  AppCompat DayNight window theme, so `AppCompatDelegate` can switch the app
  language (`setApplicationLocales`, stored by AppCompat's
  `AppLocalesMetadataHolderService` on Android < 13 and by the system on 13+,
  in sync with the system per-app picker) and light/dark
  (`setDefaultNightMode`). Compose and Material 3 are unaffected.
- Wide layout (step 8.3): when the window is >= 600 dp wide (Material width
  class medium+, `isWideWindow()` in `ui/WindowSize.kt`, needs
  `material3-adaptive`), the station details and the near-me list are a side
  panel (`ui/map/SidePanel.kt`) instead of the bottom sheet: left, 360 dp
  (320 tried on the phone in landscape: rows wrapped, fewer fitted), floating
  over the full-size map, height follows content (minimised list = header
  card), × in each header (= Back). Width decides, not orientation; portrait
  phones keep the sheet unchanged. Back: station → list → closed. Camera moves
  take the panel into account (`leftPx`; `CameraMove.Reveal` pans a tapped
  station out from under it). Credits move right of the panel; the date pill
  centres in the free map. Rotation keeps content, scroll and minimised state;
  the sheet's state is built from MapScreen's saved `sheetExpanded` (not the
  sheet's own saver, which restored stale values after a stay in landscape);
  a scrolled panel comes back as an expanded sheet. A selected station that was
  in the free map before a rotation is panned back into view after it, smallest
  move, same zoom (issue #16, DEVELOPMENT.md "Wide screens"); one the user had
  moved away stays away. Settings/About content is
  capped at 600 dp, centred (`Modifier.readableWidth()`).
  MapLibre gotchas found here: a circle fit leaves camera padding behind (so
  `Show` sets its padding explicitly), and `scrollBy` doesn't end in a
  camera-idle event (the camera saved for rotation misses it): use
  `animateCamera`.
- Full-screen map (step 8.4): no top bar on the map screen (Settings and About
  keep theirs, with Back); the map runs edge to edge under the status bar.
  Top controls (`ui/map/MapTopControls.kt`): since step 8.5 the search bar
  with the gear beside it, then date pill and fuel button (see "Search").
  Status bar: icons follow the map's darkness (app
  theme while Settings/About is on top) over a faint scrim in the map's tone;
  icon colour alone was tried, place names clashed with the clock. Insets:
  controls and side panel use `safeDrawing` (status bar, cutout, side
  navigation bar); the expanded sheet stops 8 dp below the status bar; a tall
  sheet covers the credits and location button instead of lifting them into
  the controls; with nothing open they and the compass clear a bottom
  navigation bar (lift = max of sheet and bar). Camera moves take `topControlsPx` (status bar included);
  `Reveal` also moves a tapped station down out from under the controls.
  A plain `Box` replaced the wide layout's `Scaffold`: Material text colour
  must then be set explicitly on translucent surfaces (`contentColor`).
- Search (step 8.5): offline, over the data on the phone (no geocoding):
  stations by name/brand/address/municipality/province, and municipalities
  (`data/StationSearch.kt`, rules in DEVELOPMENT.md "Search"). Every typed
  word must start a word of the target; case/accents/apostrophes ignored;
  "S." = San/Santo/Santa/Sant' (added on the data side only). Ranking
  (step 8.7): ≤ 5 municipalities (exact, prefix, words; bigger first) and
  ≤ 50 stations (whole-word matches before prefix-only; then sellers of the
  chosen fuel; then nearest to the user's position, else the map centre).
  Municipalities come first only for a place: exact municipality name, or
  more stations in the matching towns than carry a matching brand ("san",
  "reggio": places; "eni", "api", "ip": brands, towns listed after the
  stations). Rows show the distance when the position is known (whole km
  from 10 km).
  Index: sorted vocabulary + word ids per station, built in the background
  once per download (~1 s, +5 MB); a keystroke costs 4–10 ms (≤ 70 ms for
  2 letters). UI: Material 3 `SearchBar` + `ExpandedFullScreenSearchBar`;
  `ExpandedDockedSearchBar` only when wide and >= 480 dp tall (tablets:
  the dropdown fitted one result above the keyboard on a landscape phone). Portrait: bar +
  gear, then date pill (left) + fuel button (right). Wide: one row, bar
  360 dp aligned with the side panel, which opens under it; gear, pill
  centred in the rest, fuel button at the right. A municipality result leaves
  a selected station and frames its stations (`CameraMove.FitPoints`),
  leaving out misfiled ones (> 5× median distance from the median point and
  > 10 km; towns with < 3 stations keep all: `Municipality.mainStations`)
  and opens the area list on that frame (see "Area list"); a
  station result selects it and shows it (`CameraMove.Show`, after the sheet
  settles). A selected station without a marker (doesn't sell the chosen
  fuel) gets a hollow dot inside the ring (own one-point source).
  Full-screen search: status bar icons follow the app theme.
  The stations dropped for misplaced coordinates (~25–40 a day) are not searchable
  (owner's choice for now; adding them = new optional `unlocated` key, no
  schema bump, fixture regenerated).
- Area list (step 8.9, issue #1): the near-me list (`NearbyList` + an
  `AreaListInfo`) for a part of the map (`data/MapArea.kt`: four corners of
  the free area above a collapsed list / beside the panel, Mercator
  point-in-quad). Opened by a municipality search ("Around Pisa (PI)": nearby
  towns' stations in the frame are listed, so never just the town's name) or
  "Search this area" ("In this area"). Never changes live: a user move (drag,
  pinch, cluster tap) with a list open (area, or near me located, also
  minimised) shows the button above the list, level with the FAB (wide: centred
  in the free map). Limit: area's longer side ≤ 80 km (`MAX_SIDE_KM`), a size
  not a zoom (Rome frames at z8.8; tablets); larger → "zoom in to see prices",
  fills in by itself once small enough. Header: no radius chips, sort switch on
  its own line; "distances from the centre of the area" when no position and
  Distance order. Rows: municipality + distance when known. Exclusive with near
  me; FAB switches back; the launch fix doesn't replace an open area list.
  The area is read from the map when needed (`MapViewport`), never kept from
  a camera stop, and once more after a new list is laid out (issue #20).
  Measurements and test tips in DEVELOPMENT.md "Area list".
- Favourites (step 8.6): star (`IconToggleButton`, outline/filled, ink blue,
  never yellow) after the station name in the sheet/panel. Listed when the
  search opens with an empty query, above the hint (`ui/map/FavoritesList.kt`),
  newest first: chosen fuel's price + class, municipality, report age, distance
  when "near me" has a position (whole km from 10 km). Stored as JSON in their
  own SharedPreferences file `favorites` (`data/Favorites.kt`), keyed by station
  id, with last-seen labels, coordinates and `lastSeen` data date. A favourite
  missing from the data is never removed by itself: "not in the data since
  <date>", a star button to remove it, a tap shows its last spot (hollow dot,
  the off-map source); if a station now sits at exactly its coordinates
  (MIMIT re-registered it under a new id), "At this spot now: <name>" moves the
  star to it in place (`Favorites.successor`/`replace`, same-location lookup
  `StationsFile.stationsAt`). Map: a small star at the marker's top right, in
  the cluster colour with an opposite-tone outline (`StationLayers.setFavorites`,
  filter on the station source, above the selection ring); none on clusters.
  Recently viewed stations: not done (owner's choice, could be a later step).
- Backup (step 8.6): Android Auto Backup and device transfer include **only**
  `sharedpref/favorites.xml` (`res/xml/backup_rules.xml` for Android ≤ 11,
  `data_extraction_rules.xml` for 12+); cache, settings and language stay out.
  The app never sends or reads the backup (Android does, in the user's Google
  account), so the Data safety form still declares nothing collected; recheck
  Google's wording when filling it in.
- Municipality names: shown in Italian title case everywhere
  (`data/PlaceNames.kt`, "Reggio nell'Emilia"); station names and addresses
  as MIMIT writes them. 9 names in the data differ from ISTAT's spelling,
  listed in DEVELOPMENT.md; no hard-coded exceptions.
- Station sheet: our own non-modal `ui/map/MapSheet.kt` (issue #26; replaced
  `BottomSheetScaffold`, which has no header position; same look, station rule
  copied from Material; map stays interactive). Settling rules and thresholds
  only in `SheetSettle` (kept by the owner after trying them); why and rules in
  DEVELOPMENT.md "Sheet behaviour". Collapsed = name + main prices, with Navigate on the price's line (step
  8.7), expanded = details. Back: expanded →
  collapsed → closed. "Navigate" uses a `geo:` intent (any navigation app,
  no Google dependency). Stations at identical coordinates link to each
  other in the collapsed sheet (their markers overlap).
- Fuel filter (step 6): standard product per type; Self/Servito only for petrol
  and diesel (LPG/methane/LNG are ~90–97% served-only); stations not selling the
  choice are hidden (not greyed); choice saved in SharedPreferences, read when
  `MapViewModel` is created (`startState`, not in its start-up coroutine), so
  the fuel button's first frame is the saved choice and the start-up ranks
  prices once, for it (issue #11). A fuel picked before the cache is ready
  stays (issue #10): the start-up updates the state, never replaces it, and
  ranks again for the new fuel. `MapViewModel` takes its stores, dispatcher
  and scope in the constructor (built by `MapViewModel.Factory`), so
  `MapViewModelTest` tests the ViewModel itself on the JVM.
- Fuel selector (step 8.2): one floating button on the right of the map, under
  the gear or beside it (step 8.4; like Google Maps' map-type button), always showing the
  current choice ("Gasolio · Self"). It opens a modal bottom sheet: fuel chips,
  Self/Servito, and the price legend with a meaning per class (incl. "not
  compared"). The mode row keeps its height for LPG/CNG/LNG (a note instead),
  so chips don't move when the fuel changes. Panel open state survives rotation.
  Fuels are tiles (pump icon + name): the one exception to the "no green / no
  orange-red UI" rule, used **only inside the panel** (`fuelColor` in
  `ui/theme/Color.kt`): Benzina green, Gasolio ochre, GPL purple, Metano azure,
  GNL indigo, darker tones in light theme. Checked: icon contrast >= 3.7:1, and
  ΔE2000 >= 20 from the price colours (>= 10 under simulated protan/deutan/
  tritan; Benzina exempt from "cheap"). The map button keeps a neutral pump.
  Selected tile: thick outline + tinted background + check mark. All labels use
  one size: the largest at which the longest label fits.
- Price colours: compare with the median of the 25 nearest stations (same
  fuel/mode, 50 km), classify by cents (±2 c), never by rank (prices are clumped,
  e.g. Eni 1.990 nationwide). Separate groups: motorway (8 nearest, 100 km) and
  duty-free Livigno. Prices ≥ 35 c below (GPL 20, CNG/LNG 50) are "to verify":
  visible, never "cheap", excluded from cluster "from" prices. Thresholds per
  fuel in `PriceRanking.THRESHOLDS`. Colours never depend on the visible area.
- Colour-blind safety: every class has a distinct marker shape and the sheet
  says it in words; colour is never the only signal.
- Clusters (step 6c): radius by station count 9/12/16/21/27 dp (2–9, 10–49,
  50–199, 200–999, 1000+), 30% fill with a solid 2 dp outline, label with a
  halo, grouping radius 40 px (constants in `StationLayers`). Cluster colour is
  its own pair (`ClusterColorLight` dark blue on the light map,
  `ClusterColorDark` pale blue on the dark map): it follows the map's darkness,
  not the app theme. On the dark map its colour is only moderately different
  from the grey "average" marker (ΔE ≈ 11); the form (translucent ring + "da"
  label vs small solid disc) keeps them apart.
- Measure build (cold-start step): build type `measure` = release-like (R8,
  not debuggable, profileable), debug key, installed as FuelUp Dev over the
  debug build (no `run-as` while installed: snapshot first). Logging in
  `PerfLog`/`StartupProbe`/`MapRequestLog`, gated on `BuildConfig.PERF_LOG`
  (off in release, removed by R8); the request log needs `compileOnly`
  OkHttp equal to MapLibre's (check on MapLibre upgrades).
- Debug builds are arm64-only to keep installs small; the release APK has
  arm64-v8a + armeabi-v7a (~25 MB, every real phone; x86/x86_64 left out).
- Releases (step 9): GitHub Releases only for now, GPL-3.0 (© filbeq;
  LICENSE, THIRD_PARTY_NOTICES.md, legal notice in About). R8 +
  resource shrinking on; `proguard-rules.pro` holds only rules proven
  necessary. `appVersionName` in `app/build.gradle.kts` is the single version
  source; versionCode = MAJOR×10000 + MINOR×100 + PATCH. Versioning
  (owner's decision, 2026-12-12): any new user-visible feature → MINOR + 1,
  PATCH back to 0; only bug fixes and/or performance improvements → PATCH
  + 1; MAJOR stays 0 until the owner decides 1.0.0 (stable app, or the
  first Play Store release). Signing: PKCS12
  keystore outside the repo (owner's, backed up), from env vars in CI or
  git-ignored `android/keystore.properties` locally; none → unsigned APK.
  `.github/workflows/release.yml`: tag `vX.Y.Z` (must match appVersionName,
  needs `release-notes/X.Y.Z.md`) → tests, lint, signed APK, `gh release
  create` (pre-release while 0.x) with APK + R8 mapping; manual run = dry run
  (artifact only). Secrets: `RELEASE_KEYSTORE_BASE64`,
  `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`. Details and the release
  test checklist: DEVELOPMENT.md "Releases".
- Update notice (issue #7, `data/AppUpdate.kt`, `ui/update/`): 3 s after the app
  comes to the front, at most once per Italian calendar day, it reads GitHub's
  list of releases (not `/releases/latest`: that skips pre-releases);
  independent of prices, MIMIT and the publish workflow. Any answer, also an
  error or the shared-IP limit (60/hour, no token, ETag useless), counts as
  today's check; no answer doesn't. Every failure is silent. Counted: tag
  `vX.Y.Z`, uploaded APK, page in this repo, higher than installed. Only the version
  is saved, the link is rebuilt from it. Notice: Material dialog, once per version
  (counted when it appears), "Scarica" opens the release page (never a download or
  install in the app). It waits for the tutorial and the first download, and
  while search, fuel panel, a station, a near-me message or another screen is
  open; **errors never hold it back** (owner's decision: when prices fail, the
  update may be the cure). Row at the top of Settings until updated. FuelUp
  Dev and measure: off unless `-PreleasesUrl=`. A Play Store build must use
  `-PupdateCheck=false`.
- Theme: fixed FuelUp light/dark palette, light or dark per the Theme setting
  (system default unless chosen in Settings); no dynamic colour.
  The window theme sets `android:forceDarkAllowed="false"` (issue #5): MIUI's
  "dark mode for apps" (and Android 10+ force dark) recoloured Compose text
  near-white on light surfaces in the light theme; MIUI honours the opt-out
  (checked on the phone).
- Compass (step 8.8): MapLibre's own compass is off (it sat under the search
  bar, untappable). Our `ui/map/CompassButton.kt`: 40 dp round button, same
  surface and 2 dp shadow as the other controls, centred 12 dp above the
  my-location FAB and moving with it (`fabPlace`: lifted above the sheet,
  beside a side navigation bar); shown only while bearing or tilt > 0.5°
  (fade); needle north half ink blue (never red), turned at draw time (no
  recomposition per frame); tap = `CameraMove.ResetNorth` (bearing 0, tilt 0,
  400 ms). Label "Reset to north" / "Riorienta a nord". `LIFT_CLEARANCE`
  200 dp so a tall sheet covers the compass rather than pushing it into the
  top controls. adb can't rotate or tilt the map: tested with a temporary
  long-press listener that turns it (DEVELOPMENT.md "Full-screen map").
- Saved camera (issue #21): `MapCamera` = view centre, zoom, bearing, tilt
  (the Saver still loads the old 3 values); a rebuilt map starts from all of
  them and reports bearing/tilt once, so the compass shows. The pan of
  `BringIntoView`/`Reveal` moves the target in projected metres: a pan in
  screen pixels falls short on a tilted map.
- Floating surfaces (step 8.7): search bar, gear, date pill, fuel button,
  bottom sheet and side panel share `floatingSurfaceColor()` (`ui/theme/Theme.kt`):
  white (`surfaceContainerLowest`) in the light theme, `surfaceContainerHigh`
  in the dark one; follows the app theme, never the map style. The search
  field paints its own background (`inputFieldColors`). Sheet shadow 3 dp like
  the side panel; small controls 2 dp.
- Palette (step 6c): "Ink blue", Material 3 schemes generated from seed
  `#2F5DA8` (Google's Material colour algorithm; secondary/tertiary in the same
  blue family). Rule: **UI colours never green and never orange/red**, so they
  can't be confused with the price colours. Chosen over violet and graphite
  after on-phone screenshots; checked: WCAG AA text contrast (6.2:1 or more) and
  ΔE2000 ≥ 20 from the price colours under normal vision and simulated
  protan/deutan/tritan vision. Palette in `ui/theme/Color.kt`, mirrored in
  `res/values*/colors.xml` (window background, launcher icon `brand`).
  Exception (owner's decision, issue #12): error texts keep Material's default
  red (`colorScheme.error`). They show only when there are no prices on screen
  (empty map) or in Settings, so they can't be confused with an expensive
  price; the one case over saved prices is the pill's "Aggiorna l'app", a
  text, not a price.
  Exception (owner's decision, 2026-12-22): the near-me radius circle, its
  centre dot and the accuracy disc are teal (`LocationColor*`: `#0F5C63` on the
  light map, `#9BE3E6` on the dark one). Nothing else in the UI may be teal or green because of it.
- Maps: MapLibre Native for Android (`org.maplibre.gl:android-sdk`) wrapped in
  Compose with `AndroidView` around `MapView`, kept in a single file. Chosen
  over the `maplibre-compose` wrapper, which is pre-1.0 with frequent breaking
  releases; reconsider once it reaches 1.0.
- Tiles: OpenFreeMap vector styles (`liberty` light, `fiord` dark), no API key.
  `fiord` replaced `dark` (too hard to read on a phone) after comparing all five
  OpenFreeMap styles in the dark app theme (liberty, bright, positron, dark, fiord).
  Style URLs and attribution live in one place (`map/MapProvider.kt`,
  `CurrentMapProvider`) so the provider (e.g. MapTiler) can be swapped by
  changing a single constant. A provider that needs a key must keep it out of git.
  Each style's background colour (copied from its `background` layer) is the
  MapView's `foregroundLoadColor`, shown until its first frame; MapLibre's
  default beige was the light flash before the dark map (issue #9, seen on
  screen recordings).
- Clustering (step 4): 24k points, clustering is mandatory. Use MapLibre's
  built-in GeoJSON source clustering (`GeoJsonOptions().withCluster(true)`),
  not per-marker annotations.
- Cluster labels (step 6d): the station count inside the circle; the "from"
  price in a rounded pill (surface fill, cluster-colour outline, stretchable
  image + `icon-text-fit`) under the circle, shown only where there is room.
  Pills avoid each other and an invisible collision box over 60% of every
  circle (100% hid most prices at national zoom). Tapping a pill zooms like
  the circle.
- Map attribution: "© OpenStreetMap contributors" plus the tile provider
  (OpenFreeMap, © OpenMapTiles) always visible in a corner of the map (OSMF
  guidelines), and listed with links in the About screen. MapLibre's own
  attribution button and logo are disabled to avoid duplicates.
- MapLibre's library manifest also declares `ACCESS_WIFI_STATE`: removed in
  our manifest (`tools:node="remove"`).
- No API keys or secrets are needed by the app.
- Data (issue #4, 0.3.0): at most one refresh a day, cached on device, works
  offline from cache, shows the data date and a clear error state. Two
  sources (`data/StationRepository.kt`, rules in DEVELOPMENT.md "Station
  data"): the published copy when it holds the newest possible date (1.5 MB;
  also when both have the same date); else MIMIT's two CSVs (7.5 MB, date
  checked first via `Range: bytes=0-63`) cleaned on the phone by
  `android/core` with the same safety checks, when newer than cache and copy;
  else the copy if newer than the cache. If either fails (no answer, empty or
  wrong file), the other is tried, each at most once (issue #18). Any network,
  no Wi-Fi-only setting.
  Settings → Data shows the source ("Fonte: scaricati dal Ministero (MIMIT)" /
  "copia pubblicata da FuelUp"); the "Ministry only answers from Italy" note
  only when the last refresh that contacted a server got no answer from MIMIT
  but did from the copy's site, the outcome isn't "offline" and the prices on
  screen are the copy's (issue #15, `MapUiState.showMimitNote`). About
  explains both. MIMIT's two files download in parallel (#19: ~2.0 s instead
of ~3.9 s on Wi-Fi; one failing stops the other, first failure decides).
Cost of a direct refresh: ~6–12 s, 2.6–3.2 s of it cleaning,
  ~6–8 s more CPU, < 0.25 mAh (DEVELOPMENT.md "Performance").
  Users abroad (foreign SIMs roaming, VPNs, foreign Wi-Fi) got only the copy
  during the block (GitHub's runners, outside Italy, reach MIMIT again since
  3 Dec; not checked from a phone abroad); the app never uploads anything from phones. If an Italian VPS is ever
  rented, it runs a scheduled script (cron) that executes the CLI and
  publishes; never a self-hosted GitHub runner (public repo: unsafe, GitHub
  advises against it).
  Data date label (step 8.10, issue #2, `data/DataDateLabel.kt`): Italian
  time; "Prezzi di ieri" for yesterday's data, else short weekday + date
  ("Prezzi di mar 06/10"; no time, always 08:00); never a warning for the
  newest possible data
  (the day before yesterday until the morning publication); a neutral second
  line "Nuovi prezzi in ritardo" / "Update delayed" only when older than
  expected, with the freshness alarm's 14:00 deadline. A long pill text
  wraps beside the fuel button (#13); the button goes under the pill only when
  the room left is under 6.8 × the title size + 40 dp ("Caricamento…", the
  longest word, takes 6.5–6.6), so it never moves with the text: on 360 dp
  phones at 130% font (petrol/diesel, except English Self) and on the Redmi at
  130% with "· Servito". The date/spinner is a `FlowRow` (in a `Row` a wrapped
  date left the spinner no width). Texts stay short (#11): start-up "Caricamento…" (status `ReadingCache`:
  reading the cache, never "Download"), short errors over saved prices
  ("Verifica non riuscita", "Aggiorna l'app"; Settings → Data keeps the long
  update-required sentence and explains a failed automatic check in full).
  Without prices, past the cache read, a first-run card replaces the pill
  (issue #19, `ui/map/FirstRunCard.kt`): "Download prezzi… 42%" + bar (MIMIT's
  two files as one percentage), "Preparazione prezzi…", errors with Retry
  under them; beside the fuel button, which goes under it below 180 dp
  (DEVELOPMENT.md "First-run progress"; test server `rate=`).
  What wraps, per width and font, and how it was measured: DEVELOPMENT.md
  "Station data" (Compose draws 14 sp as 18.8 dp at 130%: check widths on a
  device, not by scaling). Re-evaluated at midnight, 14:00 and on
  resume. About explains MIMIT publishes the previous day's 08:00 prices each
  morning. Settings' "Update data now" results use the same words
  (`ui/map/DataDateText.kt`, "Già aggiornato (prezzi di ieri)").
  Decisions (step 4):
  - parsing: kotlinx.serialization, streamed from the cached file; prices as
    `List<LongArray>` (no boxing)
  - cache: plain files in `filesDir/data/` (not Room: the whole dataset is
    needed in memory, no queries); a download is checked against meta.json
    (size, SHA-256, schema, date) before atomically replacing the cache;
    `origin` file records the source (missing = published copy)
  - background work: loaded on app start by a ViewModel with coroutines (no
    WorkManager: data only matters while the app is open)
  - network: `HttpURLConnection` (gzip built in), 10 s connect / 30 s read
    timeouts; a timeout counts as no answer ("offline" only if neither
    source answered); explicit `INTERNET` permission
  - refresh rule (`RefreshPolicy`): no network if the cache already has
    yesterday's data; otherwise ask at most hourly (Retry overrides);
    download only if date or checksum changed
  - "Update data now" (Settings → Data, step 8.2): always fetches meta.json
    (ignores the hourly limit and the same-date rule), downloads only if date or
    checksum changed, shows the outcome and when the server was last checked
    (`last_meta_check`); a failed check doesn't count as checked
  - unknown major `schemaVersion`: keep the cache, show "please update"
  - stations reach MapLibre as a GeoJSON string built off the main thread
  - pipeline/app contract: the app's test fixture must match `android/core`'s
    output (golden test); regenerate it after schema changes with
    `./gradlew :core:test -PupdateAppFixture` (CI fails otherwise)
- Localization from day one:
  - no hard-coded user-facing strings; everything in `strings.xml`
  - `values/` = English (default), `values-it/` = Italian
  - per-app language support (`locales_config.xml`, Android 13+ picker)
  - the APK keeps only `en` and `it` resources (`localeFilters`), so library
    texts never show in a third language or a pseudo-locale
  - localized number/currency formatting with the fuel's own unit
    (e.g. `1,849 €/l` vs `€1.849/l`, and `1,794 €/kg` for methane)
  - fuel type labels come from string resources keyed by the enum;
    station names/addresses stay as provided by MIMIT
- Language: the in-app setting works on every Android version (AppCompat);
  on Android 13+ it is the same setting as the system per-app language picker.
- Tutorial replay (issue #25): the same `TutorialScreen` with `replay = true`,
  as a back-stack screen; never writes the `tutorial` key; page 6's text button
  is "Chiudi" → Settings; near me goes to the map, which asks for the
  permission. The portrait lock is set in `FuelUpApp` from whether the tutorial
  is open, never restored from a remembered value.
- First-run tutorial (issue #19, `ui/tutorial/`): six pages over
  the first download, an overlay in `FuelUpApp` (not a back-stack entry; Back
  = previous page, on page 1 leaves the app). Shown when key `tutorial` is
  `STARTED`, or missing with no cache (`NONE`/`STARTED`/`SEEN`,
  `data/Tutorial.kt`): users updating with prices never see it. Real
  components on a drawn invented town (`DrawnMap`, map style's colours, no
  tiles, no parks: green reads as a price); all show-only except page 2's fuel
  panel, which saves the choice through `MapViewModel.setChoice`. Page 6:
  a preview of near me (position, circle, example stations, drawn like the
  map's), filled "Vedi i distributori vicini" / "Show stations near me",
  which asks for the location permission only on that tap (own launcher, coarse + fine); granted (or
  already granted) → the tutorial closes and `FuelUpApp` raises the saved
  `nearMeRequest` counter, on which `MapScreen` runs `openNearMe()`, the
  my-location button's own code (so "Automatic camera moves" apply; a saved
  handled counter stops a repeat after rotation); refused → the app starts
  as usual, no near-me panel, no message. Text button "Inizia senza
  posizione" / "Start without location": just the map. Bottom
  row: Indietro (from page 2; with TalkBack a swipe moves between items, not
  pages), dots centred, Avanti. Phones (smallest width < 600 dp) held in
  portrait while it is open, released when it closes; tablets turn freely.
  TalkBack checked with the owner (22 Dec 2026): text before illustration
  (traversal group), illustrations silent, page announced, card announced
  once per phase; the map's description is ours ("Mappa dei distributori",
  MapLibre's was English-only). Texts, layout, checks and TalkBack testing
  tips: DEVELOPMENT.md "First-run tutorial".
- Launch (step 8.7): if the location permission is already granted, the app
  opens on the user (never asks at launch): a last-known fix up to 10 min old
  at once, else a fresh one (20 s); 5 km circle framed for that view only
  (`radiusOverrideKm`, the saved radius stays for the button; a chip clears
  it), list on its first two stations (issue #26), or on its header (see "Near me", #48). The circle waits for the
  list and is framed once: map on the user 0.52 s later than before (901 →
  1423 ms), accepted by the owner; don't undo it for speed. Nothing shown while locating, failures
  silent. After a last-known fix a fresh fix follows in the background: it
  updates position, list and search distances, and re-frames only if it moved
  > 500 m (`Nearby.movedEnough`) and the user hasn't moved the map (see
  "Automatic camera moves"). Once per
  fresh start (not after rotation). Debug log: `launch fix` in FuelUpPerf.
- Automatic camera moves (issue #17, `ui/map/AutoCamera.kt`, unit-tested): the
  latest user action wins. A move made later than asked for (position found,
  list measured when the first download ends, sheet settled) is dropped if the
  user has moved the map (gesture, cluster tap) or picked another place since;
  then "Search this area" shows. Location button and another radius ask again.
  State saved across rotation. Any new non-immediate camera move must use it.
- "Near me" (step 7):
  - Permission: asked only when the my-location button (a regular-size FAB,
    bottom right of the map, lifted above the sheet) is tapped; foreground only, never
    background. Approximate and precise are requested together: on Android
    12+ the user picks (approximate is enough). Approximate-only was tried
    first, but on Android ≤ 11 such apps can't use GPS and the network source
    alone stayed silent on the test phone.
  - The app works fully without it. Refused, refused for good (button to the
    app's settings page), location off (button to location settings) and
    "no position" each get a localized explanation in the sheet.
  - Position: at launch if already allowed, and one fix per tap (no tracking), platform `LocationManager` (no
    Google Play services), racing fused/network/GPS (GPS only if precise is
    allowed), 20 s timeout, recent last-known fix used first. Kept in memory
    only; never saved or sent.
  - Drawn honestly: a translucent disc of the reported accuracy plus a small
    centre mark (no precise-looking dot); the search radius as a
    circle (thin dashed line, very light fill); the camera fits it whole and centred between the top
    controls and the sheet, 16 dp clear, also of the FAB, compass and credits
    (`map/CircleFrame.kt`, `CIRCLE_MARGIN_DP`; what covers the map:
    `ui/map/MapOverlays.kt`, tested on many screens by `MapOverlaysTest`).
    Where the circle above two stations would be under 100 dp across
    (`SMALLEST_CIRCLE`, issue #48), near me opens on the list's header, at launch
    and with the button: `MapOverlays.opensOnHeader`, decided once per opening,
    before the framing; nothing later lowers a list. Never in the side panel.
    Teal, by the map's darkness (`LocationColor*`; exception under
    "Palette"); the disc has no outline, the dot a white ring.
    The camera fits the circle only for a new fix or radius while "near me" is
    open (last fit saved across rotation); the saved camera is the view's
    centre, since after a fit MapLibre keeps the padding in the camera target. Disc and circle lie under the
    stations; the centre mark is a symbol above them, so colliding price
    labels/pills are left out rather than half-covered. Shown only while
    "near me" is open.
  - List in the station sheet when no station is selected: radius chips
    5/10/20 km (default 10 km: median ~40 stations, ≥ 3 in 99% of places,
    measured), sort Price (default; "to verify" last) / Distance, both saved
    and read when `NearMeViewModel` is created, like the fuel choice.
    Rows: class icon and words, price, brand, distance as the crow flies
    (whole km when the fix is worse than 500 m), motorway badge, report age.
    A row selects the station and shows it (the sheet is lowered first, so
    the station opens collapsed with the chosen fuel); Back returns to the
    list (collapsed, even if it was expanded).
    Only the header (title, sort, radius) is fixed; all rows scroll in one
    list, back at the top when the sheet collapses.
    Positions by drag or swipe, one step each: full ↔ two stations ↔ header ↔
    closed; a long drag let go at the bottom closes (by place, never speed).
  - Empty-map tap: with a station selected, leaves it (back to the list as
    it was, or nothing); otherwise lowers the list to its header: title,
    order and radius (kept, so the circle on the map stays explained).
    Title, drag up or the location button bring it back. Back: station → list → collapsed → closed;
    minimised → closed.
  - Play Store: no background-location declaration needed; location never
    leaves the phone, so the Data safety form declares nothing collected.
    A privacy policy URL is still required for every app.
- Cluster "from" prices exclude prices "to verify" and duty-free Livigno
  (`StationLayers.fromPrice`).
- No analytics, no tracking, no personal data collected.

## Status (2026-12-23)

Steps 1–7 are done, committed and pushed; CI green. The app is in daily
personal use on the test phone. Done in step 8 so far:
- 8.1: map kept alive across screens (no reload after Settings/About); camera
  stays put across rotation (no jump back to an old "near me" circle).
- 8.2: fuel selector button + bottom sheet with coloured fuel tiles and legend,
  regular-size location FAB, "Update data now" in Settings.
- 8.3: side panel on wide windows (landscape phones, tablets), see "Wide
  layout" above; checked on the phone and a Pixel Tablet emulator, incl.
  screenrecord of panel open/close and rotations.
- 8.4: full-screen map, floating gear, status bar icons + scrim following the
  map, see "Full-screen map" above; checked on the phone (light/dark map,
  portrait/landscape, screenrecords) and the tablet emulator.
- 8.5: search (stations, municipalities) with a search bar on top of the map,
  municipality names in title case; see "Search" above; checked on the phone
  (portrait/landscape, light/dark map, near-me interplay, screenrecord).
- 8.6: favourite stations (star, empty-search list, map mark, re-registered
  stations, backup of the favourites file only); see "Favourites" above;
  checked on the phone (light/dark map, landscape, near-me distances, faked
  missing and re-registered favourites). Backup restore itself untested (needs
  a Play Store install or `bmgr`).
- 8.7: Navigate in the collapsed sheet, launch on the user's position,
  sheet shadow, one floating surface colour, brand searches by distance;
  checked on the phone (light/dark, landscape, launch logs) and the tablet
  emulator (no permission: no dialog at launch). The > 500 m re-frame path is
  unit-tested only (on the phone the fresh fix matched the last-known one).
- 8.8: own compass button (see "Compass"); checked on the phone in portrait
  and landscape.
- 8.9 (issue #1): area list, see "Area list"; checked on the phone (town
  search, Search this area, near me → area, fuel change, row → Back, landscape
  panel, dark; "zoom in" + auto-fill with a temporary 10 km limit, adb can't
  pinch). User-visible changes go in `release-notes/0.2.0.md`.
- 8.10 (issue #2): data date label, see "Data" above; checked on the phone
  (after midnight, and "ieri" / late with a shifted test clock; About).
- Publishing made robust: every 2 h with skip-if-unchanged, plus a staleness
  alarm (`check-data.yml`); both verified on GitHub on 2026-10-03 (replaced
  by the lean publish workflow on 2026-10-22).

Step 9 (first GitHub pre-release, 0.1.0): release build, signing, release
workflow, licence, README done; release build tested on the phone on
2026-10-03 (checklist in DEVELOPMENT.md passed, no crash; R8 needed no keep
rules; compass untested, adb can't rotate the map). Found and fixed on the
way: black search results in the dark theme, library pseudo-locale texts.
v0.1.0 published on 2026-10-03 by the release workflow.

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

Release 0.4.0 (2026-12-22): #7, #13, #15–#21, #25, #26 (below), map credits
kept above the navigation bar, README rewritten with screenshots. Tag `v0.4.0`,
GitHub pre-release by the workflow, same certificate (`a518a687…`). Update over
the published 0.3.1 tested on an API 36 emulator with the signed dry-run APK
(ARM code translated; every file inside is identical to the published APK's):
favourite, fuel, theme and cached prices kept, no tutorial, no
crash. On 2026-12-23 the release checklist was done on the owner's phone with
the published APK, no crash: update over 0.3.1 (firstInstallTime, a favourite,
fuel, theme, map style, language, radius, order and prices kept, no tutorial),
then every item of DEVELOPMENT.md "Release test checklist", compass and tilt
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
the phone (left there on purpose), then the update itself. Rules that came
from the fixes, details in DEVELOPMENT.md:
- `MapUiState.prices` holds the prices with their fuel; lists, station details
  and search show `rankedChoice`, only the fuel button and panel show `choice`.
- A re-ordered list goes to its top after a user choice, or if it was there;
  a rotation or a restored app is not a choice (`listGoesToTop`).
- The sheet is let go once per gesture and its slide ends when it arrives.
- Nothing is framed while the position is being found (`circleSpace`), and a
  town's list opens on the end of its own camera move, not on "idle".
- Choices are saved one at a time, in order (`limitedParallelism(1)`).
Checked with failing-first unit tests (not #29's scroll, #30, #35, #37: no UI
tests), on the phone and on an API 36 emulator. #35 was reproduced only with the
animation slowed down; #34 can't be provoked on a device.

Milestones (open issues): 0.4.2 (start-up and rendering performance, no new
features): #14, #22, #27 (TalkBack actions on the list handle), #28 (stations
drawn far from their municipality, right province), #39, #43 (open list comes
back lowered after Android closes the app), #44, #49 (map credits not fully
readable with large text and in landscape on small screens), #50 (side panel over
the date pill at 640 x 360), #46–#48 (circle clear of the credits, and of the
buttons above a gesture bar; list on its header on small screens: done in the
code, not released); 0.5.0: #8, #23, #41 ("Search this area" with no list open),
#42 (lower prices "to verify" said at the top of a list), #45 (a listed station hidden in a group outside the near-me circle);
no milestone: #24 and the others. Then the rest of step 8 (see the
backlog below).

Done for 0.4.0: #7 (2026-12-22): see "Update notice"; checked on the phone with
the test server and the real API (DEVELOPMENT.md "Update notice"). Phones on 0.3.1
or older have no check: the first notice users can see is for the version after
0.4.0. #13 (2026-12-22): the date pill wraps beside the fuel button
(see "Data"); checked on the phone (100% unchanged, 130%) and the emulator at
360 × 640 dp with the test server; some cells computed only (DEVELOPMENT.md).
#18 (2026-12-14), MIMIT as fallback when the published copy
fails, and no more crash on an impossible data date. Checked on the phone with
the test server (each failure, and the real MIMIT over Wi-Fi). #17
(2026-12-15): see "Automatic camera moves"; checked on the phone with a delayed
download (launch fix, location button, rotation, drag during the animation).
The re-frame after a fresher launch fix: checked on the emulator with #26. #17 was also
hand-tested with pinch, two-finger rotate, tilt and double-tap-and-drag.
#15 (2026-12-21): the MIMIT note only when it applies; checked on the phone
with the test server and with Wi-Fi and mobile data off (Settings on a first
run while offline: unit-tested only).
#16 (2026-12-21): the selected station kept in view across a rotation (see
"Wide layout"); checked on the phone (both directions, each edge, light and
dark, panned away, theme change, screenrecords) and the tablet emulator. A
user action in the ~70 ms before the move can't be made on the phone (the
system's rotation animation takes the touches): unit-tested only.
#21 (2026-12-21): rotation and tilt kept across a rebuild, pan exact on a
tilted map (see "Saved camera"); checked on the phone (45°/30° through both
rotations and a theme change, compass reset, station brought into view and
`Reveal` at 60°, flat map as before; a language change not tried).
#19 (2026-12-22): MIMIT's files in parallel, first-run progress card,
tutorial with "Show stations near me" (see "First-run tutorial" and "Data");
checked on the phone with the test server (grant before and after the data,
drag before the data → "Search this area", location button after "Inizia
ora", refusal, already granted, landscape panel) and TalkBack with the owner.
#20 (2026-12-21): the searched area read from the current layout (see "Area
list"); it also affected town searches on a fresh start and after near me, not
only the first download. Checked on the phone with the test server (old and new
build, same steps); wide layout in phone landscape only.
#26 (2026-12-22): circle framed once and whole, list on two stations at
launch, header position by drag (see "Station sheet", "Launch", "Near me").
Checked on the phone (radius in each position, 0/1 station, turned map, dark,
landscape, 130% font, first download with the test server, station picked while
the circle waits, recordings frame by frame; gestures tried by the owner)
and the emulator (360 × 640 dp, tablet, fresh fix 4 km away).
#25 (2026-12-22): replay the tutorial from Settings; also fixed the app stuck
in portrait after a tutorial opened in landscape or a theme change during it.
Checked on the phone (DEVELOPMENT.md "First-run tutorial") and, 2026-12-22, in
landscape on the tablet emulator.

### Issue #4 (done 2026-10-23, in 0.3.0)

MIMIT answered only Italian IPs from 16 Oct 2026; GitHub's runners reach it
again since 3 Dec 2026 (mostly; occasional timeouts). Done: cleaning ported to
`android/core` (identical to the Python pipeline on 182 archive days), the
`fuel-data` CLI, direct MIMIT download in the app with the published copy as
fallback, data source in Settings (checked on the phone in light/dark theme,
portrait/landscape), lean CI/CD (see "Pipeline"), docs. Offline on a device:
checked with 0.3.1. Left over, not blocking: the "Ministry only answers from
Italy" note on a real non-Italian network (checked with the test server only,
#15). The MIMIT email is not needed for now. Mobile data: measured
2026-12-12 (DEVELOPMENT.md "Performance"). Summary:
https://github.com/filbeq/FuelUp/issues/4#issuecomment-6352768261

### Open issues (known, not yet fixed)

- A swipe that starts in the last pixels of the sheet's way down can be lost
  (DEVELOPMENT.md "Sheet behaviour"): #44.
- TalkBack on the sheet's handle: position and double tap are read; the expand
  and collapse actions weren't found by the owner, so reaching the header
  position with TalkBack is unconfirmed (DEVELOPMENT.md "Sheet behaviour"): #27.
- Approximate vs precise choice in the Android 12+ permission dialog is
  untested (the only test phone runs Android 11).
- The user's centre mark can hide a nearby cluster's "from" pill (by design:
  colliding labels are left out rather than half-covered).
- Lint's only warning is `OldTargetApi` (targetSdk 36): accepted for now.

### Backlog for step 8 (in no particular order)

- **Cold start** (measured 2026-12-12 on the measure build, DEVELOPMENT.md
  "Measuring start-up"; the old "~750 ms" was one debug-build frame): first
  frame ~0.47 s, stations drawn ~1.63 s (medians). Critical path: cache parse
  0.38 s + ranking 0.3 s + MapLibre's GeoJSON clustering 0.37 s, plus ~0.2 s
  before the parse starts (`MapViewModel.init` hops back to the busy main
  thread between its IO steps). One background block in `init` was tried and
  left out (issue #10): stations ~0.2 s sooner, but the first frame 58 ms
  later, and still 22.5 ms later at background thread priority (limit: 20 ms;
  numbers in DEVELOPMENT.md). Don't redo it as is. Candidates, not done: start
  that block after the first frame; search index after the stations are drawn;
  faster or cached ranking.
- **Publishing prep**:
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

### Working notes for the next session

- Test phone: Redmi Note 9 Pro, Android 11 (MIUI), adb device `cd0e2646`,
  1080×2400. It is the owner's daily phone and the owner may be using it during
  tests. Before testing, snapshot the real state and restore exactly that
  afterwards (never assume values), then diff: `shared_prefs/settings.xml`,
  the AppCompat language record in `files/`, system `accelerometer_rotation`,
  `user_rotation`, `font_scale` (and radios if airplane mode is used).
- The phone has two FuelUp apps: the release (`io.github.filbeq.fuelup`, the
  owner's daily app, installed from a GitHub Release) and "FuelUp Dev"
  (`io.github.filbeq.fuelup.debug`, `installDebug`). All tests use FuelUp Dev:
  every `run-as`, `am start`, `am force-stop`, `pm` command names the
  `.debug` id. Never install over, clear or uninstall the release app; a
  release build is tested only when the owner asks, after a snapshot.
- Tablet tests: emulator AVD `fuelup_tablet` (Pixel Tablet, API 36 x86_64,
  SDK cmdline-tools installed); never change the phone's `wm size`/density.
  Setup, x86_64 build and mock location in DEVELOPMENT.md ("Wide screens").
- Landscape on the phone: `uiautomator` bounds can be clipped/offset near the
  edges (credits, gear); check against a screenshot before tapping there. MIUI
  resets `user_rotation` to 0 when the (portrait-only) launcher comes to front.
- Drive the phone by element text (`uiautomator dump`, tap the node's bounds
  centre), not fixed coordinates: layouts move (sheets, panels). Check the app is
  in front before every step; a reinstall closes it. Screenshots show the
  owner's area: keep them local, don't publish them.
- `gh` is installed and logged in as filbeq (scopes `repo`, `workflow`):
  start workflows (`gh workflow run`), watch them (`gh run watch`) and read
  full logs (`gh run view --log`) from here.
- Phone tests that download data run on Wi-Fi only: check `settings get global
  wifi_on` first and ask the owner if it is off.
- Mobile data: `settings get global mobile_data` reads 0 even when it is on
  (dual SIM). Read `mUserMobileDataState` in `dumpsys telephony.registry`. To
  go offline: `svc data disable` + `svc wifi disable`, check that a ping
  fails before starting the app, restore Wi-Fi first.
- Failed downloads are tested with `android/tools/test-server.py` and a debug
  build pointed at it (DEVELOPMENT.md "Testing failed downloads").
- App settings live in `shared_prefs/settings.xml`; edit them for tests with
  `adb shell "run-as io.github.filbeq.fuelup.debug sed -i '…' shared_prefs/settings.xml"`
  (quote the whole command, or the device shell treats `<` as a redirect).
- Background waits: never `pgrep -f` a string that is also in the waiting
  command (it matches itself); never leave a bare `cat` in a pipeline (it
  waits on stdin forever).

## Roadmap (MVP first, one step at a time)

1. Pipeline script producing clean JSON locally, with tests.
2. GitHub Action + GitHub Pages publishing.
3. Android skeleton: builds, runs, shows a MapLibre map (OpenFreeMap), i18n set up.
4. Load JSON, show clustered station markers (MapLibre GeoJSON clustering).
   Map labels follow the app language (`name:it` / `name:en`), falling back
   to the local name (`name`).
5. Station detail: prices per fuel, self/served, last update date.
6. Fuel filter + marker colors by relative price (cheap → expensive).
6b. Settings screen (theme, map style, language incl. Android < 13) and a
   readable dark map style (fiord); Navigation 3 for map, settings and About.
6c. UI fixes: settings switches + language dropdown, smaller translucent
   clusters sized by count, "Ink blue" palette (no green/orange/red in the UI).
6d. Map fixes: drop stations placed in another province (pipeline), link
   stations at the same spot, cluster count + "from" price pill.
7. "Near me" with location permission: my-location button, accuracy disc,
   cheapest-nearby list (5/10/20 km, price/distance).
8. Later: see "Backlog for step 8" above (layout fixes, map reload, cold
   start, search, favourites, price history, publishing prep).

9. First GitHub release (pre-release 0.1.0): R8, signing, release workflow,
   GPL-3.0 + notices, README for users, "FuelUp Dev" debug app.

Finish each step with a working build and a commit before starting the next.
