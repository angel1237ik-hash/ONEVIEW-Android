# ONEVIEW — Changelog

## Unreleased — Opens any file type (2027-01-02)
### Added
- Music and video player, legacy Office (DOC/XLS/XLSB/PPT), EML/MSG email, FB2/MOBI e-books, TIFF/HEIC/AVIF/ICO/RAW images, 7-Zip/RAR/BZIP2/XZ archives, TAR previews, and a raw view for unknown files.
- The file picker, "Open with" and "Share" accept every file type. Still no permissions and no network access.
- Wider format catalogue: 3D models, CAD and plotter drawings, maps and GPS tracks, databases and data tables, XPS, Visio, AbiWord, notebooks, contacts, calendars, certificates, torrents, mailboxes, saved web pages, fonts, design-file previews, PSD/TGA/EXR/HDR/DICOM/FITS and other pictures, Office templates, ISO/CAB/DEB/RPM/CPIO/ARJ/XAR and Zstandard/LZMA/LZ4/`.Z` archives.
- JPEG 2000, JPEG XL, DjVu, DWG, Access, Outlook data files and Blender scenes. Visio, Sketch, Pages, Numbers and Keynote show their content instead of boxes or a preview picture. Maps and tracks are drawn on a built-in outline map.
- Copy-protected files get a message that names the app which can open them.
- Settings > Open-source licences, with the notices that VLC's licence asks for (see `THIRD_PARTY_NOTICES.md`).
- VLC's decoders (`libvlc-all`, LGPL-2.1) play audio and video that Android cannot, or that Android plays without its picture. This makes the universal APK much larger; build with `-Pabi=arm64-v8a` for a single processor type, or use the `.aab`.
- `WorldFormatsTest.kt` and `WorldFilesTest.kt` open one real sample (`androidTest/assets/fixtures/w_*`) per added type, in code and on a device.
- `EveryButtonTest.kt` taps the controls of every screen on a device and checks the effect of each tap.
### Changed
- Home shows all 12 categories in a grid (Web and Email replace "More"); file lists show an icon per file type and clearer empty messages.
- The Files list returns to the top after sorting, filtering or searching.
- Music and video start playing when opened. Back leaves full screen before it closes the file. Small toolbar buttons are larger, and the whole "Remember reading position" row is the switch.
- Files keeps its view, sorting and scroll position after a document is closed.
### Fixed
- Pictures always failed with "File not found"; documents showed wrong number formats and lost content in several formats; viewer toolbars were covered by page content or the navigation bar (see `ContentFidelityRegressionTest.kt` and `OneViewRuntimeTest.kt`).
- Pages larger than about 2 MB (documents with big pictures) stayed empty.
- Closing the search box left rows hidden by the old search; the text size buttons did nothing on complete web pages; ONEVIEW offered itself under "Open with another app".

## 0.3.0 — Autonomous Android 14 Emulator Validation & P0 PDF Rendering Fix (2026-12-30, Verified CI `#52792307134` & `#52792307162`)
### Fixed (P0 PDF Rendering + Runtime Validation)
- **PDF Premature-Close Root Cause (`ViewerScreen.kt`, `PDF-000`, commit `a4a6287bcc`):** Reproduced live on Android 14 (API 34) emulator (`#52785544379`: `PDF opens: 2 | PDF page renders: 0`, blank canvas). `DisposableEffect(activeSession)` captured MutableState `activeSession` rather than its value, causing `null → PdfDocumentSession` to call `.close()` immediately before Page 1 rendered. Captured `val sessionToDispose = activeSession` before `DisposableEffect(sessionToDispose)`.
- **Non-Seekable `ESPIPE` Pipe & PDF Hardening (`PdfDocumentEngine.kt`, `PdfRenderMath.kt`):** Added `Os.lseek(..., SEEK_CUR)` non-seekable detection + isolated `viewer_tmp/` temp copy fallback (100 MB cap), `CancellationException` preservation + `ClosedPdfSessionException`, `2560 px` GPU dimension cap, OOM width step-down (`960 → 640 → 480 px`), 0-byte copy guard, and `ONEVIEW_PDF` non-sensitive diagnostics.

