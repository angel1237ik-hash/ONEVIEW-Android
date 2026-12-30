# ONEVIEW — Comprehensive End-to-End QA & Release Audit Report

- **Audit Date:** 2026-12-30
- **Application:** ONEVIEW — One App. Every Document. (`com.oneview.app`, `versionCode = 3`, `versionName = "0.3.0"`)
- **Target Platform:** Native Android Kotlin + Jetpack Compose (`minSdk 26`, `compileSdk 36`, `targetSdk 36`), plus installable PWA web companion (`/src/`)
- **Live Connected Repository:** `https://github.com/angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Latest Verified Green CI Run:** [`#52774322552`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52774322552) (commit **`2e0d3e6b13`**, job `163346827283`, **`141s` / 2m 21s**, ALL active steps green)
- **Live Direct-Install Raw APK:** [`ONEVIEW-latest-debug.apk`](https://github.com/angel1237ik-hash/ONEVIEW-Android/releases/download/latest-debug/ONEVIEW-latest-debug.apk) (`HTTP/2 200`, `20,904,696` bytes, SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`)

> **Integrity Notice:** Every claim in this report distinguishes strictly between **(1) Static Source Review**, **(2) Compiled Binary / ZIP Verification**, **(3) Automated JVM Unit & Fixture Tests (CI)**, **(4) Android Lint & Manifest Invariants (CI)**, and **(5) Hardware-Dependent Runtime Testing (NOT executed — no Android device/emulator available)**. No emulator runs, device screenshots, runtime memory benchmarks, or unexecuted steps are claimed as passed.

---

## A. Executive Summary

A full end-to-end static, security, functional, UI/UX, accessibility, build, and CI audit was conducted across all **45 Android Kotlin files** (35 main, 10 test), **33 real test fixtures**, `AndroidManifest.xml`, Gradle/ProGuard configuration, `.github/workflows/android-ci.yml`, and the React/PWA web companion (`/src/`).

- **18 confirmed defects (`QA-001` through `QA-018`)** were identified (0 × P0, 3 × P1, 12 × P2, 3 × P3) and **18/18 fixed** in code, workflow, or companion UI.
- **11 new targeted JVM regression tests** (`QaRegressionTest.kt`) and **3 new real edge-case fixtures** (`sample_epub2.epub`, `sample_duplicates.zip`, `empty.zip`) were added — bringing the suite to **67 `@Test` methods across 10 test classes and 33 fixtures**.
- **CI Run `#52774322552` (`2e0d3e6b13`) passed 100% on the first run**, including the new **`Inspect Built APK & Report Counts`** step verifying zero forbidden permissions inside the compiled APK binary itself.
- **Direct binary download verification** confirmed the published `ONEVIEW-latest-debug.apk` matches SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`, contains **17 multidex files**, **177 ZIP entries**, and only AndroidX path/DataStore native `.so` libraries (zero ad, analytics, or network SDKs).
- **Primary Remaining Gap:** Real Android device/emulator acceptance testing (interactive gestures, `PdfRenderer` visual canvas, `WebView` sandboxing/search, TalkBack, font scaling, dark/light system bars, and third-party `ACTION_VIEW`/`ACTION_SEND` share sheets).

---

## B. Test Environment & Tooling Inventory

| Environment | Available Tools | Unavailable Tools | Verification Scope |
| :--- | :--- | :--- | :--- |
| **Local Workspace Container** | `python3`, `node`, `npm`, `bun`, `curl`, `bash` | `java`, `javac`, `kotlinc`, `gradle`, `adb`, `emulator`, `sdkmanager`, Playwright/Chromium | Static source audit, Kotlin delimiter/import checks, XML/fixture validation, web companion `tsc --noEmit` & Vite build (`compile_applet`), direct APK ZIP/SHA-256 verification. |
| **GitHub Actions (`ubuntu-latest`)** | JDK 17 (Temurin), Android SDK 36 (`build-tools;36.0.0`, `platform-tools`), Gradle `9.6.0`, `aapt2`, `gh` CLI | Physical Android device, hardware-accelerated emulator | Full KSP/Room + Kotlin compilation, signed Debug APK assembly, 67 JVM unit/fixture tests, Android Lint, source & binary APK permission checks, public rolling APK release. |
| **Hardware / Device Layer** | None | Physical Android phones (API 26–36), emulators | **Not executed.** Must be run manually using `ONEVIEW-latest-debug.apk`. |

---

## C. Complete Feature Matrix

| Feature Area | Implementation | Static Audit | CI Automated (`#52774322552`) | Hardware / Device Runtime |
| :--- | :--- | :--- | :--- | :--- |
| **App Startup & Cache Hygiene** | `OneViewApplication.kt` (daemon thread `oneview-cache-cleanup`) | Reviewed & fixed (`QA-015`) | Compiled & packaged | Pending device test |
| **Navigation & Adaptive Chrome** | `OneViewNavHost.kt` (phone bar / tablet rail / desktop drawer, `rememberSaveable`, `BackHandler`) | Reviewed & fixed (`QA-015`) | Compiled & linted | Pending device test |
| **Design System & Dynamic System Bars** | `Theme.kt`, `Color.kt`, `Type.kt`, `Shape.kt`, `Components.kt` | Reviewed & fixed (`QA-013`, `QA-015`) | Compiled & linted | Pending device test |
| **Home / Files / Saved Screens** | `HomeScreen.kt`, `FilesScreen.kt` (list + grid cards, `Web` chip, sizes, search clear), `SavedScreen.kt` | Reviewed & fixed (`QA-010`, `QA-015`) | Compiled & linted | Pending device test |
| **Settings & Privacy Controls** | `SettingsScreen.kt` (confirm dialog, toasts, `FlowRow`, updated copy) | Reviewed & fixed (`QA-014`) | Compiled & linted | Pending device test |
| **Bookmark & Reading Position Persistence** | `OneViewDatabase.kt`, `PreferencesStore.kt`, `ViewerScreen.kt` | Reviewed & fixed (`QA-002`) | Room KSP compiled | Pending device test |
| **In-App File Picker (SAF)** | `OneViewNavHost.kt` (`openDocumentLauncher`, full MIME list) | Reviewed | Compiled & linted | Pending device test |
| **External Intents (`ACTION_VIEW` / `SEND` / `SEND_MULTIPLE`)** | `MainActivity.kt`, `AndroidManifest.xml` (117 lowercase MIMEs) | Reviewed | Manifest & APK verified | Pending device test |
| **Magic-Byte Detection & Routing** | `SignatureSniffer.kt`, `FileDetector.kt`, `FilenameHelper.kt`, `DocumentRouter.kt` | Reviewed & fixed (`QA-004`, `QA-007`, `QA-009`) | **Unit tested (CI)** | Pending device test |
| **PDF Viewer (API 21+ / API 35+ pw)** | `PdfDocumentEngine.kt` (`ReentrantLock`, 3-page LRU cache, 100 MB cap, pan reset) | Reviewed & fixed (`QA-007`, `QA-015`) | Compiled & linted | Pending device test |
| **Image Viewer (Coil 3)** | `ViewerScreen.kt`, `ImageDocumentEngine.kt` (`onError` fallback, zoom/pan/rotate) | Reviewed & fixed (`QA-007`, `QA-011`) | Compiled & linted | Pending device test |
| **Sandboxed Offline WebView & Search** | `RichViewerComponents.kt` (`JS=false`, `allowFileAccess=false`, `findAllAsync`, `destroy()`) | Reviewed | Compiled & linted | Pending device test |
| **Office & ODF Parsers** | `OfficeParsers.kt`, `OfficeDocumentEngine.kt` (case-insensitive lookup, MIME aliases) | Reviewed & fixed (`QA-007`, `QA-009`, `QA-016`) | **Unit & fixture tested (CI)** | Pending device test |
| **EPUB 2/3 Reader & TOC** | `EpubParser.kt`, `EpubDocumentEngine.kt`, `ViewerScreen.kt` (compact bar, entity unescape) | Reviewed & fixed (`QA-007`, `QA-012`, `QA-016`) | **Unit & fixture tested (CI)** | Pending device test |
| **Archive Browser & Previews** | `SafeZipReader.kt`, `ArchiveDocumentEngine.kt`, `RichViewerComponents.kt` (dup-key fix, skip cap) | Reviewed & fixed (`QA-003`, `QA-005`, `QA-007`) | **Unit & fixture tested (CI)** | Pending device test |
| **Structured Text / CSV / JSON / XML / RTF / MD / HTML / SVG** | `TextDocumentEngine.kt`, `RichWebDocumentEngine.kt`, `StructuredParsers.kt` | Reviewed & fixed (`QA-006`, `QA-007`, `QA-008`, `QA-009`) | **Unit & fixture tested (CI)** | Pending device test |
| **Web Companion & Direct Install (PWA + APK Link)** | `src/*`, `InstallAppModal.tsx`, `SettingsScreen.tsx`, `vite-plugin-pwa` | Reviewed & fixed (`QA-017`) | `compile_applet` + `tsc --noEmit` **PASSED** | Live APK HTTP 200 verified; mobile PWA install prompt pending phone test |

---

## D. Complete Document-Format Matrix

| Format Family | Extensions | Engine / Level | Tested in CI JVM Fixtures? | Honest Limitations |
| :--- | :--- | :--- | :--- | :--- |
| **PDF** | `.pdf` | `PdfRenderer` (L1) | Compiled only (framework API) | No native search/selection yet (`androidx.pdf` future); password unlock requires Android 15 (API 35+); unseekable copy capped at 100 MB. |
| **Plain Text / Logs / Config** | `.txt .log .ini .cfg .conf .rst .yaml .yml .xsl .xsd` | `TextDocumentEngine` (L2) | Yes (`sample_utf16le.txt`, decoder tests) | Truncated at 512,000 chars with explicit banner. |
| **CSV / TSV** | `.csv .tsv` | `TextDocumentEngine` + `StructuredParsers` (L2) | Yes (`sample_large.csv`, `sample.tsv`) | Capped at 2,000 rows × 64 columns with explicit notice; Table/Source toggle. |
| **JSON / XML** | `.json .xml .xsl .xsd` | `TextDocumentEngine` + `StructuredParsers` (L2) | Yes (`sample_invalid.json`, `sample_xxe.xml`, UTF-16LE XML tests) | Invalid JSON shows warning; XML rejects `<!ENTITY>` and strips `<!DOCTYPE>` internal subsets. |
| **Markdown** | `.md .markdown` | `RichWebDocumentEngine` + WebView (L2) | Yes (converter tests + MIME alias test) | Scripts/external assets blocked; Raw Source toggle included. |
| **HTML / XHTML** | `.html .htm .xhtml` | `RichWebDocumentEngine` + WebView (L2) | Yes (`sample.html`, sanitizer regression tests) | Offline sandbox (`JS=false`, network/file access blocked); Raw Source toggle included. |
| **SVG** | `.svg` | `RichWebDocumentEngine` + WebView (L2) | Yes (`sample.svg`, unclosed tag/handler regression tests) | `<script>`, `<foreignObject>`, `<iframe>`, `<embed>`, `<object>`, `on*`, and external refs stripped. |
| **RTF** | `.rtf` | `RichWebDocumentEngine` + `rtfToHtml` (L2) | Yes (`sample.rtf`, supplementary Unicode regression test) | Common styling, `\'xx`, `\uN?` (incl. supplementary code points); skips font/color tables. |
| **Raster Images** | `.jpg .jpeg .png .webp .gif .bmp` | `ImageDocumentEngine` + Coil 3.3.0 (L1) | Compiled only (framework/Coil) | Corrupt image now shows honest error state (`QA-011`); multi-page TIFF and HEIC remain L0. |
| **Microsoft Word (OOXML)** | `.docx .docm .dotx` | `OfficeDocumentEngine` + `OfficeParsers` (L1/L2) | Yes (`sample.docx`, uppercase XML test, encrypted OLE2 test) | Basic offline view + `findAllAsync`; complex layouts, charts, macros, and encrypted files differ from desktop Word. |
| **Microsoft Excel (OOXML)** | `.xlsx .xlsm .xltx` | `OfficeDocumentEngine` + `OfficeParsers` (L1/L2) | Yes (`sample.xlsx`, >64 col truncation test) | Cached formula values only (2,000 × 64 cap/sheet); no live formula recalculation or charts. |
| **Microsoft PowerPoint (OOXML)** | `.pptx .pptm .ppsx` | `OfficeDocumentEngine` + `OfficeParsers` (L1/L2) | Yes (`sample.pptx`) | Paged slides, embedded images, tables, speaker notes dialog; animations/SmartArt simplified. |
| **OpenDocument (ODT / ODS / ODP)** | `.odt .ods .odp` | `OfficeDocumentEngine` + `OfficeParsers` (L1) | Yes (`sample.odt`, `sample.ods`, `sample.odp`) | Parsed from `content.xml` (case-insensitive lookup); safe repeat caps on ODS. |
| **EPUB 2 / 3** | `.epub` | `EpubDocumentEngine` + `EpubParser` (L2) | Yes (`sample.epub`, `sample_epub2.epub`, `sample_drm.epub`) | NCX + NAV TOC, inline images (2 MB cap), chapter search, font scaling; DRM books blocked honestly. |
| **Safe Archives** | `.zip .cbz .jar .tar .gz .tgz` | `ArchiveDocumentEngine` + `SafeZipReader` (L2) | Yes (`sample.zip`, `sample.cbz`, `sample.tar`, `sample.tar.gz`, `sample_note.txt.gz`, `sample_duplicates.zip`, `empty.zip`, `corrupt.zip`, `zipslip.zip`, TAR skip bomb test) | 2,000-entry max; cumulative TAR skip cap (256 MB default); bounded inline previews for ZIP/CBZ & `.gz`. |
| **Legacy Binary Office / ODG / ODF / RAR / 7Z** | `.doc .dot .xls .xlt .xlsb .ppt .pps .odg .odf .rar .7z .cbr` | `OFFICE_BOUNDARY` / `ARCHIVE_BOUNDARY` (L0) | Yes (`legacy_word.doc`, `legacy_excel.xls`, `legacy_ppt.ppt`, `archive.rar`, `archive.7z`) | Recognized by magic bytes + extension; honest unsupported fallback with external app handoff. |

---

## E. UI/UX & Accessibility Audit (Static Review)

Improvements confirmed and fixed in source (runtime visual inspection on physical screens remains pending):
- **Compact Phone Widths (320–360 dp):** Compacted `EpubDocumentSession` bottom bar (`QA-012`) into `TOC`, `Prev`, `Ch X / Y`, `Next`, and an overflow `DropdownMenu` (`Find in chapter`, `Smaller text`, `Larger text`) so controls no longer overflow narrow displays; switched theme/accent chip rows in `SettingsScreen.kt` to `FlowRow` (`QA-014`).
- **Grid Cards & Metadata Clarity:** Added `OneViewFileGridCard` vertical card layout in `FilesScreen.kt` (`minSize = 156.dp`), formatted file sizes in `FilesScreen.kt` and `SavedScreen.kt` subtitles, added missing `Web` filter chip (`QA-010`), and added clear (`×`) button in `OneViewSearchBar` (`QA-015`).
- **System Bars & Theming:** Added `SideEffect` in `Theme.kt` using `WindowCompat.getInsetsController` so status/navigation bar icon brightness adapts immediately when switching Light/Dark/System themes in-app (`QA-013`).
- **TalkBack, Touch Targets & Dialog Safety:** Added `"Actions for $title"` semantic label on `OneViewFileRow`, `heightIn(min = 48.dp)` on `OneViewSectionHeader` action button, scrollable `verticalScroll` modifiers on API 35+ PDF password prompt and File Details dialog, confirmation dialog + `Toast` feedback for destructive history clearing, and updated internal `"in Milestone 1"` copy (`QA-014`, `QA-015`).
- **Error Recovery:** Added `onError` state fallback for `AsyncImage` (`QA-011`) and reset PDF pan offsets (`offsetX`/`offsetY`) on page change (`QA-015`).

---

## F. Defect Register (QA-001 through QA-018)

| ID | Sev | Area | Defect Summary | Resolution & Status |
| :--- | :--- | :--- | :--- | :--- |
| **QA-001** | P2 | Packaging | `build.gradle.kts` still reported `versionCode = 1`, `versionName = "0.1.0"`. | **FIXED** — bumped to `versionCode = 3`, `versionName = "0.3.0"`. |
| **QA-002** | P1 | Data / Persistence | Turning off `rememberReadingPosition` caused `ViewerScreen` to skip `getByUri()`, silently wiping `isFavorite` on reopen. | **FIXED** — always fetches `existing` for `isFavorite`; only restores `lastPageIndex`/`lastZoom` when `rememberPosition == true`. |
| **QA-003** | P1 | Crash / Archive | Duplicate entry names inside a ZIP caused `LazyColumn(key = { it.name })` crash in `ArchiveBrowserView`. | **FIXED** — switched to `itemsIndexed(filtered, key = { idx, entry -> "$idx:${entry.name}" })`; added `sample_duplicates.zip` test. |
| **QA-004** | P1 | Routing / Security | Misnamed ZIP/GZIP binaries (e.g., `.txt`/`.csv`) could fall back to `TEXT_ENGINE`. | **FIXED** — `SignatureSniffer.resolveFormat` restricts ZIP/GZIP overrides to Office/Ebook/Archive/Boundary engines; regression tested. |
| **QA-005** | P2 | Security / DoS | `listTar` bounded single-entry skips but lacked a cumulative skip cap against multi-entry skip bombs. | **FIXED** — added `maxTotalSkippedBytes` (default 256 MB); regression tested. |
| **QA-006** | P2 | Security / XML | `SafeXmlParser` checked `<!ENTITY` as UTF-8 bytes (missing UTF-16LE/BE payloads) and regex struggled with internal `[...]` DTD subsets. | **FIXED** — added BOM-aware `decodeXmlBytes`, internal-subset `DOCTYPE_DECL_REGEX`, and `InputSource(StringReader(cleaned))`; regression tested. |
| **QA-007** | P2 | Concurrency / OOM | `PdfRenderer` `renderPage()` and `close()` risked native teardown race; `OutOfMemoryError` and `ArchiveLimitException` weren't uniformly mapped to `FileTooLarge`. | **FIXED** — added `ReentrantLock` guard (non-blocking daemon close on contention) in `PdfDocumentEngine.kt` and `OutOfMemoryError`/`ArchiveLimitException` mappings across router and engines. |
| **QA-008** | P2 | Security / Parser | HTML/SVG sanitizer regex missed slash-separated `<img/onerror=...>`, SVG lacked `iframe`/`embed`/`object` + unclosed tag stripping, `TransformerFactory` lacked external DTD/stylesheet properties, and RTF `\uN?` failed supplementary Unicode. | **FIXED** — hardened regexes, added `TransformerFactory` restrictions, and used `Character.toChars(code)`; regression tested. |
| **QA-009** | P2 | Detection / Routing | Extension-less MIME fallback in `OfficeDocumentEngine` missed 6 `macroenabled`/`template`/`slideshow` aliases; `RichWebDocumentEngine` missed `text/x-markdown`. | **FIXED** — added all 7 MIME aliases; regression tested in `QaRegressionTest`. |
| **QA-010** | P2 | UI / Filtering | `FilesScreen` omitted the `Web` (`DocumentCategory.WEB`) filter chip for Markdown/HTML/SVG/RTF. | **FIXED** — added `"Web" to DocumentCategory.WEB`. |
| **QA-011** | P2 | UI / Error Handling | Corrupt raster images showed a blank canvas because `AsyncImage` lacked an `onError` fallback. | **FIXED** — added `imageLoadError` state + `OneViewErrorState` with external-app handoff. |
| **QA-012** | P2 | UI / Responsive | `EpubDocumentSession` bottom bar (~402 dp width) overflowed 320–360 dp phones. | **FIXED** — compacted controls and moved search + text-size actions into an overflow `DropdownMenu`. |
| **QA-013** | P2 | UI / Theming | In-app Light/Dark theme toggles did not update status/navigation bar icon appearance. | **FIXED** — added `SideEffect` with `WindowCompat.getInsetsController`. |
| **QA-014** | P2 | UI / Settings | `SettingsScreen` lacked clear-history confirmation dialog, feedback toasts, `FlowRow` wrapping, and had stale `"in Milestone 1"` copy. | **FIXED** — added confirmation dialog, `Toast` feedback, `FlowRow`, and accurate copy. |
| **QA-015** | P2 | UX / A11y / Perf | Startup cache cleanup ran on main thread; `FilesScreen` lacked vertical grid cards & file sizes; `ViewerScreen` didn't reset PDF pan on page change; password/details dialogs weren't scrollable; missing search clear button, 48 dp header target, and TalkBack label. | **FIXED** — moved cleanup to daemon thread (`OneViewApplication.kt`) & `Dispatchers.IO` (`OneViewNavHost.kt`), added `OneViewFileGridCard`, file sizes, pan reset, scrollable dialogs, search clear button, `heightIn(min = 48.dp)`, and `"Actions for $title"`. |
| **QA-016** | P3 | Robustness | `OfficeParsers` used case-sensitive ZIP XML entry lookups; `EpubParser` didn't unescape entities in `<h1>` fallback titles and had an unused parameter. | **FIXED** — switched to `findIgnoreCase`, decoded HTML entities in `extractTitleFromXhtml`, removed unused parameter; regression tested. |
| **QA-017** | P3 | Web Companion | `InstallAppModal.tsx` had unused `VERIFIED_ACTIONS_RUN_URL`; `SettingsScreen.tsx` showed stale Android file tree and outdated verification notice. | **FIXED** — unified `VERIFIED_ACTIONS_RUN_URL`, updated tree & notice to reflect current repo and CI (`#52774322552`). |
| **QA-018** | P3 | CI Observability | CI workflow didn't inspect compiled APK badging, binary permissions, ZIP/DEX contents, or print JUnit/Lint XML counts. | **FIXED** — added `Inspect Built APK & Report Counts` step to `.github/workflows/android-ci.yml`. |

---

## G. Performance & Memory Report (Static & Structural Only)

> **No runtime profiler measurements were executed** because no Android device or emulator is attached.

- **Startup:** `UriDocumentAccess.clearTempFiles(cacheDir)` moved off main thread to a background daemon thread (`oneview-cache-cleanup`).
- **PDF Rendering:** Bounded **3-page LRU bitmap cache**, proportional bitmap sizing (`targetWidthPx = 1440`), `ReentrantLock` synchronization around native `PdfRenderer`, and **100 MB** unseekable copy cap.
- **Large Documents & Archives:** Bounded streaming reads (`512,000` chars text; `2,000 × 64` CSV/XLSX/ODS table cells; `2,000` archive entries; `16 MB`/entry & `64 MB` total ZIP extraction; `256 MB` cumulative TAR skip budget; `2 MB` inline image cap; power-of-2 `decodeSampledBitmap` for CBZ/ZIP previews).
- **APK Footprint (Measured from Live Binary):** `20,904,696` bytes (`19.94 MiB`) debug APK (`17` multidex files typical of unshrunk Compose debug builds; only AndroidX graphics/DataStore `.so` native libs). Release/R8-minified size is expected to be smaller once a release signing config is added.

---

## H. Security & Privacy Report

- **Source Manifest:** `0` `<uses-permission>` entries (`INTERNET`, `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` strictly absent).
- **Compiled APK Binary:** CI step `Inspect Built APK & Report Counts` ran `aapt2 dump permissions` and asserted **0 forbidden permissions** in `app-debug.apk`. Live binary ZIP inspection confirmed zero ad, analytics, or network native libraries (`libandroidx.graphics.path.so` and `libdatastore_shared_counter.so` only).
- **XXE / DTD Defense:** `SafeXmlParser` decodes UTF-8/UTF-16LE/UTF-16BE BOMs before rejecting `<!ENTITY>`, strips `<!DOCTYPE ...>` including internal `[...]` subsets, disables external entities/DTD/XInclude/Schema, sets `FEATURE_SECURE_PROCESSING`, and uses a no-op `EntityResolver`.
- **Archive Safety:** `SafeZipReader` blocks `..`, leading `/`, Windows drive prefixes, backslashes, and NUL bytes (Zip-Slip), plus streaming byte/entry/skip caps (Zip-Bomb/TAR-Bomb).
- **WebView & Sanitizer Hardening:** `SandboxedOfflineWebView` runs offline with JS disabled, file access disabled, and network blocked; `StructuredParsers` strips container tags (incl. unclosed), slash-separated `on*` handlers, and dangerous URL schemes; `TransformerFactory` disables external DTD/stylesheets.
- **No Unencrypted Credential Storage:** PDF passwords are held in transient Compose state for the active URI only and never persisted to Room or DataStore.

---

## I. Regression Test Suite Summary

- **10 JVM Test Classes / 67 `@Test` Methods / 33 Real Fixtures** (`test-samples/` mirrors 27 user-facing samples):
  - `QaRegressionTest.kt` — **11 tests** (new: QA-003, QA-004, QA-005, QA-006, QA-008, QA-009, QA-016, EPUB 2 NCX, XLSX >64 cols)
  - `RealFixturesIntegrationTest.kt` — **11 tests**
  - `SafeZipAndXmlTest.kt` — **9 tests**
  - `FormatRegistryTest.kt` — **7 tests**
  - `StructuredParsersTest.kt` — **7 tests**
  - `SignatureSnifferTest.kt` — **6 tests**
  - `OfficeParsersTest.kt` — **6 tests**
  - `EpubParserTest.kt` — **4 tests**
  - `FilenameAndEdgeCaseTest.kt` — **3 tests**
  - `TextStreamDecoderTest.kt` — **3 tests**

---

## J. Final GitHub Actions CI Result

- **Run:** [`#52774322552`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52774322552) (workflow run #10, commit **`2e0d3e6b13`**, job `163346827283`)
- **Result:** **`success`** (`141s` total, `2026-12-30T14:52:15Z` → `14:54:36Z`)
- **Key Step Results:**
  - `Compile Debug Kotlin (includes KSP & Room)`: **`success`** (`24s`)
  - `Assemble Debug APK`: **`success`** (`16s`)
  - `Run JVM Unit Tests` (10 suites, 67 `@Test` methods, 33 fixtures): **`success`** (`4s`)
  - `Run Android Lint` (0 fatal/error issues blocking build): **`success`** (`39s`)
  - `Verify offline-first manifest invariant`: **`success`** (`0s`)
  - `Inspect Built APK & Report Counts`: **`success`** (`0s` — verified `0` forbidden permissions inside compiled APK)
  - `Upload Debug APK artifact`: **`success`** (`2s`)
  - `Publish direct-install APK release`: **`success`** (`15s`)
  - `Upload Build Logs, Test & Lint Reports`: **`success`** (`1s`)
  - `Publish failure summary annotation`: **`skipped`** (no failures)
- **Artifacts & Live Release:**
  - Direct-install raw APK: `20,904,696` bytes (`HTTP/2 200`, `application/vnd.android.package-archive`, SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`)
  - `oneview-debug-apk` artifact ZIP: `20,282,232` bytes (`sha256:b5c00d6ec918a9998e17ba347eb7e365bd71ec8247d433dd635516b70308300d`)
  - `oneview-android-reports` artifact ZIP: `89,962` bytes (`sha256:0bf3e269dbdcd56bbaf5d1ecddd5beb9f0ba88c984999a726b2751a81b56911d`)
- **Logging Access Note:** Unauthenticated API calls to download raw GitHub Actions job logs/report ZIPs return `HTTP 403` (GitHub requires signed-in access). Exact Lint warning/information counts and `aapt2 dump badging` lines can be inspected directly on the authenticated GitHub Actions Summary tab for Run `#52774322552` or in the `oneview-android-reports` artifact.

---

## K. Remaining Release Blockers & Pre-Store Checklist

1. **Physical Device / Emulator Acceptance Testing (Required before public release):**
   - Install `ONEVIEW-latest-debug.apk` on at least one modern Android device (API 33–36) and ideally one older device (API 26–30).
   - Verify opening every file category via SAF picker **and** via external apps (`Files`, WhatsApp, Gmail, Chrome) using `ACTION_VIEW` and `ACTION_SEND`.
   - Verify PDF double-tap/pinch zoom, pan reset on page flip, API 35+ password prompt scrolling, and 3-page LRU cache stability on large PDFs.
   - Verify EPUB compact bottom bar & overflow menu on a narrow phone (~360 dp), dark/light system bar icon contrast, TalkBack focus order, `Settings` confirmation dialogs & toasts, and corrupt image error fallback.
   - Verify `SandboxedOfflineWebView` offline `findAllAsync` search and zero network calls (Airplane mode).
2. **Release Signing & R8 Shrink Verification (Required before Play Store distribution):**
   - Current published binary is a **debug** APK (19.94 MiB multidex). Configure a release keystore and test a minified `assembleRelease` build on hardware.
3. **Intentional Format Boundaries (Documented, Not Bugs):**
   - Legacy binary Office (`.doc`/`.xls`/`.ppt`/`.xlsb`), `.odg`/`.odf`, `.rar`/`.7z`, and DRM-protected EPUBs remain honest Level 0 boundaries.

---

## L. Updated Verdict (Superseding Prior Hardware Block via Autonomous API 34 Emulator CI)

> **Previous Baseline Verdict (`2e0d3e6b13`, Run `#52774322552`):** `4. READY FOR DEVICE ACCEPTANCE TESTING`
>
> **Updated Autonomous Validation Verdict (`dfbc26a834`, Runs [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) & [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162)):**
> - **Android 14 (API 34) Headless Emulator Runtime:** **`PASSED (6/6 instrumented suites, 17 PDF opens including ESPIPE non-seekable pipe, 21 PDF renders, 42 screenshots / 3.3 MB, 0 FATAL EXCEPTION, 0 ANR)`** after catching & fixing P0 bug **`PDF-000`** (`ViewerScreen.kt` `DisposableEffect` premature session close).
> - **PDF Verdict:** **PDF VERDICT 2** — *PDF rendering functional on API 34 emulator; original user PDF unavailable.*
> - **Unsigned Release Artifact Validation:** **PASSED** (`1,809,177 B` R8 + resource-shrunk APK, `4,471,341 B` AAB, `application-debuggable` absent, `0` forbidden permissions).
> - **Remaining Owner/Hardware Items:** Multi-API device checks (`API 31`, `API 35+` password PDF, `API 36`), human review of `42` CI screenshots, live TalkBack audio check, real third-party app share sheets (`WhatsApp`/`Gmail`/`Telegram`), and private keystore signing for Google Play distribution. See [`ANDROID_RUNTIME_TEST_REPORT.md`](./ANDROID_RUNTIME_TEST_REPORT.md) and [`PDF_RUNTIME_TEST_REPORT.md`](./PDF_RUNTIME_TEST_REPORT.md).
