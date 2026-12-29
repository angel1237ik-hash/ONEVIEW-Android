# ONEVIEW — Native Build Status (Milestone 2 Pending CI)

Last updated: **2026-12-29**

## Last Verified Green CI Baseline (Milestone 1.3 — Run `#52575227593`)
- **Repository:** `https://github.com/angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Commit:** `6d44c0d` (`fix(deps): align library versions to resolve AAR metadata conflicts`)
- **Run:** [`#52575227593`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52575227593) — **PASSED** in 2m 50s (`17:29:48Z` → `17:32:38Z`)
- **Verified Passing Steps:** SDK 36 setup, Gradle wrapper validation, `gradlew projects`, `compileDebugKotlin` (KSP & Room, 38s), `assembleDebug` (37s), `testDebugUnitTest` (7s), `lintDebug` (49s), offline-first manifest invariant (<1s).
- **Verified Artifacts:** `oneview-debug-apk` (**19.1 MB**, `sha256:73e45ee8d22d3bed31968a9fe68655f63cf43db490dd46bfb5f98b797a40fdae`), `oneview-android-reports` (**75 KB**).

## Milestone 2 Local Changes Status (NOT Yet Compiled in CI)

| Check | Status | Evidence |
| :--- | :--- | :--- |
| Kotlin lexer / delimiter / string audit | **PASSED** (`Static review completed`) | Scanned all **41 `.kt` files**; caught and fixed a raw-string triple-quote syntax issue in `StructuredParsersTest.kt` line 40; **0 errors remaining**. |
| `AndroidManifest.xml` XML & permission audit | **PASSED** (`Static review completed`) | Valid XML; scoped `ACTION_VIEW` (4 groups), `ACTION_SEND`, and `ACTION_SEND_MULTIPLE` filters (91 MIME entries total); zero `INTERNET`, `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, or `WRITE_EXTERNAL_STORAGE` `<uses-permission>` entries. |
| New dependencies added | **NONE** | Pure Kotlin + standard JDK/Android APIs; no Gradle version changes since green run `#52575227593`. |
| GitHub Actions `:app:compileDebugKotlin` (Milestone 2) | **PENDING SYNC** | Waiting for Milestone 2 changes to be synced to `angel1237ik-hash/ONEVIEW-Android` (`main`). |
| GitHub Actions `:app:assembleDebug` (Milestone 2) | **PENDING SYNC** | Not claimed passed until CI completes. |
| GitHub Actions `:app:testDebugUnitTest` (Milestone 2) | **PENDING SYNC** | New tests (`SafeZipAndXmlTest`, `StructuredParsersTest`, `EpubParserTest`, `OfficeParsersTest`) + updated `FormatRegistryTest` and `SignatureSnifferTest` awaiting CI run. |
| GitHub Actions `:app:lintDebug` (Milestone 2) | **PENDING SYNC** | Not claimed passed until CI completes. |
| Emulator / physical-device runtime & intent tests | **BLOCKED** | No Android emulator, device, or `adb` available in this environment. |

## Note on Exact Test Counts & APK Internal Metrics
Unauthenticated GitHub artifact downloads require login (`HTTP 401`), so individual JUnit XML test counts and lint warning totals live inside `oneview-android-reports` on each GitHub Actions run page.