### Added
- **Autonomous Emulator & Release CI (`.github/workflows/android-runtime-validation.yml`, `.github/scripts/run-emulator-validation.sh`, `OneViewRuntimeTest.kt`, `TestDocumentProvider.java`):** Headless Android 14 (API 34, Pixel 6) KVM emulator pipeline running `connectedDebugAndroidTest` (6 suites, 42 screenshots, cold start + `meminfo` + logcat) and unsigned R8/resource-shrunk release APK & `.aab` verification.
- **12 PDF Unit Regression Tests (`PdfRenderMathTest.kt`):** Suite expanded to **11 JVM test classes, 79 `@Test` methods, 33 fixtures**.
- **Runtime & PDF Reports (`/documentation/`):** `ANDROID_RUNTIME_TEST_REPORT.md`, `PDF_RENDERING_ROOT_CAUSE_REPORT.md`, `PDF_RENDERING_FIX_REPORT.md`, `PDF_COMPATIBILITY_MATRIX.md`, `PDF_REGRESSION_TEST_REPORT.md`, `PDF_RUNTIME_TEST_REPORT.md`, and `PDF_PERFORMANCE_REPORT.md`.

### Verified CI (`dfbc26a834`) & Remaining Limits
- **CI Build (`#52792307134`, `2m 25s`):** `79/79` JVM unit tests + Lint + `0` binary permissions + live direct-install APK **`20,921,311` bytes** (SHA-256 `b5808f5300be352def926373abcd543efd9b8235c60dfc89885a296c7151e02c`).
- **CI Runtime & Release (`#52792307162`, `4m 42s`):** `6/6` Android 14 instrumented suites green (`115.496s`, **`17` PDF opens, `21` renders, `42` screenshots / `3.3 MB`, `FATAL EXCEPTION: 0 | ANR: 0`**); R8 unsigned release APK **`1,809,177` bytes** (`bc00d4b3...`, non-debuggable, `0` forbidden permissions) & `.aab` **`4,471,341` bytes** (`0ed978dd...`).
- **PDF Verdict:** **PDF VERDICT 2** — *PDF rendering functional on Android 14 emulator; original user PDF unavailable (genuine `PDF-000` premature-close defect reproduced & fixed).* API 31/35/36, TalkBack audio, real WhatsApp/Gmail/Telegram apps, and Play release signing await owner/device validation.

## 0.3.0 — Comprehensive QA Audit & Direct APK Release (2026-12-30, Verified CI `#52774322552`)
### Fixed (18/18 QA Audit Defects — See `COMPREHENSIVE_QA_REPORT.md`)
- **Versioning & Release (`build.gradle.kts`, `.github/workflows/android-ci.yml`):** Bumped `versionCode = 3`, `versionName = "0.3.0"` (`QA-001`); added automated rolling direct-install APK release (`#52772086231` / `#52774322552`) and `Inspect Built APK & Report Counts` binary verification step (`QA-018`).
- **Data Loss, Crashes & Routing (`ViewerScreen.kt`, `RichViewerComponents.kt`, `SignatureSniffer.kt`):** Preserved `isFavorite` when `rememberReadingPosition` is disabled (`QA-002`); fixed duplicate-entry ZIP `LazyColumn` crash using `itemsIndexed` (`QA-003`); stopped misnamed ZIP/GZIP binaries from routing to `TEXT_ENGINE` (`QA-004`).
- **Security & Parser Hardening (`SafeZipReader.kt`, `SafeXmlParser.kt`, `StructuredParsers.kt`, `OfficeParsers.kt`, `EpubParser.kt`):** Added cumulative TAR skip budget (`QA-005`), UTF-16LE/BE BOM decoding & internal DTD subset stripping before XXE checks (`QA-006`), slash-separated `on*` & unclosed SVG tag stripping, locked `TransformerFactory`, RTF supplementary Unicode via `Character.toChars` (`QA-008`), case-insensitive Office XML lookups & EPUB HTML entity title decoding (`QA-016`).
- **Concurrency, OOM & MIME Aliases (`PdfDocumentEngine.kt`, `DocumentRouter.kt`, engines):** Added `ReentrantLock` guard around `PdfRenderer` render/close and uniform `OutOfMemoryError`/`ArchiveLimitException` → `FileTooLarge` mapping (`QA-007`); added 6 OOXML macro/template/slideshow fallback MIMEs & `text/x-markdown` (`QA-009`).
- **UI, Accessibility & Web Companion (`FilesScreen.kt`, `SavedScreen.kt`, `ViewerScreen.kt`, `Theme.kt`, `SettingsScreen.kt`, `Components.kt`, `OneViewApplication.kt`, `OneViewNavHost.kt`, `/src/`):** Added `Web` chip (`QA-010`), corrupt image `onError` state (`QA-011`), compact EPUB bottom bar with overflow menu (`QA-012`), dynamic status/nav bar icon appearance (`QA-013`), Settings confirm dialog/toasts/`FlowRow`/updated copy (`QA-014`), background startup cache cleanup, vertical grid cards, file sizes, search clear button, PDF pan reset, scrollable password/details dialogs, 48 dp header target, TalkBack labels (`QA-015`), and updated web companion modal/settings (`QA-017`).

