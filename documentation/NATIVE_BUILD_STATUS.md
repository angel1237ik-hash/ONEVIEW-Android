# ONEVIEW — Native Build Status (Verified Green in CI + API 34 Emulator)

Last updated: **2026-12-30**

## Latest Verified Green CI Runs (`dfbc26a834`)
- **Repository & Branch:** `angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Commit:** `dfbc26a834` (`versionCode = 3`, `versionName = "0.3.0"`)
- **Build Workflow Run:** [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) (`ONEVIEW Android Build`, **`2m 25s`**, all active steps green)
  - `Run JVM Unit Tests` (**11 test classes, 79 `@Test` methods, 33 fixtures**) — **PASSED**
  - `Run Android Lint`, `Verify offline-first manifest invariant`, `Inspect Built APK & Report Counts` — **PASSED (`0` forbidden permissions)**
  - **Direct-Install Raw APK (`HTTP/1.1 200`):** **`20,921,311` bytes**, SHA-256 `b5808f5300be352def926373abcd543efd9b8235c60dfc89885a296c7151e02c`, `178` ZIP entries, `17` DEX files, strictly AndroidX `.so` libs
  - `oneview-debug-apk` (`19.4 MB`, `sha256:aff123b2...`) & `oneview-android-reports` (`90 KB`, `sha256:9df55133...`)
- **Runtime & Release Workflow Run:** [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162) (`ONEVIEW Android Runtime & Release Validation`, **`4m 42s`**, both jobs green)
  - **Headless Android 14 (API 34, Pixel 6) Emulator:** `6/6` instrumented suites **PASSED** (`115.496s`), **`17` PDF opens (`ESPIPE` pipe incl.), `21` page renders, `42` screenshots (`3.3 MB`), `0` crashes/ANRs**
  - **Unsigned Release APK & `.aab`:** `app-release-unsigned.apk` (**`1,809,177` bytes**, `sha256:bc00d4b3...`, R8 + resource-shrunk, non-debuggable, `0` forbidden permissions) & `app-release.aab` (**`4,471,341` bytes**, `sha256:0ed978dd...`)

## Prior Verified QA Audit Green CI Build (Run `#52774322552`)
- **Commit:** `2e0d3e6b13` (`versionCode = 3`, `versionName = "0.3.0"`)
- **Workflow Run:** [`#52774322552`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52774322552) (Job `163346827283`, duration: **141s / 2m 21s**)
- **Verified Direct-Install APK:** `20,904,696` bytes (SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`)

## Prior Verified Green CI Build (Milestone 3 — Run `#52582978341`)
- **Repository & Branch:** `angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Commit:** `bc62cb8bc3`
- **Workflow Run:** [`#52582978341`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52582978341) (Job duration: **3m 6s**)
- **Verified Passing Steps:**
  - `Set up JDK 17` / `Set up Android SDK` / `Install Android SDK 36 components` — **PASSED**
  - `Validate Gradle Wrapper` / `Verify Gradle Wrapper & Projects` (Gradle `9.6.0`) — **PASSED**
  - `Compile Debug Kotlin (includes KSP & Room)` — **PASSED**
  - `Assemble Debug APK` — **PASSED**
  - `Run JVM Unit Tests` (all 9 test classes & 30 genuine binary/text fixtures) — **PASSED**
  - `Run Android Lint` (`0` errors after lowercasing `macroenabled` MIME filters) — **PASSED**
  - `Verify offline-first manifest invariant` (`0` `INTERNET` / storage permissions) — **PASSED**
  - `Upload Debug APK artifact` & `Upload Build Logs, Test & Lint Reports` — **PASSED**
- **Verified Artifacts:**
  - `oneview-debug-apk`: **19.3 MB** (`sha256:e753b3e28d18f71d020ed8d4a973b40ec2b9d9aed7dde84d3c806fcb66a4b4b3`)
  - `oneview-android-reports`: **84.1 KB** (`sha256:c23206dee032b024d06bab6f52b2b87edf2432a784eef4f18c091a0015131804`)

## Milestone 3 Verification Matrix (CI vs Device)

| Check | Status | Notes |
| :--- | :--- | :--- |
| New external Gradle dependencies | **NONE** | Pure Kotlin + Android framework APIs; APK size remains **19.3 MB**. |
| Real fixture generation | **VERIFIED** | 30 genuine binary/text fixtures in `android/app/src/test/resources/fixtures/`, 27 in `/test-samples/`. |
| `:app:compileDebugKotlin` (including KSP & Room) | **PASSED (CI `#52582978341`)** | Verified cleanly on GitHub Actions `ubuntu-latest`. |
| `:app:assembleDebug` | **PASSED (CI `#52582978341`)** | Produced signed debug APK **19.3 MB**. |
| `:app:testDebugUnitTest` | **PASSED (CI `#52582978341`)** | All 9 unit/integration test classes passed cleanly. |
| `:app:lintDebug` | **PASSED (CI `#52582978341`)** | Fixed 9 `IntentFilterMimeType` errors from run `#52582210783`; now **0 errors**. |
| Physical-device / emulator runtime testing | **BLOCKED (No Device)** | No physical Android device, emulator, or `adb` is available in this environment. Install `oneview-debug-apk` on hardware to test interactive gestures, `PdfRenderer`, `WebView`, and `ACTION_VIEW`/`ACTION_SEND` intents. |
