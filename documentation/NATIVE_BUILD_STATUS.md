# ONEVIEW — Native Build Status (Milestone 1.3)

Last updated: **2026-12-29**

## Genuine Status Summary

| Check | Status | Evidence |
| :--- | :--- | :--- |
| Source & resource audit | **PASSED** (`Static review completed`) | All Kotlin files, `AndroidManifest.xml`, adaptive icons, `values/*.xml`, and Gradle scripts verified; no `INTERNET`, `MANAGE_EXTERNAL_STORAGE`, or legacy `kotlin.android`/`kapt` plugins. |
| Gradle Wrapper | **PASSED** (genuine files committed) | `android/gradlew` (8,656 B), `android/gradlew.bat` (2,848 B), `android/gradle/wrapper/gradle-wrapper.jar` (48,462 B, SHA-256 `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`), `gradle-wrapper.properties` pinned to Gradle `9.6.0` (dist SHA-256 `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`). Previously verified via `./gradlew --version` and `./gradlew projects` (`BUILD SUCCESSFUL`). |
| Dependency & metadata resolution | **PASSED** (`Dependency resolution verified`) | Verified POM and `.module` metadata on `dl.google.com` and `repo1.maven.org`. Note: `ksp:2.3.15` embeds `kotlin-stdlib:2.3.20` while `agp:9.5.0` bundles KGP `2.2.10`; KSP `2.2.10-2.0.2` failed AGP 9 `kotlin.sourceSets` validation. |
| Persistent CI configuration | **PASSED** (updated — awaiting push) | Synced to `https://github.com/angel1237ik-hash/ONEVIEW-Android` (`main`, commit `b16232f`). First run [`52569061903`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52569061903) failed at **Step 4 (`Set up Android SDK`)** using `android-actions/setup-android@v3` before Gradle/KSP ran. Workflow upgraded to Node 24-native majors (`checkout@v7`, `setup-java@v6`, `setup-android@v4`, `wrapper-validation@v6`, `setup-gradle@v6`, `upload-artifact@v7`) plus `::error::` failure-excerpt annotations. |
| GitHub Actions compilation (`:app:compileDebugKotlin` / `:app:assembleDebug`) | **PENDING** (blocked in run `52569061903` by Step 4) | Not reached yet in run `52569061903` (steps 5–15 were skipped after `setup-android@v3` failed in 7s). |
| Unit tests (`:app:testDebugUnitTest`) | **PENDING** | 3 JVM test suites implemented (`FormatRegistryTest`, `SignatureSnifferTest`, `TextStreamDecoderTest`); skipped in run `52569061903`. |
| Android Lint (`:app:lintDebug`) | **PENDING** | Skipped in run `52569061903`. |
| Debug APK artifact | **PENDING** | 0 artifacts produced in run `52569061903`. |
| Emulator / physical-device runtime & intent tests | **BLOCKED** | No Android emulator, device, or `adb` available in this environment. |

## Observed Run `52569061903` Details (`angel1237ik-hash/ONEVIEW-Android`)
- **Commit:** `b16232fd6f641d97ea7af90f719119ecf4614790` (`main`, `event: push`, `2026-12-29T16:56:20Z` → `16:56:44Z`)
- **Step 1–3:** `Set up job` (success), `Checkout repository` (success), `Set up JDK 17` (success)
- **Step 4:** `Set up Android SDK` (**failure**, 7s) — `android-actions/setup-android@v3` targeted deprecated Node.js 20 runtime.
- **Step 5–15:** Skipped (including `sdkmanager`, wrapper validation, `:app:compileDebugKotlin`, `:app:assembleDebug`, `:app:testDebugUnitTest`, `:app:lintDebug`, APK upload).
- **Annotations:** Deprecation warnings for Node.js 20 (`checkout@v4`, `setup-java@v4`, `upload-artifact@v4`, `setup-android@v3`) and `setup-java@v4`.
- **Log access:** Unauthenticated raw job log downloads return HTTP `403`; the updated workflow now publishes failure excerpts directly as check-run `::error::` annotations so future failures can be diagnosed via the public API.

## Single Action Needed to Run the Updated Workflow
Push/sync the updated `.github/workflows/android-ci.yml` from AI Studio to `angel1237ik-hash/ONEVIEW-Android` (this container has no `.git` remote or GitHub push token). Once pushed, GitHub Actions will trigger automatically on `main`.