### Added
- `QaRegressionTest.kt` (11 new JVM regression tests) and 3 new fixtures (`sample_epub2.epub`, `sample_duplicates.zip`, `empty.zip`) — **67 `@Test` methods across 10 test classes and 33 fixtures**.
- `/documentation/COMPREHENSIVE_QA_REPORT.md` and `/documentation/DIRECT_APK_DOWNLOAD.md`.

### Verified CI & Remaining Limits
- **GitHub Actions Run `#52774322552` (`2e0d3e6b13`, `141s`):** All 18 active steps green; raw APK live (`HTTP/2 200`, `20,904,696` bytes, SHA-256 `6bb8d834a41ca05d4bfbc2eb6d9cbae6e07f855e5b1b3616bfd246df5f4d187b`, 0 forbidden binary permissions).
- Physical Android device/emulator testing remains **blocked** (final verdict: **READY FOR DEVICE ACCEPTANCE TESTING**).

## 0.3.0 — Milestone 3 Real-World Reliability & Compatibility (2026-12-29, Verified CI `#52582978341`)
### Fixed
- **In-App File Picker (`OneViewNavHost.kt`):** Added all missing DOCX/DOCM/DOTX, XLSX/XLSM/XLTX, PPTX/PPTM/PPSX, ODT, ODS, ODP, EPUB, HTML/XHTML, SVG, RTF, ZIP, CBZ, JAR, TAR, GZ, and TGZ MIME types so users can open every supported format from inside ONEVIEW.
- **PDF Reliability & Caching (`PdfDocumentEngine.kt`):** Fixed `renderer.pageCount` logged after `close()`, added `FileTooLarge` handling on unseekable 100 MB cache limit, and added a bounded 3-page LRU bitmap cache with clean disposal.
- **WebView Leak & CBZ OOM Prevention (`RichViewerComponents.kt`):** Destroyed native `WebView` on `DisposableEffect`, replaced `html.hashCode()` tag check with exact string tracking, added power-of-2 `decodeSampledBitmap` downsampling for CBZ/ZIP image previews, and made archive entry loading cancellable.
- **Archive & Empty-File Edge Cases (`SafeZipReader.kt`, `ArchiveDocumentEngine.kt`, `DocumentRouter.kt`, `DocumentModels.kt`):** Added standalone `.gz` vs `.tar.gz` auto-detection + bounded `.gz` text preview, `PK` header validation so corrupt/empty ZIPs fail honestly, encrypted ZIP detection, safe TAR truncation, and `DocumentError.EmptyDocument` for 0-byte files.
- **External Provider Hardening (`FilenameHelper.kt`, `FileDetector.kt`, `MainActivity.kt`, `AndroidManifest.xml`, `FormatRegistry.kt`):** Looped header sniffing for slow cloud providers, URL-decoded/sanitized filenames, dotfile extension guard, `Toast` notice for `ACTION_SEND_MULTIPLE`, and aligned 117 lowercase OOXML macroenabled/template, `comicbook+zip`, `text/x-markdown`, and JAR MIME filters (zero network/storage permissions).
- **CI Diagnostics & Fixture Validation (`.github/workflows/android-ci.yml`, `sample.pptx`):** Added JUnit XML and Android Lint XML error extractors to CI annotations and fixed an unclosed `</a:txBody>` tag in `sample.pptx` caught by `RealFixturesIntegrationTest` (CI `#52581183352`).
- **Startup Cache Hygiene (`OneViewApplication.kt`):** Cleans orphaned `viewer_tmp/` files on startup.

