# ONEVIEW — Project Status

- **Current Phase:** Milestone 3 + Full QA Audit (**VERIFIED GREEN IN CI — READY FOR DEVICE ACCEPTANCE TESTING**)
- **Last Updated:** 2026-12-30
- **App Version:** `0.3.0` (`versionCode = 3`)
- **Latest Verified Green CI Run:** [`#52774322552`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52774322552) (`2e0d3e6b13`, `2m 21s` total, **20,904,696 bytes** direct-install APK, SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`)
- **Prior Baseline Green Runs:** [`#52772086231`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52772086231) (`913e20aa0f`), [`#52582978341`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52582978341) (`bc62cb8bc3`)

## Completed & Verified in Comprehensive QA Audit (2026-12-30)
- Resolved **18/18 confirmed defects (`QA-001`–`QA-018`)** documented in `/documentation/COMPREHENSIVE_QA_REPORT.md`: bookmark preservation when reading position is disabled (`QA-002`), duplicate-entry ZIP crash fix (`QA-003`), misnamed ZIP/GZIP routing guard (`QA-004`), cumulative TAR skip cap (`QA-005`), UTF-16 BOM XML XXE & internal DTD subset fix (`QA-006`), `PdfRenderer` `ReentrantLock` close/render guard & OOM mapping (`QA-007`), hardened HTML/SVG sanitizers & RTF supplementary Unicode (`QA-008`), extension-less OOXML/`text/x-markdown` MIME aliases (`QA-009`), missing `Web` chip (`QA-010`), corrupt image `onError` state (`QA-011`), compact EPUB bottom bar (`QA-012`), dynamic system bar icon colors (`QA-013`), Settings confirm dialog/toasts/`FlowRow` (`QA-014`), startup cache background thread + grid cards + file sizes + scrollable dialogs + PDF pan reset (`QA-015`), case-insensitive Office XML & EPUB entity unescape (`QA-016`), web companion cleanup (`QA-017`), and CI APK binary inspection step (`QA-018`).
- Added **11 new JVM regression tests** (`QaRegressionTest.kt`) and **3 new fixtures** (`sample_epub2.epub`, `sample_duplicates.zip`, `empty.zip`) — **67 `@Test` methods across 10 test classes and 33 fixtures**.

## Completed & Verified in Milestone 3
- **Critical In-App File Picker Fix (`OneViewNavHost.kt`):** Expanded `openDocumentLauncher` MIME list so users can pick DOCX/DOCM/DOTX, XLSX/XLSM/XLTX, PPTX/PPTM/PPSX, ODT, ODS, ODP, EPUB, HTML/XHTML, SVG, RTF, ZIP, CBZ, JAR, TAR, GZ, and TGZ directly inside ONEVIEW (previously only PDF/text/images were selectable).
- **External Intent & Metadata Hardening (`FilenameHelper.kt`, `FileDetector.kt`, `MainActivity.kt`, `AndroidManifest.xml`, `FormatRegistry.kt`):**
  - Added pure JVM-testable `FilenameHelper` (URL-decoded `%20`/`%2E` names, stripped control chars/slashes, safe dotfile handling, `.tar.gz`/`.tgz` detection).
  - Fixed `FileDetector.readHeaderBytes()` to loop until EOF/256 bytes for slow cloud `ContentProvider`s and detect 0-byte empty files reliably.
  - Added `DocumentError.EmptyDocument` routed before engines inside `DocumentRouter.kt`.
  - Aligned `AndroidManifest.xml` (**117 scoped lowercase MIME entries**) across `ACTION_VIEW`, `ACTION_SEND`, and `ACTION_SEND_MULTIPLE` including lowercase OOXML macroenabled/template types, `application/vnd.comicbook+zip`, `text/x-markdown`, and `application/java-archive` (**0 `<uses-permission>` entries**).
  - Added non-blocking notice when `ACTION_SEND_MULTIPLE` shares multiple files.
- **Memory, Performance & Rendering Hardening:**
  - `PdfDocumentEngine.kt` — fixed `renderer.pageCount` logged after `close()`, added `FileTooLarge` handling on unseekable 100 MB cache limit, and added a bounded **3-page LRU bitmap cache** with clean eviction on `close()`.
  - `OneViewApplication.kt` — clears stale `viewer_tmp/` cache files on app startup (moved to daemon thread in QA pass).
  - `SafeZipReader.kt` & `ArchiveDocumentEngine.kt` — added **standalone `.gz` vs `.tar.gz` auto-detection** (`listGzipAuto`, `readGzipPreviewBytes`), **PK magic validation** in `listZip` so corrupt/empty files throw `ZipException`, encrypted ZIP entry detection (`PasswordRequired`), and clean truncation on oversized TAR payloads.
  - `RichViewerComponents.kt` — fixed **WebView native memory leak** (`DisposableEffect` destroy), removed `html.hashCode()` collision check, wired **100% offline find-in-document search** (`WebView.findAllAsync` / `findNext`), added **power-of-2 downsampling (`decodeSampledBitmap`)** for CBZ/ZIP image previews, made archive entry loading cancellable, and added `PageJumpDialog`.
  - `ViewerScreen.kt` — added offline search bar + next-match button on EPUB, DOCX/ODT, HTML, Markdown, and RTF; tap-to-jump page/chapter/slide counter with 48dp touch targets & TalkBack labels; double-tap zoom + clamped pan bounds on PDF and images; reset search/dialog state per URI; richer File Details dialog (`Size`, `Declared MIME`, `Detected MIME`, `Signature`, `Capability`, `Notes`).
- **Real Test Fixtures & Integration Tests:**
  - Originally generated 30 genuine binary & text fixture files in `android/app/src/test/resources/fixtures/` (27 user-facing files in `/test-samples/`); expanded to **33 fixtures** in QA pass.
  - `RealFixturesIntegrationTest.kt`, `FilenameAndEdgeCaseTest.kt`, and `QaRegressionTest.kt` (**10 JVM test classes, 67 `@Test` methods total**).
- **Legacy Formats Investigation:** Added `/documentation/LEGACY_FORMATS_INVESTIGATION.md` documenting `.7z` (Apache Commons Compress, Apache-2.0 — best Milestone 4 candidate), `.rar` (UnRAR license restrictions), and `.doc`/`.xls`/`.ppt` (80–230 MB LibreOfficeKit bloat vs Apache POI limitations).

## Verification Status (Strict Distinction)
| Check | Status | Notes |
| :--- | :--- | :--- |
| QA Audit CI Build (`#52774322552`, `2e0d3e6b13`) | **PASSED** | `compileDebugKotlin` (24s), `assembleDebug` (16s, `20,904,696` bytes APK), all 18 active steps green. |
| QA Audit JVM Unit & Fixture Tests | **PASSED** | `:app:testDebugUnitTest` (4s) across **10 test classes, 67 `@Test` methods, 33 real fixtures**. |
| Android Lint & Source/Binary Manifest Invariant | **PASSED** | `:app:lintDebug` (39s) + `Inspect Built APK & Report Counts` verified **0 forbidden permissions** in compiled APK binary. |
| Direct-Install Raw APK Release | **VERIFIED LIVE** | `HTTP/2 200`, `20,904,696` bytes, SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`, 17 DEX files, only AndroidX `.so` libs. |
| Physical Device / Emulator Testing | **BLOCKED** | No Android device, emulator, or `adb` available in this environment; final verdict is **READY FOR DEVICE ACCEPTANCE TESTING**. |
