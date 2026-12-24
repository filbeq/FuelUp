---
paths:
  - "android/core/**"
  - "android/cli/**"
  - "pipeline/**"
  - "android/**/fuelup/data/StationData*.kt"
  - "android/app/src/test/resources/fixtures/*.json"
---

# MIMIT data: source files and cleaning

Cleaning rules, safety checks and JSON format in full: `pipeline/README.md`.

## Source files

- Two daily CSV files (URLs verified on the dataset page on 2026-10-01):
  - prices: `https://www.mimit.gov.it/images/exportCSV/prezzo_alle_8.csv`
  - stations: `https://www.mimit.gov.it/images/exportCSV/anagrafica_impianti_attivi.csv`
  - dataset page: https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti
  - metadata PDF: `Metadati_prezzi_carburanti_20260128.pdf`, linked from the
    dataset page: file dated 28 Jan 2026, format **in force since 10 Feb 2026**
    (as the dataset page states)
- Reporting rule (MIMIT, legal basis art. 51 L. 99/2009): operators report
  prices **weekly, and whenever a price rises or falls**. A price not
  re-reported for days is usually just unchanged: show its age neutrally,
  never as a warning. The 8-day cut-off = one week + margin.
- Prices are those in force at **08:00 (Italian time) on the date in the
  `Estrazione del YYYY-MM-DD` header line**; the files are published the next
  morning. Always take the data date from the file, never from "today".
- Units: € per **litre** for petrol, diesel and LPG; € per **kg** for methane
  (CNG, incl. L-GNC) and LNG. Never assume €/l: every fuel carries its unit.

## Format (verified against the real files on 2026-10-01)

- UTF-8 without BOM, LF line endings, field separator `|`, no quoting
- line 1: `Estrazione del YYYY-MM-DD`; line 2: column names
- prices: `idImpianto|descCarburante|prezzo|isSelf|dtComu` (~93k rows)
  - `prezzo`: dot decimal, 3 decimals (`2.049`)
  - `isSelf`: `1` self-service, `0` served
  - `dtComu`: `DD/MM/YYYY HH:MM:SS`, Italian local time (Europe/Rome)
- stations: `idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine` (~24k rows)
  - `Tipo Impianto`: `Stradale` or `Autostradale` (motorway)
  - coordinates: decimal degrees, up to 15 decimals; entered voluntarily by
    operators and "not always verified" (metadata PDF)

## Known quirks

All seen in real data. The parser must be defensive and log what it drops:

- extra `|` inside fields (~110 station rows): a junk
  ` | gestori.prezzibenzina.it` suffix in the station name (once also in
  Gestore). Real separators can have spaces on both sides, so never split on
  `" | "`; rebuild the row using `Tipo Impianto` as an anchor.
- tabs inside names/addresses; leading/trailing and double spaces everywhere;
  some empty station names
- empty coordinates (with empty name) and coordinates padded with spaces;
  zero/out-of-Italy coordinates are possible, handle them too
- coordinates copied from another registration (e.g. "8144 SORRENTO" drawn
  on top of a Ventimiglia station): the pipeline drops a station whose
  nearest same-province station is > 25 km away while another province's is
  over 3× closer (islands pass: nothing else is near them). The count
  varies by day: ~25 in Oct 2026, 40 on the data of 2026-12-20.
- ~140 sites with two registrations at identical coordinates (often the same
  name, e.g. Sarni motorway areas with a separate diesel listing): both are
  kept; the station sheet links the other one ("Also at this location").
- stale prices, some from 2013: drop prices older than 8 days. `dtComu` a few
  minutes after 08:00 of the data date is normal (extraction lag).
- typo prices such as `0.100` or `8.888`: drop via per-fuel plausible bounds
- ~60 distinct fuel names: the standard ones (Benzina, Gasolio, GPL, Metano,
  GNL, L-GNC) plus branded/"speciale" products, with case variants
  (`Gasolio artico` / `Gasolio Artico`, `F101` / `F-101`)
- ~2.3k stations have no price at all
- `Gestore` is often a person's name (sole traders): do not publish it

## Pipeline

- Kotlin: cleaning in `android/core` (plain JVM, no dependencies, also used by
  the app), command line `fuel-data` in `android/cli` (from `android/`:
  `./gradlew :core:test :cli:installDist`, then
  `cli/build/install/fuel-data/bin/fuel-data`, or `--prices/--stations` on
  CSVs). Lines are split on `|` by hand (no quoting). In Python only
  `pipeline/fuel_pipeline/freshness.py` is left (monitoring, Python 3.12
  stdlib), run from `pipeline/`: `python3 -m unittest`.
- Before any data analysis, rebuild `out/` from current code (the CLI) or use
  the published `stations.json`; never a stale `out/` (git-ignored, rebuilt
  only by hand). A stale one once showed stations the pipeline already drops.
- Steps: download → parse both files → join on `idImpianto` → normalize fuel
  types → emit one compact JSON (plus a small `meta.json` with data date and
  schema version).
- Normalize `descCarburante` into a fixed enum: `PETROL`, `DIESEL`, `LPG`,
  `CNG`, `LNG`, `OTHER`; keep the original name for display of special fuels.
  Each fuel also has a unit (`L`/`KG`) and a `std` flag (standard fuel vs
  branded/special product). HVO products have type `DIESEL`, non-standard
  (never to be shown as standard Gasolio: `fuel-prices.md`); `F101`/`F-101`
  stay `OTHER` until their fuel kind is confirmed.
- Times are compared in UTC. In `freshness.py` too: Python ignores UTC offsets
  when comparing datetimes that share a tzinfo, which breaks across DST changes.
- Refuse to write output when the data looks broken (different extraction
  dates, >10% of rows dropped, too few stations/prices), so a bad upstream
  file is never published.
- Unit tests with fixture rows that reproduce the real quirks
  (`android/core/src/test/resources/fixtures/`).

## Contract with the app

- Version the JSON schema; the app must reject unknown major versions gracefully.
- The app's test fixture must match `android/core`'s output: the `:core` golden
  test `BuildTest.outputMatchesTheAppFixture`. After schema changes regenerate
  it with `./gradlew :core:test -PupdateAppFixture` (CI and the publish build
  fail otherwise).
