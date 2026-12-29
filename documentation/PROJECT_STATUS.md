# ONEVIEW — Project Status

- **Current Phase:** Milestone 2 (Offline Document-Viewing Engines — Implemented Locally, Pending CI Verification)
- **Last Updated:** 2026-12-29
- **Repository Contents:**
  - `/android/` — Native Android Kotlin + Jetpack Compose project (`com.oneview.app`, `minSdk 26`, `compileSdk 36`, `targetSdk 36`) with genuine Gradle `9.6.0` wrapper (`gradlew`, `gradlew.bat`, `gradle-wrapper.jar`, `gradle-wrapper.properties`)
  - `/.github/workflows/android-ci.yml` — Persistent GitHub Actions Android CI workflow (`compileDebugKotlin`, `assembleDebug`, `testDebugUnitTest`, `lintDebug`, offline manifest check, log/report/APK uploads)
  - `/test-samples/` — Safe, non-sensitive local test documents
  - `/src/` — Secondary React + TypeScript + Tailwind v4 web companion (preserved)
  - `/documentation/` — Continuity docs (`PROJECT_STATUS`, `ARCHITECTURE`, `DEPENDENCIES`, `FORMAT_SUPPORT`, `KNOWN_ISSUES`, `TEST_PLAN`, `CHANGELOG`, `OFFICE_ENGINE_DECISION`, `NATIVE_BUILD_GUIDE`, `NATIVE_BUILD_STATUS`)

## Completed Locally in Milestone 2 (Pending GitHub Actions CI Run)
- **No New External Dependencies Required:** All new offline document engines use pure Kotlin, standard JDK/Android APIs (`java.util.zip`, `javax.xml`, `java.util.Base64`), `kotlinx-serialization-json:1.9.0`, and a locked-down offline Android `WebView`.
- **Safe Offline Parsing Utilities:**
  - `SafeZipReader.kt` — safe path confinement, streaming byte/entry caps, POSIX/USTAR TAR & GZIP-TAR listing, byte formatting, and MIME lookup.
  - `SafeXmlParser.kt` — entity-safe DOM parser compatible with JVM & Android ART, namespace-safe relationship attribute lookup (`attrRel` fixes `p:sldId` `id` vs `r:id` collision).
- **New Offline Document Engines:**
  - `StructuredParsers.kt` — Markdown-to-HTML, RFC-4180 CSV/TSV parser (auto delimiter detection, row/col caps), JSON pretty-printer + warning, XML formatter + safe fallback, RTF-to-HTML converter, and offline HTML/SVG sanitizers.
  - `RichWebDocumentEngine.kt` — renders Markdown, HTML/XHTML, SVG, and RTF offline inside `SandboxedOfflineWebView` (JavaScript, network, and file access disabled) with a Raw Source toggle.
  - `TextDocumentEngine.kt` — enhanced with CSV/TSV interactive table data, JSON pretty-printing + invalid warning, and XML formatting + fallback warning.
  - `OfficeParsers.kt` & `OfficeDocumentEngine.kt` — basic offline views for **DOCX/DOCM/DOTX**, **XLSX/XLSM/XLTX**, **PPTX/PPTM/PPSX**, **ODT**, **ODS**, and **ODP** (with honest encrypted-file detection and clear Level 1 fidelity notes).
  - `EpubParser.kt` & `EpubDocumentEngine.kt` — offline EPUB 2/3 reader with NCX/NAV Table of Contents, chapter navigation, saved reading position, local inline images (2 MB cap), and honest DRM detection.
  - `ArchiveDocumentEngine.kt` — safe streaming browser for **ZIP, CBZ, JAR, TAR, GZ, TGZ** with bounded inline text/image preview inside ZIP/CBZ.
- **UI, Manifest & Unit Tests:**
  - Updated `AndroidManifest.xml` with scoped `ACTION_VIEW`, `ACTION_SEND`, and `ACTION_SEND_MULTIPLE` MIME filters across all supported formats while keeping **zero** network or broad storage permissions.
  - Updated `RichViewerComponents.kt` and `ViewerScreen.kt` with adaptive toolbars (Rendered/Source, Table/Source, EPUB TOC & chapter nav, slide nav & speaker notes dialog, spreadsheet sheet tabs & filter, archive search & preview).
  - Expanded JVM unit test suite to 6 files (`FormatRegistryTest`, `SignatureSnifferTest`, `TextStreamDecoderTest`, `SafeZipAndXmlTest`, `StructuredParsersTest`, `EpubParserTest`, `OfficeParsersTest`). Fixed a Kotlin raw-string triple-quote syntax issue in `StructuredParsersTest.kt` during static pre-CI audit.
- **Honest Level 0 Boundaries Preserved:** Legacy binary Office (`.doc`, `.dot`, `.xls`, `.xlt`, `.xlsb`, `.ppt`, `.pps`), `.odg`/`.odf`, and `.rar`/`.7z` remain transparently at Level 0.

## Verification Gates & Status (Strict Labels)
| Gate | Status | Notes |
| :--- | :--- | :--- |
| Gate 1 — Environment Discovery | Completed | Local sandbox lacks JDK/SDK/Gradle/push token; live GitHub Actions repo confirmed at `angel1237ik-hash/ONEVIEW-Android` (`main`). |
| Gate 2 — Previous Green CI Baseline | **PASSED** (Run `#52575227593`, `6d44c0d`) | Milestone 1.3 baseline verified `compileDebugKotlin` (38s), `assembleDebug` (37s), `testDebugUnitTest` (7s), `lintDebug` (49s), offline manifest check, and `oneview-debug-apk` (**19.1 MB**). |
| Gate 3 — Milestone 2 Static Pre-Flight | **PASSED** (`Static review completed`) | Full Kotlin lexer/delimiter audit clean across all 41 `.kt` files (caught & fixed `StructuredParsersTest.kt` line 40 triple-quote hazard); `AndroidManifest.xml` valid XML with zero forbidden permissions. |
| Gate 4 — Milestone 2 CI Build (`assembleDebug`) | **PENDING** | Awaiting GitHub sync of Milestone 2 changes to `angel1237ik-hash/ONEVIEW-Android` (`main`). |
| Gate 5 — Milestone 2 Unit Tests (`testDebugUnitTest`) | **PENDING** | 7 test classes written locally; not yet executed in CI. |
| Gate 6 — Milestone 2 Android Lint (`lintDebug`) | **PENDING** | Awaiting next GitHub Actions run. |
| Gate 7 — Device / Emulator Runtime & Intent Tests | **BLOCKED** | No Android device, emulator, or `adb` available in this environment. |

## Next Action
Sync the updated workspace to **`angel1237ik-hash/ONEVIEW-Android`** (`main`), then monitor the new GitHub Actions run through `compileDebugKotlin`, `assembleDebug`, `testDebugUnitTest`, `lintDebug`, offline manifest verification, and artifact uploads.