### Added
- **Offline Find-in-Document Search (`RichViewerComponents.kt`, `ViewerScreen.kt`):** Added 100% offline `WebView.findAllAsync` / `findNext` search (with JS disabled) for EPUB chapters, DOCX/ODT, HTML, Markdown, and RTF.
- **Navigation, Zoom & Accessibility (`ViewerScreen.kt`):** Tap-to-jump `PageJumpDialog` (48dp touch targets & TalkBack labels), double-tap zoom + clamped pan bounds on PDF/images, per-URI search/dialog state reset, and enriched File Details dialog.
- **Real Fixture Suite & Integration Tests:** Generated 30 genuine binary/text fixtures in `android/app/src/test/resources/fixtures/` (27 mirrored in `/test-samples/`), added `RealFixturesIntegrationTest.kt` and `FilenameAndEdgeCaseTest.kt` (9 test classes total), and added `/documentation/LEGACY_FORMATS_INVESTIGATION.md`.

### Verified CI & Remaining Limits
- **GitHub Actions Run `#52582978341` (`bc62cb8bc3`):** Passed `compileDebugKotlin`, `assembleDebug`, `testDebugUnitTest` (all 9 test classes & 30 real fixtures), `lintDebug` (0 errors), and offline manifest invariant (0 permissions); uploaded **`oneview-debug-apk` (19.3 MB, `sha256:e753b3e28d18f71d020ed8d4a973b40ec2b9d9aed7dde84d3c806fcb66a4b4b3`)** and **`oneview-android-reports` (84.1 KB)**.
- Physical Android device/emulator testing remains **blocked** without an Android device or emulator.

