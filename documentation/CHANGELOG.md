# ONEVIEW — Changelog

## 0.1.3 — Milestone 1.3 Wrapper Generation, KSP Audit & CI Hardening (2026-12-29)
### Fixed / Verified
- **Genuine Gradle Wrapper Committed:** Generated and verified `android/gradlew`, `android/gradlew.bat`, `android/gradle/wrapper/gradle-wrapper.jar` (48,462 bytes, SHA-256 `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`), and `android/gradle/wrapper/gradle-wrapper.properties` (Gradle `9.6.0`, dist SHA-256 `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`). Verified `./gradlew --version` and `./gradlew projects` (`BUILD SUCCESSFUL`).
- **KSP / AGP 9.5 Compatibility Fix:** Updated `ksp` from `2.2.10-2.0.2` (which failed AGP 9.5 built-in Kotlin with `Using kotlin.sourceSets DSL to add Kotlin sources is not allowed`) to `2.3.15` in `android/gradle/libs.versions.toml`.
- **Clean Compose Imports (`Components.kt`):** Preserved top-level imports for `DropdownMenu`, `DropdownMenuItem`, `remember`, `mutableStateOf`, `getValue`, `setValue`.
- **Static Check:** Verified Kotlin package headers, zero unmatched braces/parens across all `.kt` files, all `@string`/`@color`/`@drawable`/`@mipmap`/`@style` references, and zero `INTERNET` / `MANAGE_EXTERNAL_STORAGE` permissions.

### Added / Changed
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
