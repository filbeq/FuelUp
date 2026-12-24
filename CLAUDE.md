# Fuel Price Map — Project Guide

Android app (FuelUp) showing Italian fuel station prices on a map, built on the
MIMIT "Osservaprezzi Carburanti" open data. Personal use first, Play Store
later: build everything as if it will be published.

## How we work

- The owner is not an Android developer. Prefer simple, conventional solutions
  over clever ones, explain non-obvious decisions briefly, and keep every change
  small enough to be tested on a real phone before moving on.
- Non-trivial work: plan first, wait for the owner's OK. If a fix grows beyond the
  plan, stop and say so. Finish each step with a working build and a commit before
  starting the next.
- Once a plan is approved, local commits need no further OK. Pushing code, config or
  workflows needs a report and the owner's OK. Docs-only changes can be committed
  and pushed without asking.
- Reports say what was reproduced, how a fix is known to work, and what stays
  unverified.
- Limits for measurements are set before measuring. Speed is measured on the
  measure build only (DEVELOPMENT.md "Measuring start-up").
- When in doubt about safety or data, warn instead of hiding. Drop only what is
  clearly wrong and would mislead (e.g. a wrong position, because Navigate would
  lead there), after counting what is dropped. This is for new decisions: today's
  drops stay as they are.
- Whenever a rule filters data or what the UI shows (cleaning, fuel choice,
  ranking, search), count what it leaves out entirely and look at a few examples
  before accepting it (#23 came from a filter whose exclusions were never
  counted).
- Before any data analysis, rebuild `out/` from current code (the `fuel-data`
  CLI) or use the published `stations.json`; never a stale `out/`.

## Repository

```
/android     Android app (Kotlin, Jetpack Compose, Material 3, single activity,
             MVVM: ViewModel + StateFlow); data pipeline in android/core
             (cleaning, shared with the app) + android/cli
/pipeline    Python freshness alarm; docs of cleaning rules + JSON format
/.github     GitHub Actions workflows
/release-notes  user-facing notes per app version (X.Y.Z.md)
/.claude/rules  rules per topic, loaded with the files they are about
```

- `README.md` is for users of the app (what it does, data notice, privacy,
  credits); developer instructions, measurements and history go in
  `DEVELOPMENT.md`; cleaning rules and JSON format in `pipeline/README.md`.
- Code map, build commands, tests: `DEVELOPMENT.md`.

## Git and privacy

- Commits: small and atomic, one logical change each. Messages in English,
  imperative mood, short subject line (≤ 60 chars), Conventional Commits prefix:
  `feat:`, `fix:`, `refactor:`, `chore:`, `docs:`, `test:`, `ci:`.
  Example: `feat(android): cluster station markers on map`.
- The commit that completes an issue says "Fixes #N" in its body.
- All code, identifiers, comments, docs and commit messages in English.
- Never commit secrets (API keys, keystores, `local.properties`). Keep
  `.gitignore` up to date for both Python and Android/Gradle.
- Never post personal data or outgoing-mail text on GitHub (issues, comments,
  PRs, commits, files): no real name, contact details or email drafts. Keep
  drafts as local files outside the repo for the owner. Use the handle filbeq.
  The repo is public: no local paths or device serials in files either.
- Issues: facts only; no places, station names or screenshots of the owner's area.
- `gh` is installed and logged in as filbeq (scopes `repo`, `workflow`): start
  workflows (`gh workflow run`), watch them (`gh run watch`) and read full logs
  (`gh run view --log`) from here.

## Hard constraints

