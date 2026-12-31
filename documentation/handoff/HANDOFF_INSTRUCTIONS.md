# ONEVIEW Android — Viewer Overhaul Handoff Instructions

## Base Repository & Commit
- **Repository:** `https://github.com/angel1237ik-hash/ONEVIEW-Android`
- **Branch:** `main`
- **Base commit verified against:** `e1b2e49a88f49b41d9f7e6ae191ead6568983dae` (`2026-12-30T22:12:04+05:30`, `"fix(viewer): fix P0 PDF premature-close and add Android 14 emulator CI"`)
- **Diff summary:** `26 files changed, 5081 insertions(+), 1427 deletions(-)` (18 added, 8 modified, 0 deleted, 0 Gradle/dependency/AndroidManifest changes)

## Handoff Artifacts
| File | Size | SHA-256 |
| --- | ---: | --- |
| `documentation/handoff/oneview-viewer-overhaul.patch` | `363295` bytes | `96ea29b634c0ed0d934a6ac06f58b2a125f905b181e10f9dbc994ad73570e570` |
| `documentation/handoff/oneview-viewer-overhaul-files.tar.gz` | `71869` bytes | `2d0931895fd260225902218a137e2464519e4f634694b671d208027ab991d829` |

`git apply --check` passed cleanly against commit `e1b2e49a88f49b41d9f7e6ae191ead6568983dae`.

## Apply, Verify, and Push

```bash
git clone https://github.com/angel1237ik-hash/ONEVIEW-Android.git
cd ONEVIEW-Android
git checkout main
git pull --ff-only origin main

# Option A: Apply unified patch
git apply --check /path/to/documentation/handoff/oneview-viewer-overhaul.patch
git apply /path/to/documentation/handoff/oneview-viewer-overhaul.patch

# Option B (alternative): Extract the 26 added/modified files directly
# tar -xzf /path/to/documentation/handoff/oneview-viewer-overhaul-files.tar.gz

# Run local Gradle checks (requires JDK 17 + Android SDK 36)
cd android
./gradlew --version
./gradlew projects
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
cd ..

# Commit and push to trigger existing GitHub Actions CI + API 34 emulator suite
git status
git add android documentation
git commit -m "feat(viewer): modular 9-viewer overhaul and audit fixes"
git push origin main
```

## What Triggers Automatically on Push to `main`
- **`.github/workflows/android-ci.yml`**: JDK 17, Android SDK 36, Gradle wrapper validation, `:app:compileDebugKotlin`, `:app:assembleDebug`, `:app:testDebugUnitTest`, `:app:lintDebug`, manifest & `aapt2` checks, artifact upload, and `latest-debug` release publishing.
- **`.github/workflows/android-runtime-validation.yml`**: Boots Android 14 (API 34) emulator, runs `.github/scripts/run-emulator-validation.sh` (`OneViewRuntimeTest` `t01`–`t06`), and validates unsigned release APK & AAB with R8.

## Defect Fixes Included in This Handoff (Beyond Initial Overhaul)
1. `PdfViewer.kt`: Fixed frame-0 `detectedPage` (`derivedStateOf<Int?>` returning `null` while `visibleItems.isEmpty()`) so restored Room `currentPage` is not reset to `0`.
2. `ViewerScreen.kt`: Restored `contentDescription = if (fitToWidth) "Fit page" else "Fit width"` for `OneViewRuntimeTest.t02` compatibility.
3. `ArchiveViewer.kt`: Moved `decodeSampledBitmap(content.bytes, maxDimPx = 1800)` inside `CbzComicReader` onto `kotlinx.coroutines.Dispatchers.Default`.
4. `SpreadsheetViewer.kt`: Added horizontal scroll (`hScroll.scrollTo(...)` with `LocalDensity`) alongside vertical scroll on Jump-to-Cell.
5. `StructuredParsers.kt`: Added explicit `java.util.Locale.US` to `String.format` in `rtfToHtml`.
6. `StructuredTreeModels.kt`: Removed redundant `if (expanded)` branch in JSON object `valuePreview`.

## Status Notice
- This overhaul has **not** yet been compiled, unit-tested via Gradle, linted by Android Lint, or visually verified on an Android device/emulator because JDK, Gradle, Android SDK, ADB, and GitHub push authentication are unavailable in the originating container.
- The prior `latest-debug` release (`ONEVIEW-latest-debug.apk`, `20,921,311` bytes, `2026-12-30T14:42:24Z`) and green CI runs (`#52792307134`, `#52792307162`) belong to the **pre-overhaul baseline** (`dfbc26a834`), not this patch.
