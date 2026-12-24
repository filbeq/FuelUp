---
paths:
  - "android/**/fuelup/map/**"
  - "android/**/fuelup/ui/map/{MapScreen,CompassButton}.kt"
  - "android/**/fuelup/data/LabelLanguageTest.kt"
---

# Map: MapLibre, markers, clusters, camera

- **MapLibre** Native for Android (`org.maplibre.gl:android-sdk`) wrapped in
  Compose with `AndroidView` around `MapView`, kept in a single file. Chosen
  over the `maplibre-compose` wrapper, which is pre-1.0 with frequent breaking
  releases; reconsider once it reaches 1.0.
- **Tiles:** OpenFreeMap vector styles (`liberty` light, `fiord` dark), no API
  key. `fiord` replaced `dark` (too hard to read on a phone) after comparing all
  five OpenFreeMap styles in the dark app theme (liberty, bright, positron, dark,
  fiord). Style URLs and attribution live in one place (`map/MapProvider.kt`,
  `CurrentMapProvider`) so the provider (e.g. MapTiler) can be swapped by
  changing a single constant. A provider that needs a key must keep it out of git.
- Each style's background colour (copied from its `background` layer) is the
  MapView's `foregroundLoadColor`, shown until its first frame; MapLibre's
  default beige was the light flash before the dark map (issue #9, seen on screen
  recordings).
- **Map labels** follow the app language (`name:it` / `name:en`), falling back to
  the local name (`name`).
- **Attribution:** "© OpenStreetMap contributors" plus the tile provider
  (OpenFreeMap, © OpenMapTiles) always visible in a corner of the map (OSMF
  guidelines), and listed with links in the About screen. MapLibre's own
  attribution button and logo are disabled to avoid duplicates.

## Markers and clusters

- 24k points, clustering is mandatory. Use MapLibre's built-in GeoJSON source
  clustering (`GeoJsonOptions().withCluster(true)`), not per-marker annotations.
  Stations reach MapLibre as a GeoJSON string built off the main thread.
- **Clusters:** radius by station count 9/12/16/21/27 dp (2–9, 10–49, 50–199,
  200–999, 1000+), 30% fill with a solid 2 dp outline, label with a halo,
  grouping radius 40 px (constants in `StationLayers`).
- **Cluster colour** is its own pair (`ClusterColorLight` dark blue on the light
  map, `ClusterColorDark` pale blue on the dark map): it follows the map's
  darkness, not the app theme. On the dark map its colour is only moderately
  different from the grey "average" marker (ΔE ≈ 11); the form (translucent ring
  + "da" label vs small solid disc) keeps them apart.
- **Cluster labels:** the station count inside the circle; the "from" price in a
  rounded pill (surface fill, cluster-colour outline, stretchable image +
  `icon-text-fit`) under the circle, shown only where there is room. Pills avoid
  each other and an invisible collision box over 60% of every circle (100% hid
  most prices at national zoom). Tapping a pill zooms like the circle. Which
  prices count: `fuel-prices.md`.

## Camera

- MapLibre gotchas: a circle fit leaves camera padding behind (so `Show` sets its
  padding explicitly), and `scrollBy` doesn't end in a camera-idle event (the
  camera saved for rotation misses it): use `animateCamera`.
- **Saved camera** (issue #21): `MapCamera` = view centre, zoom, bearing, tilt
  (the Saver still loads the old 3 values); a rebuilt map starts from all of them
  and reports bearing/tilt once, so the compass shows. The pan of
  `BringIntoView`/`Reveal` moves the target in projected metres: a pan in screen
  pixels falls short on a tilted map.
- Any camera move that isn't immediate goes through `AutoCamera`: `near-me.md`.
- **Compass:** MapLibre's own compass is off (it sat under the search bar,
  untappable). Our `ui/map/CompassButton.kt`: 40 dp round button, same surface and
  2 dp shadow as the other controls, centred 12 dp above the my-location FAB and
  moving with it (`fabPlace`: lifted above the sheet, beside a side navigation
  bar); shown only while bearing or tilt > 0.5° (fade); needle north half ink
  blue (never red), turned at draw time (no recomposition per frame); tap =
  `CameraMove.ResetNorth` (bearing 0, tilt 0, 400 ms). Label "Reset to north" /
  "Riorienta a nord". `LIFT_CLEARANCE` 200 dp so a tall sheet covers the compass
  rather than pushing it into the top controls. adb can't rotate or tilt the map:
  tested with a temporary long-press listener that turns it (DEVELOPMENT.md
  "Full-screen map").