Data:
- **HVO is never presented as standard Gasolio**, anywhere (#23). Its type in the
  data is `DIESEL` with `std: false`: not a permission to show it as Gasolio.
- Prices are those in force at 08:00 of the data date, not real time. The date
  comes from the file, never from "today", and the app always shows it clearly.
- Never assume €/l: every fuel carries its unit (methane and LNG are € per kg).
- Prices "to verify" stay visible but are never "cheap". A price's age is shown
  neutrally, never as a warning.
- Never publish data that looks broken, nor the `Gestore` field (often a person's
  name). Never commit daily data to `main`.
- JSON schema: an unknown major version is refused gracefully (keep the cache,
  ask to update).
- Never a self-hosted GitHub runner (public repo).

Legal and privacy:
- License IODL 2.0: reuse and commercial use allowed, attribution mandatory.
  The app must show: "Fonte dati: Ministero delle Imprese e del Made in Italy —
  Osservaprezzi Carburanti" (localized), and state it is not an official app.
- "© OpenStreetMap contributors" and the tile provider always visible on the map.
- No analytics, no tracking, no personal data collected; the app never uploads
  anything from phones. No API keys or secrets are needed by the app.
- Location: foreground only, asked only on a tap (never at launch), kept in
  memory only, never saved or sent. The app works fully without it.

UI:
- **UI colours are never green, orange or red**: those mean prices. The only
  exceptions, decided by the owner: fuel tiles inside the fuel panel, error texts,
  the teal near-me circle (`ui-style.md`).
- Colour is never the only signal: every price class has its own shape and words.
- Every text in `strings.xml`, English and Italian; nothing hard-coded.
- UI texts: one idea, a title and at most one very short line. No filler, no answers
  to questions nobody asked. Same for release notes.

Identity:
- Name "FuelUp" and package `io.github.filbeq.fuelup` never change, on the Play
  Store too (owner's decision, 2026-12-12). Every release is signed with the same
  key, kept outside the repo.

## Phone and tests

How to drive the phone, read its state and go offline: DEVELOPMENT.md "Testing on
the phone". Read it before the first adb command of a session.

- Test phone: Redmi Note 9 Pro, Android 11 (MIUI), 1080×2400. It is the owner's
  daily phone and the owner may be using it during tests.
- It has two FuelUp apps: the release (`io.github.filbeq.fuelup`, the owner's
  daily app, installed from a GitHub Release) and "FuelUp Dev"
  (`io.github.filbeq.fuelup.debug`, `installDebug`). All tests use FuelUp Dev:
  every `run-as`, `am start`, `am force-stop`, `pm` command names the `.debug` id.
- The release app is never installed over, cleared, uninstalled or downgraded unless
  the owner explicitly asks; a release build is tested only then, after a snapshot.
- Before testing, snapshot the real state (app settings, language, rotation, font
  scale, radios) and restore exactly that afterwards (never assume values), then
  diff.
- Check the app is in front before every step. Never change the phone's `wm size`
  or density: other screens are tested on an emulator (AVD `fuelup_tablet`,
  DEVELOPMENT.md "Tablet emulator").
- Tests that download data run on Wi-Fi only: check `settings get global wifi_on`
  first and ask the owner if it is off.
- Every visual change: screenshots in light and dark, at 100% and 130% font; a
  screen recording when something moves. They show the owner's area: keep them
  local, don't publish them.
- Layout changes: check the three screens of DEVELOPMENT.md "Release test
  checklist" on an emulator, not only the owner's phone.
- TalkBack only with the owner present, off right after; then check auto-rotate.
- Before pushing code: `./gradlew test lint assembleRelease` in `android/`,
  `python3 -m unittest` in `pipeline/`.
- Background waits: never `pgrep -f` a string that is also in the waiting command
  (it matches itself); never leave a bare `cat` in a pipeline (it waits on stdin
  forever).

## Topic rules (`.claude/rules/`)

Each loads by itself when a file it is about is opened, not on a search, `sed -i` or
adb. When planning, or working without opening the files, read it first.

| File | About |
|---|---|
| `mimit-data.md` | MIMIT files, quirks, cleaning, JSON schema, app fixture |
| `publishing-ci.md` | publish workflow, freshness alarm, CI, coverage |
| `build-release.md` | toolchain, debug/measure/release builds, versions, signing |
| `app-shell.md` | navigation, map kept alive, Settings, language, start-up |
| `station-data.md` | sources, refresh, cache, date pill, first-run card |
| `map.md` | MapLibre, tiles, clusters, camera, compass |
| `map-layout.md` | full-screen map, station sheet, side panel, rotation |
| `near-me.md` | position, circle, lists, area list, launch, automatic camera moves |
| `fuel-prices.md` | fuel filter and panel, HVO, price colours, "from" prices |
| `search-favourites.md` | search, favourites, backup, municipality names |
| `ui-style.md` | palette and exceptions, theme, surfaces, languages |
| `tutorial.md`, `update-notice.md` | first run and replay; new version notice |

## Keeping this file small

Under 200 lines. A line belongs here only if a session that never opens the related
files would still need it. Rules about a topic go in its `.claude/rules/` file
(≤ 8,000 characters; update `paths` when files are added, moved or renamed);
measurements, test logs and history in `DEVELOPMENT.md`; open work on GitHub. One
rule, one place: replace the old line, don't add a second.

## Status

Released: 0.4.1 (2026-12-23), GitHub pre-releases only. Next: milestone 0.4.2
(start-up and rendering performance, bug fixes, no new features), then 0.5.0. Open
work and decisions: GitHub issues and milestones (`gh issue list`). Past steps,
releases and what was checked: DEVELOPMENT.md "History".
