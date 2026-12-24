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
- No API keys or secrets are needed by the app.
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