## 0.2.0 — Milestone 2 Offline Document Engines (2026-12-29, Verified CI `#52578821764`)
### Added (Pure Kotlin — Zero New External Dependencies)
- **Safe Offline Parsing Layer (`SafeZipReader.kt`, `SafeXmlParser.kt`):** Added safe archive path confinement, streaming byte/entry caps, POSIX/USTAR TAR & GZIP-TAR listing, entity-safe DOM XML parsing (JVM & Android ART compatible), and namespace-safe relationship attribute lookup (`attrRel`).
- **Office & OpenDocument (`OfficeParsers.kt`, `OfficeDocumentEngine.kt`):** Basic offline Level 1 views for **DOCX/DOCM/DOTX**, **XLSX/XLSM/XLTX** (multi-sheet tabs, shared/inline strings, booleans, cached formula values, row filtering), **PPTX/PPTM/PPSX** (paged slides, tables, embedded images, speaker notes), **ODT**, **ODS** (safe repeat caps), and **ODP**. Encrypted Office containers return an honest password-required message.
- **EPUB 2/3 (`EpubParser.kt`, `EpubDocumentEngine.kt`):** Offline chapter reader with NCX/NAV Table of Contents, saved reading position, font-size control, bounded local image inlining (2 MB cap), and honest DRM detection.
- **Rich Web & Markup (`RichWebDocumentEngine.kt`, `StructuredParsers.kt`):** Offline sanitized rendering for **Markdown, HTML/XHTML, SVG, and RTF** inside a locked-down `SandboxedOfflineWebView` (JavaScript, network, and file access disabled) with a Raw Source toggle.
- **Enhanced Structured Text (`TextDocumentEngine.kt`):** Interactive RFC-4180 **CSV/TSV** table view (auto delimiter detection, Table/Source toggle, 2,000 × 64 cap), **JSON** pretty-printing with invalid warnings, and **XML** formatting with safe raw fallback.
- **Safe Archive Browser (`ArchiveDocumentEngine.kt`):** Streaming browser for **ZIP, CBZ, JAR, TAR, GZ, and TGZ** with search and bounded inline text/image previews inside ZIP/CBZ.
- **Adaptive Viewer UI & Manifest (`RichViewerComponents.kt`, `ViewerScreen.kt`, `AndroidManifest.xml`, `FormatRegistry.kt`, `SignatureSniffer.kt`, `FileDetector.kt`):** Scoped `ACTION_VIEW`, `ACTION_SEND`, and `ACTION_SEND_MULTIPLE` filters across all newly supported MIME types (zero network or broad storage permissions).
- **JVM Unit Tests:** Added `SafeZipAndXmlTest.kt`, `StructuredParsersTest.kt`, `EpubParserTest.kt`, and `OfficeParsersTest.kt`, and updated `FormatRegistryTest.kt` and `SignatureSnifferTest.kt`.

### Fixed
- **CI Run `#52578251669` Fixes (`SafeXmlParser.kt`, `RichWebDocumentEngine.kt`):** Replaced `XMLConstants.ACCESS_EXTERNAL_DTD` / `ACCESS_EXTERNAL_SCHEMA` (missing from Android SDK stubs) with standard JAXP URI strings inside `runCatching`, and replaced `Regex.replaceFirst` lambda with `find()` + `replaceRange()`.
- **Pre-CI Static Audit (`StructuredParsersTest.kt`):** Caught and fixed a Kotlin raw-string triple-quote terminator collision on line 40 (`"Said ""hi"""`).
- **OOXML Attribute Collision (`OfficeParsers.kt`, `SafeXmlParser.kt`):** Fixed `<p:sldId id="256" r:id="rId1"/>` relationship lookup using `attrRel`.

### Verified CI & Remaining Limits
- **GitHub Actions Run `#52578821764` (`bf557647d1`):** Passed `compileDebugKotlin` (32s), `assembleDebug` (18s), `testDebugUnitTest` (4s), `lintDebug` (44s), and offline manifest invariant; uploaded **`oneview-debug-apk` (19.3 MB)** and **`oneview-android-reports` (79.1 KB)**.
- Legacy binary Office (`.doc`, `.dot`, `.xls`, `.xlt`, `.xlsb`, `.ppt`, `.pps`), `.odg`/`.odf`, and `.rar`/`.7z` remain honestly unsupported (Level 0). Device/emulator runtime testing remains blocked without a physical device or emulator.

## 0.1.3 — Milestone 1.3 Wrapper Generation, KSP Audit & CI Hardening (2026-12-29)
### Fixed / Verified
- **Genuine Gradle Wrapper Committed:** Generated and verified `android/gradlew`, `android/gradlew.bat`, `android/gradle/wrapper/gradle-wrapper.jar` (48,462 bytes, SHA-256 `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`), and `android/gradle/wrapper/gradle-wrapper.properties` (Gradle `9.6.0`, dist SHA-256 `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`). Verified `./gradlew --version` and `./gradlew projects` (`BUILD SUCCESSFUL`).
- **KSP / AGP 9.5 Compatibility Fix:** Updated `ksp` from `2.2.10-2.0.2` (which failed AGP 9.5 built-in Kotlin with `Using kotlin.sourceSets DSL to add Kotlin sources is not allowed`) to `2.3.15` in `android/gradle/libs.versions.toml`.
- **Clean Compose Imports (`Components.kt`):** Preserved top-level imports for `DropdownMenu`, `DropdownMenuItem`, `remember`, `mutableStateOf`, `getValue`, `setValue`.
- **Static Check:** Verified Kotlin package headers, zero unmatched braces/parens across all `.kt` files, all `@string`/`@color`/`@drawable`/`@mipmap`/`@style` references, and zero `INTERNET` / `MANAGE_EXTERNAL_STORAGE` permissions.

