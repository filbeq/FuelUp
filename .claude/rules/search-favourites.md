---
paths:
  - "android/**/fuelup/data/{StationSearch,Favorites,PlaceNames}*.kt"
  - "android/**/fuelup/ui/map/{MapSearch,FavoritesList}.kt"
  - "android/**/fuelup/map/StationLayers.kt"
  - "android/app/src/main/res/xml/{backup_rules,data_extraction_rules}.xml"
---

# Search, favourites, backup, municipality names

In full: DEVELOPMENT.md "Search", "Favourites", "Municipality names".

## Search

- Offline, over the data on the phone (no geocoding): stations by
  name/brand/address/municipality/province, and municipalities
  (`data/StationSearch.kt`). Every typed word must start a word of the target;
  case/accents/apostrophes ignored; "S." = San/Santo/Santa/Sant' (added on the data
  side only).
- **Ranking:** ≤ 5 municipalities (exact, prefix, words; bigger first) and ≤ 50
  stations (whole-word matches before prefix-only; then sellers of the chosen fuel;
  then nearest to the user's position, else the map centre). Municipalities come
  first only for a place: exact municipality name, or more stations in the matching
  towns than carry a matching brand ("san", "reggio": places; "eni", "api", "ip":
  brands, towns listed after the stations). Rows show the distance when the position
  is known (whole km from 10 km).
- **Index:** sorted vocabulary + word ids per station, built in the background once
  per download (~1 s, +5 MB); a keystroke costs 4–10 ms (≤ 70 ms for 2 letters).
- **UI:** Material 3 `SearchBar` + `ExpandedFullScreenSearchBar`;
  `ExpandedDockedSearchBar` only when wide and >= 480 dp tall (tablets: the dropdown
  fitted one result above the keyboard on a landscape phone). Place of the bar:
  `map-layout.md`.
- A **municipality** result leaves a selected station and frames its stations
  (`CameraMove.FitPoints`), leaving out misfiled ones (> 5× median distance from the
  median point and > 10 km; towns with < 3 stations keep all:
  `Municipality.mainStations`) and opens the area list on that frame
  (`near-me.md`).
- A **station** result selects it and shows it (`CameraMove.Show`, after the sheet
  settles). A selected station without a marker (doesn't sell the chosen fuel) gets
  a hollow dot inside the ring (own one-point source).
- The stations dropped for misplaced coordinates (~25–40 a day) are not searchable
  (owner's choice for now; adding them = new optional `unlocated` key, no schema
  bump, fixture regenerated).

## Favourites

- Star (`IconToggleButton`, outline/filled, ink blue, never yellow) after the
  station name in the sheet/panel. Listed when the search opens with an empty query,
  above the hint (`ui/map/FavoritesList.kt`), newest first: chosen fuel's price +
  class, municipality, report age, distance when "near me" has a position (whole km
  from 10 km).
- Stored as JSON in their own SharedPreferences file `favorites`
  (`data/Favorites.kt`), keyed by station id, with last-seen labels, coordinates and
  `lastSeen` data date.
- A favourite missing from the data is never removed by itself: "not in the data
  since <date>", a star button to remove it, a tap shows its last spot (hollow dot,
  the off-map source); if a station now sits at exactly its coordinates (MIMIT
  re-registered it under a new id), "At this spot now: <name>" moves the star to it
  in place (`Favorites.successor`/`replace`, same-location lookup
  `StationsFile.stationsAt`).
- Map: a small star at the marker's top right, in the cluster colour with an
  opposite-tone outline (`StationLayers.setFavorites`, filter on the station source,
  above the selection ring); none on clusters.
- Recently viewed stations: not done (owner's choice, could be a later step).
- **Backup:** Android Auto Backup and device transfer include **only**
  `sharedpref/favorites.xml` (`res/xml/backup_rules.xml` for Android ≤ 11,
  `data_extraction_rules.xml` for 12+); cache, settings and language stay out. The
  app never sends or reads the backup (Android does, in the user's Google account),
  so the Data safety form still declares nothing collected.

## Municipality names

- Shown in Italian title case everywhere (`data/PlaceNames.kt`, "Reggio
  nell'Emilia"); station names and addresses as MIMIT writes them. 9 names in the
  data differ from ISTAT's spelling, listed in DEVELOPMENT.md; no hard-coded
  exceptions.
