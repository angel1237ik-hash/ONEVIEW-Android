# ONEVIEW — Native Build Status (Milestone 1.3)

Last updated: **2026-12-29**

## Genuine Status Summary

| Check | Status | Evidence |
| :--- | :--- | :--- |
| Source & resource audit | **PASSED** (`Static review completed`) | All Kotlin files, `AndroidManifest.xml`, adaptive icons, `values/*.xml`, and Gradle scripts verified; no `INTERNET`, `MANAGE_EXTERNAL_STORAGE`, or legacy `kotlin.android`/`kapt` plugins. |
| Gradle Wrapper | **PASSED** (genuine files committed) | `android/gradlew` (8,656 B), `android/gradlew.bat` (2,848 B), `android/gradle/wrapper/gradle-wrapper.jar` (48,462 B, SHA-256 `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`), `gradle-wrapper.properties` pinned to Gradle `9.6.0` (dist SHA-256 `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`). Previously verified via `./gradlew --version` and `./gradlew projects` (`BUILD SUCCESSFUL`). |
| Dependency & metadata resolution | **PASSED** (`Dependency resolution verified`) | Verified POM and `.module` metadata on `dl.google.com` and `repo1.maven.org`. Note: `ksp:2.3.15` embeds `kotlin-stdlib:2.3.20` while `agp:9.5.0` bundles KGP `2.2.10`; KSP `2.2.10-2.0.2` failed AGP 9 `kotlin.sourceSets` validation. |
| Persistent CI configuration | **PASSED** (live & verified) | Synced to `https://github.com/angel1237ik-hash/ONEVIEW-Android` (`main`, commit `bf07105`). Node 24-native workflow ran end-to-end through SDK 36 setup, wrapper validation, Gradle cache, `gradlew projects`, and `:app:compileDebugKotlin`. |
| GitHub Actions `:app:compileDebugKotlin` (KSP & Room) | **PASSED** | Run [`#52571739273`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52571739273) (`bf07105`) completed Step 10 in 64s with **zero errors**. |
| GitHub Actions `:app:assembleDebug` | **FAILED** (fix ready — awaiting push) | Failed at `:app:checkDebugAarMetadata` with **5 issues** (`minCompileSdk=37` vs `compileSdk=36`): `core-ktx:1.20.0`, `core:1.20.0`, `lifecycle-runtime-compose-android:2.11.1`, `lifecycle-viewmodel-compose-android:2.11.1`, `navigation-compose-android:2.10.2`. Fixed in `libs.versions.toml` (`coreKtx=1.18.0`, `lifecycle=2.10.0`, `navigationCompose=2.9.8`). |
| Unit tests (`:app:testDebugUnitTest`) | **PENDING** | Skipped in run `#52571739273` after Step 11 failed. |
| Android Lint (`:app:lintDebug`) | **PENDING** | Skipped in run `#52571739273` after Step 11 failed. |
| Debug APK artifact | **PENDING** | Not generated yet; report artifact `oneview-android-reports` (40,174 B) **was** uploaded in run `#52571739273`. |
| Emulator / physical-device runtime & intent tests | **BLOCKED** | No Android emulator, device, or `adb` available in this environment. |

## Verified Run `#52571739273` Details (`angel1237ik-hash/ONEVIEW-Android`)
- **Commit:** `bf07105` (`main`, `fix(ci): upgrade GitHub Actions to Node 24 majors`)
- **Steps 1–10:** **PASSED** (`Set up job`, `Checkout`, `JDK 17`, `Set up Android SDK`, `SDK 36 components`, `Validate Gradle Wrapper`, `Gradle cache`, `Prepare log dir`, `Verify Gradle Wrapper & Projects` [59s], **`Compile Debug Kotlin (includes KSP & Room)` [64s]**).
- **Step 11:** `Assemble Debug APK` (**FAILED**, `:app:checkDebugAarMetadata` — 5 issues).
- **Step 15 & 17:** Failure-excerpt annotation emitted cleanly and `oneview-android-reports` uploaded (40,174 B).
- **Root Cause Verified Directly on Google Maven:** All 5 issues were `minCompileSdk=37` AARs against `compileSdk = 36`. Exact `<= 36` pins applied to `android/gradle/libs.versions.toml`.

## Single Action Needed to Finish Green CI
Sync the updated `android/gradle/libs.versions.toml` (and `.github/workflows/android-ci.yml`) to `angel1237ik-hash/ONEVIEW-Android` to re-run `assembleDebug`, `testDebugUnitTest`, `lintDebug`, offline manifest check, and `oneview-debug-apk` upload.