### Added / Changed
- **Full Green Android CI (`#52575227593`, commit `6d44c0d`):** Passed all 14 build/verification steps (`compileDebugKotlin` 38s, `assembleDebug` 37s, `testDebugUnitTest` 7s, `lintDebug` 49s, offline manifest invariant) on `angel1237ik-hash/ONEVIEW-Android` and uploaded **`oneview-debug-apk` (19.1 MB, `sha256:73e45ee8...`)** and **`oneview-android-reports` (75 KB)**.
- **CI Run `#52571739273` (`bf07105`) Passed Kotlin/KSP/Room:** SDK 36 setup, wrapper validation, `gradlew projects`, and `:app:compileDebugKotlin` (including Room KSP) all passed with zero errors on `ubuntu-latest`.
- **`compileSdk = 36` AAR Metadata Alignment:** Fixed the 5 `:app:checkDebugAarMetadata` failures (`minCompileSdk=37`) caught in run `#52571739273` by pinning `coreKtx = "1.18.0"`, `lifecycle = "2.10.0"`, and `navigationCompose = "2.9.8"` in `android/gradle/libs.versions.toml` (all verified directly against Google Maven `aar-metadata.properties`).
- Hardened `.github/workflows/android-ci.yml` with `timeout-minutes: 25`, `permissions: contents: read`, Node 24-native action majors (`checkout@v7`, `setup-java@v6`, `setup-android@v4`, `wrapper-validation@v6`, `setup-gradle@v6`, `upload-artifact@v7`), step-by-step log capture (`android/build-logs/*.log`), expanded `::error::` failure-excerpt annotations, APK size/SHA-256 job summary, offline manifest check, and `if: always()` upload of logs, test reports, and lint reports.
- Added `/documentation/NATIVE_BUILD_STATUS.md` and updated `PROJECT_STATUS.md`, `DEPENDENCIES.md`, and `KNOWN_ISSUES.md`.

## 0.1.2 — Milestone 1.2 Native Build Prep, CI Setup & Stabilization (2026-12-28)
### Fixed
- **Maven / AGP / Kotlin / KSP Alignment (`android/gradle/libs.versions.toml`):** Realigned Kotlin (`2.2.10`), KSP (`2.2.10-2.0.2`), Coil (`3.3.0`), Serialization (`1.9.0`), and Coroutines (`1.10.2`) to match `com.android.tools.build:gradle:9.5.0` `.module` requirements after direct Maven inspection caught a Kotlin `2.5.0` vs `2.2.10` metadata conflict.
- **Failure Metadata Preservation (`DocumentModels.kt`, `DocumentRouter.kt`, `ViewerScreen.kt`):** Preserved inspected `DocumentMetadata` inside `LoadResult.Failure` so unsupported, encrypted, expired, or corrupt files display accurate titles, MIME types, signatures, and external-open MIME types.
- **Magic-Byte Detection (`SignatureSniffer.kt`, `FileDetector.kt`, `FormatRegistry.kt`):** Added GIF (`GIF87a`/`GIF89a`), WEBP (`RIFF....WEBP`), and OLE2 (`D0 CF 11 E0`) signature sniffing, added OpenDocument (`odt`/`ods`/`odp`) Level 0 recognition, and guarded ContentResolver metadata queries.
- **Engine Safety (`PdfDocumentEngine.kt`, `TextDocumentEngine.kt`, `ImageDocumentEngine.kt`):** Added zero-page PDF guard, proportional bitmap scaling without landscape distortion, honest API < 35 encrypted PDF error messaging, `Result<Bitmap>` rendering with retry, and UTF-8/UTF-16 BOM stripping with accurate truncation detection.
- **External Intents, Immersive Viewer & Contextual Menus (`AndroidManifest.xml`, `MainActivity.kt`, `Components.kt`, `ViewerScreen.kt`, `OneViewNavHost.kt`):** Aligned `ACTION_SEND` / `ACTION_SEND_MULTIPLE` MIME filters, added `ClipData` URI fallback, added truncation banner and `PermissionDenied` recovery actions, fixed edge-to-edge immersive top padding + exit control, and added contextual `DropdownMenu` actions (`Open`, `Save`/`Remove from Saved`, `Remove from history`) on file rows.

