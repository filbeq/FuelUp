---
paths:
  - "android/**/fuelup/ui/tutorial/**"
  - "android/**/fuelup/data/Tutorial*.kt"
  - "android/**/fuelup/ui/FuelUpApp.kt"
---

# First-run tutorial and replay

Texts, layout, checks and TalkBack testing tips: DEVELOPMENT.md "First-run
tutorial".

- **First run** (issue #19, `ui/tutorial/`): six pages over the first download,
  an overlay in `FuelUpApp` (not a back-stack entry; Back = previous page, on
  page 1 leaves the app). Shown when key `tutorial` is `STARTED`, or missing with
  no cache (`NONE`/`STARTED`/`SEEN`, `data/Tutorial.kt`): users updating with
  prices never see it.
- Real components on a drawn invented town (`DrawnMap`, map style's colours, no
  tiles, no parks: green reads as a price); all show-only except page 2's fuel
  panel, which saves the choice through `MapViewModel.setChoice`.
- **Page 6:** a preview of near me (position, circle, example stations, drawn
  like the map's), filled "Vedi i distributori vicini" / "Show stations near
  me", which asks for the location permission only on that tap (own launcher,
  coarse + fine); granted (or already granted) → the tutorial closes and
  `FuelUpApp` raises the saved `nearMeRequest` counter, on which `MapScreen` runs
  `openNearMe()`, the my-location button's own code (so "Automatic camera moves"
  in `near-me.md` apply; a saved handled counter stops a repeat after rotation);
  refused → the app starts as usual, no near-me panel, no message. Text button
  "Inizia senza posizione" / "Start without location": just the map.
- Bottom row: Indietro (from page 2; with TalkBack a swipe moves between items,
  not pages), dots centred, Avanti.
- **Portrait:** phones (smallest width < 600 dp) held in portrait while it is
  open, released when it closes; tablets turn freely. The lock is set in
  `FuelUpApp` from whether the tutorial is open, never restored from a remembered
  value.
- **TalkBack** (checked with the owner, 22 Dec 2026): text before illustration
  (traversal group), illustrations silent, page announced, card announced once
  per phase; the map's description is ours ("Mappa dei distributori", MapLibre's
  was English-only).
- **Replay** (issue #25): the same `TutorialScreen` with `replay = true`, as a
  back-stack screen; never writes the `tutorial` key; page 6's text button is
  "Chiudi" → Settings; near me goes to the map, which asks for the permission.
