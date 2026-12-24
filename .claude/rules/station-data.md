---
paths:
  - "android/**/fuelup/data/{StationRepository,StationData,DataSource,RemoteFetcher,RefreshPolicy,DownloadProgress,DataDateLabel}*.kt"
  - "android/**/fuelup/ui/map/{MapViewModel,DataStatusCard,DataDateText,FirstRunCard,MapTopControls,MimitNote,PricesAtFormat}*.kt"
  - "android/tools/test-server.py"
---

# Station data in the app: download, cache, date label

In full, with what wraps per width and font: DEVELOPMENT.md "Station data",
"First-run progress". Failures are tested with the test server: DEVELOPMENT.md
"Testing failed downloads". Costs: DEVELOPMENT.md "Performance".

## Sources and refresh

- At most one refresh a day, cached on device, works offline from cache, shows the
  data date and a clear error state. Any network, no Wi-Fi-only setting.
- Two sources (`data/StationRepository.kt`): the published copy when it holds the
  newest possible date (1.5 MB; also when both have the same date); else MIMIT's
  two CSVs (7.5 MB, date checked first via `Range: bytes=0-63`) cleaned on the
  phone by `android/core` with the same safety checks, when newer than cache and
  copy; else the copy if newer than the cache. If either fails (no answer, empty
  or wrong file), the other is tried, each at most once (issue #18). MIMIT's two
  files download in parallel (#19; one failing stops the other, first failure
  decides).
- **Refresh rule** (`RefreshPolicy`): no network if the cache already has
  yesterday's data; otherwise ask at most hourly (Retry overrides); download only
  if date or checksum changed.
- **"Update data now"** (Settings → Data): always fetches meta.json (ignores the
  hourly limit and the same-date rule), downloads only if date or checksum changed,
  shows the outcome and when the server was last checked (`last_meta_check`); a
  failed check doesn't count as checked.
- **MIMIT from abroad:** it answered only Italian IPs from 16 Oct to 3 Dec 2026
  (issue #4), and users abroad (foreign SIMs roaming, VPNs, foreign Wi-Fi) got only
  the copy; since then GitHub's runners reach it again, not checked from a phone
  abroad. The app never uploads anything from phones.
- Settings → Data shows the source ("Fonte: scaricati dal Ministero (MIMIT)" /
  "copia pubblicata da FuelUp"); the "Ministry only answers from Italy" note only
  when the last refresh that contacted a server got no answer from MIMIT but did
  from the copy's site, the outcome isn't "offline" and the prices on screen are
  the copy's (issue #15, `MapUiState.showMimitNote`). About explains both.

## Decisions

- parsing: kotlinx.serialization, streamed from the cached file; prices as
  `List<LongArray>` (no boxing)
- cache: plain files in `filesDir/data/` (not Room: the whole dataset is needed in
  memory, no queries); a download is checked against meta.json (size, SHA-256,
  schema, date) before atomically replacing the cache; `origin` file records the
  source (missing = published copy)
- background work: loaded on app start by a ViewModel with coroutines (no
  WorkManager: data only matters while the app is open)
- network: `HttpURLConnection` (gzip built in), 10 s connect / 30 s read timeouts;
  a timeout counts as no answer ("offline" only if neither source answered)
- unknown major `schemaVersion`: keep the cache, show "please update"
- the app's test fixture must match `android/core`'s output: `mimit-data.md`

## Data date label (issue #2, `data/DataDateLabel.kt`)

- Italian time; "Prezzi di ieri" for yesterday's data, else short weekday + date
  ("Prezzi di mar 06/10"; no time, always 08:00); never a warning for the newest
  possible data (the day before yesterday until the morning publication); a neutral
  second line "Nuovi prezzi in ritardo" / "Update delayed" only when older than
  expected, with the freshness alarm's 14:00 deadline. Re-evaluated at midnight,
  14:00 and on resume.
- About explains MIMIT publishes the previous day's 08:00 prices each morning.
  Settings' "Update data now" results use the same words (`ui/map/DataDateText.kt`,
  "Già aggiornato (prezzi di ieri)").
- A long pill text wraps beside the fuel button (#13); the button goes under the
  pill only when the room left is under 6.8 × the title size + 40 dp
  ("Caricamento…", the longest word, takes 6.5–6.6), so it never moves with the
  text: on 360 dp phones at 130% font (petrol/diesel, except English Self) and on
  the Redmi at 130% with "· Servito". The date/spinner is a `FlowRow` (in a `Row` a
  wrapped date left the spinner no width). Compose draws 14 sp as 18.8 dp at 130%:
  check widths on a device, not by scaling.
- Texts stay short (#11): start-up "Caricamento…" (status `ReadingCache`: reading
  the cache, never "Download"), short errors over saved prices ("Verifica non
  riuscita", "Aggiorna l'app"; Settings → Data keeps the long update-required
  sentence and explains a failed automatic check in full).
- Without prices, past the cache read, a first-run card replaces the pill (issue
  #19, `ui/map/FirstRunCard.kt`): "Download prezzi… 42%" + bar (MIMIT's two files
  as one percentage), "Preparazione prezzi…", errors with Retry under them; beside
  the fuel button, which goes under it below 180 dp (test server `rate=`).
