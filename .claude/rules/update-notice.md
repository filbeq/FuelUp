---
paths:
  - "android/**/fuelup/ui/update/**"
  - "android/**/fuelup/data/AppUpdate*.kt"
  - "android/app/src/test/resources/fixtures/releases.json"
---

# Update notice (issue #7)

Reasons and how to test: DEVELOPMENT.md "Update notice".

- 3 s after the app comes to the front, at most once per Italian calendar day, it
  reads GitHub's list of releases (not `/releases/latest`: that skips
  pre-releases); independent of prices, MIMIT and the publish workflow.
- Any answer, also an error or the shared-IP limit (60/hour, no token, ETag
  useless), counts as today's check; no answer doesn't. Every failure is silent.
- Counted: tag `vX.Y.Z`, uploaded APK, page in this repo, higher than installed.
  Only the version is saved, the link is rebuilt from it.
- Notice: Material dialog, once per version (counted when it appears), "Scarica"
  opens the release page (never a download or install in the app).
- It waits for the tutorial and the first download, and while search, fuel panel,
  a station, a near-me message or another screen is open; **errors never hold it
  back** (owner's decision: when prices fail, the update may be the cure).
- Row at the top of Settings until updated.
- FuelUp Dev and measure: off unless `-PreleasesUrl=`. A Play Store build must
  use `-PupdateCheck=false`.
