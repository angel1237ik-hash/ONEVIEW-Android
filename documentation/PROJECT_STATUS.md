# ONEVIEW — Project Status

- **Current Phase:** P0 PDF Fix + Autonomous Android 14 (API 34) Emulator & Release Validation (**VERIFIED GREEN IN CI**)
- **Last Updated:** 2026-12-30
- **App Version:** `0.3.0` (`versionCode = 3`)
- **Latest Verified Build Run:** [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) (`dfbc26a834`, `2m 25s`, **20,921,311 bytes** direct-install APK, SHA-256 `b5808f5300be352def926373abcd543efd9b8235c60dfc89885a296c7151e02c`)
- **Latest Verified Emulator & Release Validation Run:** [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162) (`dfbc26a834`, `4m 42s`, API 34 Pixel 6 emulator **6/6 suites PASS**, **`17` PDF opens / `21` renders / `42` screenshots / `0` crashes**, plus **`1,809,177 B` R8 unsigned APK & `4,471,341 B` AAB**)
- **Prior Baseline Green Runs:** [`#52774322552`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52774322552) (`2e0d3e6b13`), [`#52772086231`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52772086231) (`913e20aa0f`), [`#52582978341`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52582978341) (`bc62cb8bc3`)

## Completed & Verified in Runtime + P0 PDF Validation (2026-12-30)
- **P0 PDF Premature-Close Bug (`PDF-000`) Reproduced & Fixed (`ViewerScreen.kt`, `a4a6287bcc`):** Reproduced live on API 34 emulator (`#52785544379`: `PDF opens: 2 | PDF page renders: 0`, blank canvas) caused by `DisposableEffect(activeSession)` closing the newly opened `PdfDocumentSession` immediately on key change. Fixed by capturing `val sessionToDispose = activeSession`; re-verified (`17` opens / `21` renders). See `/documentation/PDF_RENDERING_ROOT_CAUSE_REPORT.md` & `PDF_RUNTIME_TEST_REPORT.md`.
- **Non-Seekable `ESPIPE` Pipe & PDF Hardening (`PdfDocumentEngine.kt`, `PdfRenderMath.kt`):** Added `Os.lseek` non-seekable detection + `viewer_tmp/` fallback (`<= 100 MB`), `CancellationException` rethrow, OOM width step-down (`960→640→480px`), `2560px` GPU cap, and `12` new JVM regression tests (`PdfRenderMathTest.kt`, now **79 `@Test` methods across 11 classes & 33 fixtures**).
- **Autonomous Emulator & Release CI (`.github/workflows/android-runtime-validation.yml`, `#52792307162`):** Verified cold start (`2,569 ms`), `meminfo` (`104,931 KB` PSS), all `6/6` Compose/UI Automator/PDF/Office/EPUB/archive/image/error/intent suites, `42` screenshots, R8 unsigned APK (`1,809,177 B`), and `.aab` (`4,471,341 B`). See `/documentation/ANDROID_RUNTIME_TEST_REPORT.md`.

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
| CI Build, Unit Test & Lint (`#52792307134`, `dfbc26a834`) | **PASSED** | `11` JVM test classes / `79` `@Test` methods / `33` fixtures, Android Lint, offline manifest invariant (`0` permissions). |
| Headless Android 14 Emulator (`#52792307162`, API 34) | **PASSED (`6/6`)** | `115.496s`, `17` PDF opens (`ESPIPE` pipe incl.), `21` renders, `42` PNG screenshots (`3.3 MB`), `0` crashes/ANRs. |
| Unsigned Release APK & AAB (`#52792307162` Job 2) | **PASSED** | R8 + resource-shrunk APK `1,809,177 B`, `.aab` `4,471,341 B`, non-debuggable, `0` forbidden permissions. |
| Direct-Install Raw APK Release | **VERIFIED LIVE** | `HTTP/1.1 200`, `20,921,311 B`, SHA-256 `b5808f5300be352def926373abcd543efd9b8235c60dfc89885a296c7151e02c`, `17` DEX files. |
| API 31/35/36, TalkBack Audio & Real 3P App Handoff | **NOT TESTED** | Simulator covers API 34 headless & `TestDocumentProvider`; API 35+ password PDF, live TalkBack, & Play signing await owner/device validation. |
