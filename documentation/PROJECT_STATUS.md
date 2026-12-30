# ONEVIEW — Project Status

- **Current Phase:** Milestone 3 (Real-World Reliability & Compatibility — **VERIFIED GREEN IN CI**)
- **Last Updated:** 2026-12-29
- **Latest Verified Green CI Run:** [`#52582978341`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52582978341) (`bc62cb8bc3`, `3m 6s` total, **19.3 MB** Debug APK, all build/test/lint/manifest steps green)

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
  - `OneViewApplication.kt` — clears stale `viewer_tmp/` cache files on app startup.
  - `SafeZipReader.kt` & `ArchiveDocumentEngine.kt` — added **standalone `.gz` vs `.tar.gz` auto-detection** (`listGzipAuto`, `readGzipPreviewBytes`), **PK magic validation** in `listZip` so corrupt/empty files throw `ZipException`, encrypted ZIP entry detection (`PasswordRequired`), and clean truncation on oversized TAR payloads.
  - `RichViewerComponents.kt` — fixed **WebView native memory leak** (`DisposableEffect` destroy), removed `html.hashCode()` collision check, wired **100% offline find-in-document search** (`WebView.findAllAsync` / `findNext`), added **power-of-2 downsampling (`decodeSampledBitmap`)** for CBZ/ZIP image previews, made archive entry loading cancellable, and added `PageJumpDialog`.
  - `ViewerScreen.kt` — added offline search bar + next-match button on EPUB, DOCX/ODT, HTML, Markdown, and RTF; tap-to-jump page/chapter/slide counter with 48dp touch targets & TalkBack labels; double-tap zoom + clamped pan bounds on PDF and images; reset search/dialog state per URI; richer File Details dialog (`Size`, `Declared MIME`, `Detected MIME`, `Signature`, `Capability`, `Notes`).
- **Real Test Fixtures & Integration Tests:**
  - Generated **30 genuine binary & text fixture files** in `android/app/src/test/resources/fixtures/` (and **27** user-facing files in `/test-samples/`) covering DOCX, XLSX, PPTX, ODT, ODS, ODP, EPUB 3, DRM-protected EPUB, ZIP, CBZ, TAR, TAR.GZ, standalone TXT.GZ, HTML, SVG, RTF, CSV, 2,050-row CSV, TSV, JSON, invalid JSON, XML, XXE XML, UTF-16LE BOM text, 0-byte empty file, corrupt ZIP, Zip-Slip ZIP, OLE2-encrypted DOCX, legacy DOC/XLS/PPT, RAR, and 7Z.
  - Added `RealFixturesIntegrationTest.kt` and `FilenameAndEdgeCaseTest.kt` (**9 JVM test classes total**).
- **Legacy Formats Investigation:** Added `/documentation/LEGACY_FORMATS_INVESTIGATION.md` documenting `.7z` (Apache Commons Compress, Apache-2.0 — best Milestone 4 candidate), `.rar` (UnRAR license restrictions), and `.doc`/`.xls`/`.ppt` (80–230 MB LibreOfficeKit bloat vs Apache POI limitations).

## Verification Status (Strict Distinction)
| Check | Status | Notes |
| :--- | :--- | :--- |
| Milestone 3 CI Build (`#52582978341`, `bc62cb8bc3`) | **PASSED** | `compileDebugKotlin` (including KSP & Room) and `assembleDebug` (**19.3 MB** APK) passed (`0` warnings/errors blocking build). |
| Milestone 3 JVM Unit & Fixture Tests | **PASSED** | `:app:testDebugUnitTest` passed across all 9 test classes & 30 real fixtures (`RealFixturesIntegrationTest`, `FilenameAndEdgeCaseTest`, etc.). |
| Milestone 3 Android Lint & Manifest Invariant | **PASSED** | `:app:lintDebug` passed with `0` errors; `AndroidManifest.xml` has `0` `<uses-permission>` entries. |
| Physical Device / Emulator Testing | **BLOCKED** | No Android device, emulator, or `adb` available in this environment; runtime UI, touch/zoom, WebView rendering, and third-party share sheets require device testing. |
