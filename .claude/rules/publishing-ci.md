---
paths:
  - ".github/workflows/**"
  - "pipeline/**"
---

# Publishing the data, freshness alarm, CI

How it all works, job by job, with the email table: DEVELOPMENT.md "Continuous
integration", "Data publishing", "Freshness alarm". Releases: `build-release.md`.

- **MIMIT and GitHub's runners:** from 16 Oct to 3 Dec 2026 MIMIT answered only
  Italian IP addresses (issue #4). Since 3 Dec GitHub's runners reach it again
  (55 of 60 checks on 6–20 Dec; the rest timed out). Writing to MIMIT is not
  needed for now (the draft is kept locally, never on GitHub).
- **Publishing** (`publish-data.yml`): jobs check → build (`:core:test`, CLI) →
  deploy to Pages via `actions/deploy-pages` (never commit daily data to
  `main`) → alarm → resumed. Crons 07:10, 08:40, 10:10, 13:10 UTC: GitHub starts
  scheduled runs late (Oct 2026: ~5 h, ~half dropped; 6–20 Dec 2026: 5–21 h,
  none dropped); 13:10 is after the 14:00 Italian deadline in both DST states.
- `check` (`freshness needs-publish`) skips the build when MIMIT's `Estrazione
  del` date equals the published `dataDate`, and when MIMIT is unreachable
  (green, warning).
- Backoff: MIMIT reachable but published data older than the day before
  yesterday (`stale`) → only the first scheduled run that starts each day builds
  (earlier runs read with `gh run list`), one failure email a day.
- `resumed`: after a stale gap, a successful deploy comments on issue #4
  (notifies the owner). Spurious comments: #24.
- Manual run always builds; input `dry_run_published_date` = alarm only.
- **Freshness alarm** (`alarm` job): fails, so GitHub emails the owner, when
  MIMIT is reachable and has had newer prices for > 3 h, or yesterday's prices
  aren't published by 14:00 Italian time. Not after a successful deploy (Pages
  may serve the old meta.json for minutes), not in backed-off runs; MIMIT
  unreachable is never a failure. README badge = last scheduled publish run.
  Known gap: a day with every scheduled run dropped emails nothing.
- **Italian host, if ever rented:** a VPS runs a scheduled script (cron) that
  executes the CLI and publishes; never a self-hosted GitHub runner (public
  repo: unsafe, GitHub advises against it).
- **CI** (`ci.yml`): pushes to `main` and PRs changing `android/**`,
  `pipeline/**` or `ci.yml`, never `.md`-only (docs commits run nothing); manual
  run possible; concurrency cancels superseded runs; Gradle cache via
  `setup-gradle`. Jobs: freshness tests, and `./gradlew test lint
  assembleRelease` (unsigned, catches R8 failures).
- **Code coverage** (Kover, only with `-Pcoverage`, no thresholds):
  `coverage.yml`, on `v*` tags and by hand; DEVELOPMENT.md "Code coverage".
