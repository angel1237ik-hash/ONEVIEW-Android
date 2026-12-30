# ONEVIEW — Native Build Status (QA Audit Verified Green in CI)

Last updated: **2026-12-30**

## Latest Verified Green CI Build (QA Audit — Run `#52774322552`)
- **Repository & Branch:** `angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Commit:** `2e0d3e6b13` (`versionCode = 3`, `versionName = "0.3.0"`)
- **Workflow Run:** [`#52774322552`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52774322552) (Job `163346827283`, duration: **141s / 2m 21s**)
- **Verified Passing Steps (18/18 active green, failure annotation skipped):**
  - `Compile Debug Kotlin (includes KSP & Room)` — **PASSED** (`24s`)
  - `Assemble Debug APK` — **PASSED** (`16s`)
  - `Run JVM Unit Tests` (**10 test classes, 67 `@Test` methods, 33 fixtures**) — **PASSED** (`4s`)
  - `Run Android Lint` — **PASSED** (`39s`)
  - `Verify offline-first manifest invariant` (`0` forbidden permissions in source) — **PASSED** (`0s`)
  - `Inspect Built APK & Report Counts` (`0` forbidden permissions inside compiled APK binary) — **PASSED** (`0s`)
  - `Upload Debug APK artifact` — **PASSED** (`2s`)
  - `Publish direct-install APK release` — **PASSED** (`15s`)
  - `Upload Build Logs, Test & Lint Reports` — **PASSED** (`1s`)
- **Verified Direct-Install APK & Artifacts:**
  - Raw release APK (`HTTP/2 200`): **`20,904,696` bytes** (`application/vnd.android.package-archive`, SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`, 177 ZIP entries, 17 DEX files, only AndroidX `libandroidx.graphics.path.so` & `libdatastore_shared_counter.so`).
  - `oneview-debug-apk` artifact ZIP: **`20,282,232` bytes** (`sha256:b5c00d6ec918a9998e17ba347eb7e365bd71ec8247d433dd635516b70308300d`)
  - `oneview-android-reports` artifact ZIP: **`89,962` bytes** (`sha256:0bf3e269dbdcd56bbaf5d1ecddd5beb9f0ba88c984999a726b2751a81b56911d`)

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
