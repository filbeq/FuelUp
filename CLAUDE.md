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

- License IODL 2.0: reuse and commercial use allowed, attribution mandatory.
  The app must show: "Fonte dati: Ministero delle Imprese e del Made in Italy —
  Osservaprezzi Carburanti" (localized), and state it is not an official app.

## Android app (/android)

- Kotlin, Jetpack Compose, Material 3, single-activity, MVVM
  (ViewModel + StateFlow). Package `io.github.filbeq.fuelup`, app name FuelUp.
  Debug builds: id `io.github.filbeq.fuelup.debug`, name "FuelUp Dev", "DEV"
  badge on the icon (`src/debug/res`), installed next to the release app.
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
- Theme: fixed FuelUp light/dark palette, light or dark per the Theme setting
  (system default unless chosen in Settings); no dynamic colour.
  The window theme sets `android:forceDarkAllowed="false"` (issue #5): MIUI's
  "dark mode for apps" (and Android 10+ force dark) recoloured Compose text
  near-white on light surfaces in the light theme; MIUI honours the opt-out
  (checked on the phone).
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
