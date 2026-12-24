---
paths:
  - "android/**/fuelup/ui/map/{MapScreen,MapSheet,Sheet,SidePanel,MapOverlays,MapTopControls,CompassButton}*.kt"
  - "android/**/fuelup/map/KeepInView*.kt"
  - "android/**/fuelup/ui/WindowSize.kt"
  - "android/**/fuelup/ui/station/StationSheet.kt"
---

# Map screen layout: sheet, side panel, controls

More in DEVELOPMENT.md "Wide screens", "Full-screen map", "Sheet behaviour".

## Full-screen map

- No top bar on the map screen (Settings and About keep theirs, with Back); the
  map runs edge to edge under the status bar.
- **Top controls** (`ui/map/MapTopControls.kt`). Portrait: search bar + gear, then
  date pill (left) + fuel button (right). Wide: one row, bar 360 dp aligned with
  the side panel, which opens under it; gear, pill centred in the rest, fuel
  button at the right. When the pill's text wraps: `station-data.md`.
- **Status bar:** icons follow the map's darkness (app theme while Settings/About
  is on top) over a faint scrim in the map's tone; icon colour alone was tried,
  place names clashed with the clock. Full-screen search: icons follow the app
  theme.
- **Insets:** controls and side panel use `safeDrawing` (status bar, cutout, side
  navigation bar); the expanded sheet stops 8 dp below the status bar; a tall
  sheet covers the credits and location button instead of lifting them into the
  controls; with nothing open they and the compass clear a bottom navigation bar
  (lift = max of sheet and bar).
- Camera moves take `topControlsPx` (status bar included); `Reveal` also moves a
  tapped station down out from under the controls.
- A plain `Box` replaced the wide layout's `Scaffold`: Material text colour must
  then be set explicitly on translucent surfaces (`contentColor`).

## Station sheet

- Our own non-modal `ui/map/MapSheet.kt` (issue #26; replaced
  `BottomSheetScaffold`, which has no header position; same look, station rule
  copied from Material; map stays interactive). Settling rules and thresholds only
  in `SheetSettle` (kept by the owner after trying them); why and rules in
  DEVELOPMENT.md "Sheet behaviour". The sheet is let go once per gesture and its
  slide ends when it arrives.
- Collapsed = name + main prices, with Navigate on the price's line; expanded =
  details. Back: expanded → collapsed → closed. The sheet gets Back before the
  navigation.
- "Navigate" uses a `geo:` intent (any navigation app, no Google dependency).
- Stations at identical coordinates link to each other in the collapsed sheet
  (their markers overlap).
- The lists in the sheet (positions, Back, empty-map tap): `near-me.md`.

## Wide layout

- When the window is >= 600 dp wide (Material width class medium+,
  `isWideWindow()` in `ui/WindowSize.kt`, needs `material3-adaptive`), the station
  details and the near-me list are a side panel (`ui/map/SidePanel.kt`) instead of
  the bottom sheet: left, 360 dp (320 tried on the phone in landscape: rows
  wrapped, fewer fitted), floating over the full-size map, height follows content
  (minimised list = header card), × in each header (= Back). Width decides, not
  orientation; portrait phones keep the sheet unchanged. Back: station → list →
  closed.
- Camera moves take the panel into account (`leftPx`; `CameraMove.Reveal` pans a
  tapped station out from under it). Credits move right of the panel; the date
  pill centres in the free map.
- **Rotation** keeps content, scroll and minimised state; the sheet's state is
  built from MapScreen's saved `sheetExpanded` (not the sheet's own saver, which
  restored stale values after a stay in landscape); a scrolled panel comes back as
  an expanded sheet.
- A selected station that was in the free map before a rotation is panned back
  into view after it, smallest move, same zoom (issue #16); one the user had moved
  away stays away.
- Settings/About content is capped at 600 dp, centred (`Modifier.readableWidth()`).
