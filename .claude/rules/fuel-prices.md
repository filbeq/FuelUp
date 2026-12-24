---
paths:
  - "android/**/fuelup/data/{FuelChoice,PriceRanking,StationGeoJson}*.kt"
  - "android/**/fuelup/ui/map/{FuelSelector,MapViewModel}*.kt"
  - "android/**/fuelup/ui/station/**"
  - "android/**/fuelup/map/{StationLayers,StationIcons}.kt"
  - "android/core/**/Fuels*.kt"
---

# Fuel choice, price colours, non-standard products

Reasons and measurements: DEVELOPMENT.md "Fuel choice and price colours".

## Fuel filter

- Standard product per type; Self/Servito only for petrol and diesel
  (LPG/methane/LNG are ~90–97% served-only); stations not selling the choice are
  hidden (not greyed).
- **HVO is never presented as standard Gasolio**, anywhere: marker, marker colour
  or shape, lists, station sheet, cluster "from" price, search, favourites (hard
  requirement of #23). In the data HVO products have type `DIESEL` and
  `std: false`: that is not a permission to show them as Gasolio. Today a station
  whose only diesel is non-standard is hidden for "Gasolio". The owner has decided
  how HVO, premium and unknown products will be shown: read the comments of #23
  before touching this; it is not built yet.
- The choice is saved in SharedPreferences, read when `MapViewModel` is created
  (`startState`, not in its start-up coroutine), so the fuel button's first frame
  is the saved choice and the start-up ranks prices once, for it (issue #11). A
  fuel picked before the cache is ready stays (issue #10): the start-up updates
  the state, never replaces it, and ranks again for the new fuel.
- `MapUiState.prices` holds the prices with their fuel; lists, station details and
  search show `rankedChoice`, only the fuel button and panel show `choice`.

## Fuel selector

- One floating button on the right of the map, under the gear or beside it (like
  Google Maps' map-type button), always showing the current choice ("Gasolio ·
  Self"). It opens a modal bottom sheet: fuel chips, Self/Servito, and the price
  legend with a meaning per class (incl. "not compared"). The mode row keeps its
  height for LPG/CNG/LNG (a note instead), so chips don't move when the fuel
  changes. Panel open state survives rotation.
- Fuels are tiles (pump icon + name) with their own colours, an exception to the
  palette rule used **only inside the panel** (`ui-style.md`). The map button
  keeps a neutral pump. Selected tile: thick outline + tinted background + check
  mark. All labels use one size: the largest at which the longest label fits.

## Price colours

- Compare with the median of the 25 nearest stations (same fuel/mode, 50 km),
  classify by cents (±2 c), never by rank (prices are clumped, e.g. Eni 1.990
  nationwide). Separate groups: motorway (8 nearest, 100 km) and duty-free
  Livigno.
- Prices ≥ 35 c below (GPL 20, CNG/LNG 50) are "to verify": visible, never
  "cheap". Thresholds per fuel in `PriceRanking.THRESHOLDS`.
- Colours never depend on the visible area.
- Cluster "from" prices exclude prices "to verify" and duty-free Livigno
  (`StationLayers.fromPrice`).
- Colour-blind safety: every class has a distinct marker shape and the sheet says
  it in words; colour is never the only signal.
- Prices and units: localized number/currency formatting with the fuel's own unit
  (e.g. `1,849 €/l` vs `€1.849/l`, and `1,794 €/kg` for methane).
