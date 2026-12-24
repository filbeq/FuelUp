---
paths:
  - "android/**/fuelup/ui/**"
  - "android/**/fuelup/map/{MapProvider,StationIcons}.kt"
  - "android/app/src/main/res/**"
---

# UI style: palette, surfaces, texts

## Palette

- "Ink blue", Material 3 schemes generated from seed `#2F5DA8` (Google's Material
  colour algorithm; secondary/tertiary in the same blue family). Chosen over violet
  and graphite after on-phone screenshots. In `ui/theme/Color.kt`, mirrored in
  `res/values*/colors.xml` (window background, launcher icon `brand`).
- Rule: **UI colours never green and never orange/red**, so they can't be confused
  with the price colours. Checked: WCAG AA text contrast (6.2:1 or more) and ΔE2000
  ≥ 20 from the price colours under normal vision and simulated protan/deutan/tritan
  vision.
- Exceptions, all the owner's decisions; a new one needs the owner too:
  - **Fuel tiles, only inside the fuel panel** (`fuelColor`): Benzina green, Gasolio
    ochre, GPL purple, Metano azure, GNL indigo, darker tones in light theme.
    Checked: icon contrast >= 3.7:1, and ΔE2000 >= 20 from the price colours (>= 10
    under simulated protan/deutan/tritan; Benzina exempt from "cheap").
  - **Error texts** keep Material's default red (`colorScheme.error`, issue #12).
    They show only when there are no prices on screen (empty map) or in Settings, so
    they can't be confused with an expensive price; the one case over saved prices is
    the pill's "Aggiorna l'app", a text, not a price.
  - **Near me:** the radius circle, its centre dot and the accuracy disc are teal
    (2026-12-22, `LocationColor*`: `#0F5C63` on the light map, `#9BE3E6` on the dark
    one). Nothing else in the UI may be teal or green because of it.
- Clusters have their own colour pair, closer to the grey "average" marker on the
  dark map: `map.md`.

## Theme and surfaces

- Fixed FuelUp light/dark palette, light or dark per the Theme setting (system
  default unless chosen in Settings); no dynamic colour.
- The window theme sets `android:forceDarkAllowed="false"` (issue #5): MIUI's "dark
  mode for apps" (and Android 10+ force dark) recoloured Compose text near-white on
  light surfaces in the light theme; MIUI honours the opt-out (checked on the phone).
- **Floating surfaces:** search bar, gear, date pill, fuel button, bottom sheet and
  side panel share `floatingSurfaceColor()` (`ui/theme/Theme.kt`): white
  (`surfaceContainerLowest`) in the light theme, `surfaceContainerHigh` in the dark
  one; follows the app theme, never the map style. The search field paints its own
  background (`inputFieldColors`). Sheet shadow 3 dp like the side panel; small
  controls 2 dp.

## Texts and languages

- On-screen texts give a concept, not an explanation (CLAUDE.md "UI"); longer text
  only in About, Settings or docs.
- No hard-coded user-facing strings; everything in `strings.xml`: `values/` =
  English (default), `values-it/` = Italian. Adding a language: DEVELOPMENT.md
  "Localization rules".
- Per-app language support (`locales_config.xml`, Android 13+ picker). The APK keeps
  only `en` and `it` resources (`localeFilters`), so library texts never show in a
  third language or a pseudo-locale.
- Fuel type labels come from string resources keyed by the enum; station
  names/addresses stay as provided by MIMIT.
