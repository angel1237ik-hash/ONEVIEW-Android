# ONEVIEW — Project Status

- **Current Phase:** Milestone 1.3 (Genuine Gradle Wrapper Committed & Persistent CI Hardened)
- **Last Updated:** 2026-12-29
- **Repository Contents:**
  - `/android/` — Native Android Kotlin + Jetpack Compose project (`com.oneview.app`, `minSdk 26`, `compileSdk 36`, `targetSdk 36`) with genuine Gradle `9.6.0` wrapper (`gradlew`, `gradlew.bat`, `gradle-wrapper.jar`, `gradle-wrapper.properties`)
  - `/.github/workflows/android-ci.yml` — Persistent GitHub Actions Android CI workflow (`compileDebugKotlin`, `assembleDebug`, `testDebugUnitTest`, `lintDebug`, offline manifest check, log/report/APK uploads)
  - `/test-samples/` — Safe, non-sensitive local test documents for PDF, misnamed PDF, corrupt PDF, TXT/MD/CSV/JSON/XML, PNG/BMP, and Level 0 `.docx`
  - `/src/` — Secondary React + TypeScript + Tailwind v4 web companion (preserved)
  - `/documentation/` — Continuity docs (`PROJECT_STATUS`, `ARCHITECTURE`, `DEPENDENCIES`, `FORMAT_SUPPORT`, `KNOWN_ISSUES`, `TEST_PLAN`, `CHANGELOG`, `OFFICE_ENGINE_DECISION`, `NATIVE_BUILD_GUIDE`, `NATIVE_BUILD_STATUS`)

## Completed in Milestone 1.2
- **Environment Discovery & Maven Verification:** Verified environment lacks JDK/Gradle/Android SDK (`Strategy A` blocked), confirmed direct HTTPS access to `dl.google.com` and `repo1.maven.org`, and validated every version in `android/gradle/libs.versions.toml` against published POM and Gradle `.module` metadata (`Dependency resolution verified`).
- **AGP 9.5.0 / Kotlin 2.2.10 / KSP Alignment Fix:** Resolved real plugin/metadata incompatibilities caught during `.module` inspection (`kotlin` `2.5.0` -> `2.2.10`, `ksp` `2.3.15` -> `2.2.10-2.0.2`, `coil` `3.7.0` -> `3.3.0`, `kotlinx-serialization-json` `1.13.0` -> `1.9.0`, `coroutines` `1.11.0` -> `1.10.2`) and added `android/gradle/wrapper/gradle-wrapper.properties` (`gradle-9.6.0-bin.zip`) without fabricating `gradle-wrapper.jar`.
- **Core Routing, Detection & Engine Fixes:**
  - `LoadResult.Failure` + `DocumentRouter` now preserve inspected `DocumentMetadata` on all error states so `ViewerScreen` displays real filename, MIME, signature, details, and external-open MIME.
  - Extracted pure JVM-testable `SignatureSniffer` (adding GIF, WEBP, OLE2 magic bytes) and guarded `FileDetector` ContentProvider queries.
  - Added OpenDocument (`odt`, `ods`, `odp`, `odg`, `odf`) Level 0 definition in `FormatRegistry`.
  - Fixed `PdfDocumentEngine` zero-page PDF guard, proportional bitmap sizing (preventing landscape aspect distortion), honest API < 35 encrypted PDF error messaging, and `Result<Bitmap>` page rendering.
  - Extracted `TextStreamDecoder` with UTF-8 / UTF-16 LE / UTF-16 BE BOM handling and exact buffer-boundary truncation detection.
- **Viewer, Intent & Row Menu Fixes:**
  - Aligned `AndroidManifest.xml` `ACTION_SEND` / `ACTION_SEND_MULTIPLE` filters with all verified Milestone 1 MIME types and added `ClipData` URI fallback in `MainActivity.kt`.
  - Fixed `ViewerScreen` password retry nonce, API < 35 encrypted PDF dead-end UI, large-text truncation banner, `PermissionDenied` recovery actions (`Open file again` / `Remove from history`), and edge-to-edge immersive `statusBarsPadding()` + explicit exit button.
  - Replaced single-tap favorite toggle on `OneViewFileRow` with a real contextual `DropdownMenu` (`Open`, `Save`/`Remove from Saved`, `Remove from history`).
- **CI, Tests & Samples:** Added `SignatureSnifferTest.kt`, `TextStreamDecoderTest.kt`, expanded `FormatRegistryTest.kt`, `/test-samples/`, `.github/workflows/android-ci.yml`, and `/documentation/NATIVE_BUILD_GUIDE.md`.

## Verification Gates & Status (Strict Labels)
| Gate | Status | Notes |
| :--- | :--- | :--- |
| Gate 1 — Environment Discovery | Completed | Local sandbox lacks JDK/SDK/Gradle/push token; live GitHub Actions repo confirmed at `angel1237ik-hash/ONEVIEW-Android` (`main`, commit `b16232f`). |
| Gate 2 — Dependency & Sync Audit | `Dependency resolution verified` | Genuine Gradle `9.6.0` wrapper verified on GitHub (`gradle-wrapper.jar` SHA-256 `497c8c2a...`). `ksp = "2.3.15"` configured for AGP `9.5.0` built-in Kotlin. |
| Gate 3 — Native Debug Build (`:app:assembleDebug`) | `Pending` (CI blocked at Step 4 in run `52569061903`) | `android-actions/setup-android@v3` failed before Gradle/KSP started; upgraded to Node 24-native action majors (`setup-android@v4`, etc.) awaiting push. |
| Gate 4 — Unit Tests (`:app:testDebugUnitTest`) | `Implemented` · `Pending` | 3 JVM test suites skipped in run `52569061903` due to Step 4 failure. |
| Gate 5 — Android Lint (`:app:lintDebug`) | `Pending` | Skipped in run `52569061903` due to Step 4 failure. |
| Gate 6 — Launch & UI Verification | `Static review completed` · `Blocked` | Pending APK install on emulator or physical Android device. |
| Gate 7 — Real Document & Intent Verification | `Implemented` · `Blocked` | `/test-samples/` prepared for device/emulator testing. |
| Secondary Web Companion (`/src/`) | `Compiled` (M1.1) | Preserved; browser manual runtime verification `Pending verification`. |

## Next Action
Sync the updated `.github/workflows/android-ci.yml` to `angel1237ik-hash/ONEVIEW-Android` so GitHub Actions reruns with `android-actions/setup-android@v4` and Node 24-native actions (plus `::error::` failure-excerpt annotations if any later Gradle/KSP/Kotlin/Lint step fails).
