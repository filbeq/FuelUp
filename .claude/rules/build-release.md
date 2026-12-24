---
paths:
  - "android/**/*.gradle.kts"
  - "android/gradle.properties"
  - "android/gradle/**"
  - "android/app/proguard-rules.pro"
  - "android/app/lint.xml"
  - "android/app/src/*/AndroidManifest.xml"
  - "android/app/src/debug/**"
  - ".github/workflows/release.yml"
  - "release-notes/**"
  - "android/**/fuelup/PerfLog.kt"
  - "android/**/fuelup/map/{StartupProbe,MapRequestLog}.kt"
---

# Build, build types, releases

How-to, signing setup and the release test checklist: DEVELOPMENT.md "Releases".
Before the Play Store: DEVELOPMENT.md "Before the Play Store".

- **Toolchain:** AGP 9 (Kotlin is built in: do not apply
  `org.jetbrains.kotlin.android`), Compose compiler plugin matching the Kotlin
  version, version catalog in `gradle/libs.versions.toml`. minSdk 26, targetSdk
  36, compileSdk 37 (required by current AndroidX). Open/build the `android/`
  folder, not the repo root. Lint's only warning is `OldTargetApi` (targetSdk
  36): accepted for now.
- **Debug builds:** id `io.github.filbeq.fuelup.debug`, name "FuelUp Dev", "DEV"
  badge on the icon (`src/debug/res`), installed next to the release app.
  arm64-only to keep installs small; the release APK has arm64-v8a +
  armeabi-v7a (~25 MB, every real phone; x86/x86_64 left out).
- **Measure build:** build type `measure` = release-like (R8, not debuggable,
  profileable), debug key, installed as FuelUp Dev over the debug build (no
  `run-as` while installed: snapshot first). Logging in
  `PerfLog`/`StartupProbe`/`MapRequestLog`, gated on `BuildConfig.PERF_LOG` (off
  in release, removed by R8); the request log needs `compileOnly` OkHttp equal
  to MapLibre's (check on MapLibre upgrades). How to measure: DEVELOPMENT.md
  "Measuring start-up".
- **Manifest:** explicit `INTERNET` permission. MapLibre's library manifest also
  declares `ACCESS_WIFI_STATE`: removed in our manifest (`tools:node="remove"`).
- **Releases:** GitHub Releases only for now, GPL-3.0 (© filbeq; LICENSE,
  THIRD_PARTY_NOTICES.md, legal notice in About). R8 + resource shrinking on;
  `proguard-rules.pro` holds only rules proven necessary.
- **Version:** `appVersionName` in `app/build.gradle.kts` is the single version
  source; versionCode = MAJOR×10000 + MINOR×100 + PATCH. Versioning (owner's
  decision, 2026-12-12): any new user-visible feature → MINOR + 1, PATCH back to
  0; only bug fixes and/or performance improvements → PATCH + 1; MAJOR stays 0
  until the owner decides 1.0.0 (stable app, or the first Play Store release).
- **Signing:** PKCS12 keystore outside the repo (owner's, backed up), from env
  vars in CI or git-ignored `android/keystore.properties` locally; none →
  unsigned APK. Secrets: `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
  `RELEASE_KEY_ALIAS`.
- **Workflow** `.github/workflows/release.yml`: tag `vX.Y.Z` (must match
  appVersionName, needs `release-notes/X.Y.Z.md`) → tests, lint, signed APK,
  `gh release create` (pre-release while 0.x) with APK + R8 mapping; manual run =
  dry run (artifact only).
- **Play Store build:** must use `-PupdateCheck=false` (no update notice).
