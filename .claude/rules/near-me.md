---
paths:
  - "android/**/fuelup/data/{Nearby,MapArea,UserLocation,Geo}*.kt"
  - "android/**/fuelup/ui/map/{MapScreen,NearMe,Nearby,SearchArea,AutoCamera,MapOverlays,ListScroll}*.kt"
  - "android/**/fuelup/map/{UserLocationLayers,CircleFrame}*.kt"
---

# Near me, area list, launch, automatic camera moves

Reasons, measurements and test tips: DEVELOPMENT.md "Near me", "Area list".

## Automatic camera moves (issue #17, `ui/map/AutoCamera.kt`, unit-tested)

- The latest user action wins. A move made later than asked for (position found,
  list measured when the first download ends, sheet settled) is dropped if the
  user has moved the map (gesture, cluster tap) or picked another place since;
  then "Search this area" shows. Location button and another radius ask again.
  State saved across rotation. Any new non-immediate camera move must use it.
- Nothing is framed while the position is being found (`circleSpace`), and a
  town's list opens on the end of its own camera move, not on "idle".

## Launch

- If the location permission is already granted, the app opens on the user (never
  asks at launch): a last-known fix up to 10 min old at once, else a fresh one
  (20 s); 5 km circle framed for that view only (`radiusOverrideKm`, the saved
  radius stays for the button; a chip clears it), list on its first two stations
  (issue #26), or on its header (#48, below).
- The circle waits for the list and is framed once: map on the user 0.52 s later
  than before (901 → 1423 ms), accepted by the owner; don't undo it for speed.
- Nothing shown while locating, failures silent. After a last-known fix a fresh
  fix follows in the background: it updates position, list and search distances,
  and re-frames only if it moved > 500 m (`Nearby.movedEnough`) and the user
  hasn't moved the map. Once per fresh start (not after rotation). Debug log:
  `launch fix` in FuelUpPerf.

## Position

- **Permission:** asked only on a tap: the my-location button (a regular-size
  FAB, bottom right of the map, lifted above the sheet) or the tutorial's page 6;
  foreground only, never background. Approximate and precise are requested
  together: on Android 12+ the user picks (approximate is enough).
  Approximate-only was tried first, but on Android ≤ 11 such apps can't use GPS
  and the network source alone stayed silent on the test phone. The choice in the
  Android 12+ dialog is untested.
- The app works fully without it. Refused, refused for good (button to the app's
  settings page), location off (button to location settings) and "no position"
  each get a localized explanation in the sheet.
- **Fix:** at launch if already allowed, and one per tap (no tracking), platform
  `LocationManager` (no Google Play services), racing fused/network/GPS (GPS only
  if precise is allowed), 20 s timeout, recent last-known fix used first. Kept in
  memory only; never saved or sent.

## Circle and marks

- Drawn honestly: a translucent disc of the reported accuracy plus a small centre
  mark (no precise-looking dot); the search radius as a circle (thin dashed line,
  very light fill). Teal, by the map's darkness (`LocationColor*`; exception in
  `ui-style.md`); the disc has no outline, the dot a white ring. Disc and circle
  lie under the stations; the centre mark is a symbol above them, so colliding
  price labels/pills (a nearby cluster's "from" pill too, by design) are left out
  rather than half-covered. Shown only while "near me" is open.
- The camera fits the circle whole and centred between the top controls and the
  sheet, 16 dp clear, also of the FAB, compass and credits (`map/CircleFrame.kt`,
  `CIRCLE_MARGIN_DP`; what covers the map: `ui/map/MapOverlays.kt`, tested on many
  screens by `MapOverlaysTest`).
- Where the circle above two stations would be under 100 dp across
  (`SMALLEST_CIRCLE`, issue #48), near me opens on the list's header, at launch
  and with the button: `MapOverlays.opensOnHeader`, decided once per opening,
  before the framing; nothing later decides it again. Never in the side panel.
- The camera fits the circle only for a new fix or radius while "near me" is open
  (last fit saved across rotation); the saved camera is the view's centre, since
  after a fit MapLibre keeps the padding in the camera target.

## The list

- In the station sheet when no station is selected: radius chips 5/10/20 km
  (default 10 km: median ~40 stations, ≥ 3 in 99% of places, measured), sort Price
  (default; "to verify" last) / Distance, both saved and read when
  `NearMeViewModel` is created, like the fuel choice.
- Rows: class icon and words, price, brand, distance as the crow flies (whole km
  when the fix is worse than 500 m), motorway badge, report age. A row selects the
  station and shows it (the sheet is lowered first, so the station opens collapsed
  with the chosen fuel); Back returns to the list (collapsed, even if it was
  expanded).
- Only the header (title, sort, radius) is fixed; all rows scroll in one list,
  back at the top when the sheet collapses.
- A re-ordered list goes to its top after a user choice, or if it was there; a
  rotation or a restored app is not a choice (`listGoesToTop`).
- Positions by drag or swipe, one step each: full ↔ two stations ↔ header ↔
  closed; a long drag let go at the bottom closes (by place, never speed).
- Empty-map tap: with a station selected, leaves it (back to the list as it was,
  or nothing); otherwise lowers the list to its header: title, order and radius
  (kept, so the circle on the map stays explained). Title, drag up or the location
  button bring it back. Back: station → list → collapsed → closed; minimised →
  closed.

## Area list (issue #1)

- The near-me list (`NearbyList` + an `AreaListInfo`) for a part of the map
  (`data/MapArea.kt`: four corners of the free area above a collapsed list /
  beside the panel, Mercator point-in-quad). Opened by a municipality search
  ("Around Pisa (PI)": nearby towns' stations in the frame are listed, so never
  just the town's name) or "Search this area" ("In this area").
- Never changes live: a user move (drag, pinch, cluster tap) with a list open
  (area, or near me located, also minimised) shows the button above the list,
  level with the FAB (wide: centred in the free map).
- Limit: area's longer side ≤ 80 km (`MAX_SIDE_KM`), a size not a zoom (Rome
  frames at z8.8; tablets); larger → "zoom in to see prices", fills in by itself
  once small enough.
- Header: no radius chips, sort switch on its own line; "distances from the centre
  of the area" when no position and Distance order. Rows: municipality + distance
  when known.
- Exclusive with near me; FAB switches back; the launch fix doesn't replace an
  open area list.
- The area is read from the map when needed (`MapViewport`), never kept from a
  camera stop, and once more after a new list is laid out (issue #20).