### Added
- `android/gradle/wrapper/gradle-wrapper.properties` pinned to `gradle-9.6.0-bin.zip`.
- Persistent GitHub Actions workflow in `.github/workflows/android-ci.yml` (`:app:assembleDebug`, `:app:testDebugUnitTest`, `:app:lintDebug`, artifact upload).
- Expanded JVM unit tests (`SignatureSnifferTest.kt`, `TextStreamDecoderTest.kt`, `FormatRegistryTest.kt`).
- Non-sensitive `/test-samples/` verification suite and `/documentation/NATIVE_BUILD_GUIDE.md`.

## 0.1.1 — Milestone 1.1 Mobile-First Refinement & Native Static Audit (2026-12-28)
### Fixed
- Removed conflicting `org.jetbrains.kotlin.android` plugin from Gradle files (incompatible with AGP 9.5 built-in Kotlin) and moved `kotlin { jvmToolchain(17) }` to top-level in `android/app/build.gradle.kts`.
- Added missing `android/app/proguard-rules.pro`.
- Fixed `FilesScreen.kt` nested scrollable container crash risk (`LazyVerticalGrid` inside `LazyColumn`).
- Switched `OneViewNavHost.kt` state (`currentTab`, `selectedCategory`, `activeViewerUri`) to `rememberSaveable` and added `BackHandler` to close the viewer gracefully.
- Passed real `detectedMimeType` instead of `*/*` when handing unsupported files off to external apps.

### Added / Changed
- Adaptive phone (`NavigationBar`), tablet (`NavigationRail`), and desktop (`PermanentNavigationDrawer` / sidebar) layouts across Android and web companion.
- Horizontally scrollable category strips on compact mobile Home screens.
- Complete `FilesScreen` filter strip (`All, PDF, Docs, Sheets, Slides, Books, Images, Text, Archives, More`), sort dropdown, and list/grid toggle on Android.
- Enhanced Android `ViewerScreen` with PDF password prompt dialog, pan+pinch zoom, context-sensitive toolbars (PDF/Text/Image), bookmark toggle, immersive tap-to-hide bars, and file details dialog.
- Adaptive ONEVIEW launcher icon (`ic_launcher_background/foreground/monochrome.xml`, `mipmap-anydpi-v26/ic_launcher{,_round}.xml`).
- `ACTION_SEND_MULTIPLE` safe handling in `MainActivity.kt`.
- JUnit unit tests in `android/app/src/test/kotlin/com/oneview/app/FormatRegistryTest.kt`.
- Office engine decision comparison in `/documentation/OFFICE_ENGINE_DECISION.md`.

## 0.1.0 — Milestone 1 Foundation (2026-12-28)
### Added
- Native Android Kotlin + Jetpack Compose project scaffold under `/android/` (`com.oneview.app`, Gradle Version Catalog).
- Offline-first `AndroidManifest.xml` with scoped `ACTION_VIEW` / `ACTION_SEND` intent filters only for verified formats (no `INTERNET`, no `MANAGE_EXTERNAL_STORAGE`).
- ONEVIEW Design System (Dark `#0B0F1A`, Light `#F6F8FC`, System mode, Blue/Violet accents, category identification colors, reusable UI components).
- Core contracts, engines, Room DB, DataStore preferences, web companion under `/src/`, and continuity docs under `/documentation/`.
