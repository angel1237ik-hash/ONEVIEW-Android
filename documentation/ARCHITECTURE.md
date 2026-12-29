# ONEVIEW — Architecture

## Design Goals
1. One unified, minimal interface — automatic format detection without manual modes.
2. Offline-first processing with zero forced accounts, ads, or broad storage permissions.
3. Plug-in `DocumentEngine` boundary so adding Office, EPUB, or archive engines never requires rewriting Home, Files, Saved, or Settings.
4. Honest error and capability modeling (no fake rendering or stubbed editing buttons).

## Project Layout
```text
/
├── .github/workflows/
│   └── android-ci.yml               # GitHub Actions CI: JDK 17 + Android SDK 36 + Gradle 9.6.0
├── android/                         # Native Android Kotlin + Jetpack Compose app (com.oneview.app)
│   ├── gradle/
│   │   ├── libs.versions.toml       # Aligned versions (AGP 9.5.0, Kotlin 2.2.10, KSP 2.2.10-2.0.2, Coil 3.3.0)
│   │   └── wrapper/gradle-wrapper.properties
│   └── app/src/
│       ├── main/kotlin/com/oneview/app/
│       │   ├── OneViewApplication.kt    # Manual DI container
│       │   ├── MainActivity.kt          # Edge-to-edge, SplashScreen, external intents + ClipData fallback
│       │   ├── navigation/              # Adaptive NavHost + SAF picker + direct viewer launch
│       │   ├── core/
│       │   │   ├── model/               # DocumentModels, CapabilityLevel, DocumentError, LoadResult
│       │   │   ├── designsystem/        # Color, Theme, reusable Compose components & contextual menus
│       │   │   ├── document/            # DocumentEngine & DocumentSession contracts
│       │   │   ├── detection/           # FormatRegistry, SignatureSniffer (JVM-pure), FileDetector
│       │   │   ├── routing/             # DocumentRouter (Dispatchers.IO, preserves failure metadata)
│       │   │   ├── storage/             # UriDocumentAccess (SAF grants, temp cleanup)
│       │   │   └── database/            # Room DB + DataStore preferences
│       │   ├── engines/                 # pdf, text (TextStreamDecoder), image, office (Level 0 boundary)
│       │   └── features/                # home, files, saved, settings, viewer
│       └── test/kotlin/com/oneview/app/ # FormatRegistryTest, SignatureSnifferTest, TextStreamDecoderTest
├── test-samples/                    # Non-sensitive local test documents for manual/device QA
├── src/                             # Secondary React + TypeScript + Tailwind v4 web companion
└── documentation/                   # Continuity docs + OFFICE_ENGINE_DECISION + NATIVE_BUILD_GUIDE
```

## Document Opening Flow
1. User picks a file (SAF `OpenDocument` / `<input type="file">`), drops a file, or launches ONEVIEW via Android `ACTION_VIEW` / `ACTION_SEND` / `ACTION_SEND_MULTIPLE` (with `ClipData` URI fallback).
2. External launches **skip Home** and route the URI directly into `ViewerScreen` / `DocumentViewerShell`.
3. `FileDetector` reads Openable metadata safely (`runCatching`) and delegates header magic-byte inspection (`%PDF-`, PNG, JPEG, GIF, WEBP, BMP, ZIP `PK`, OLE2) and container disambiguation to `SignatureSniffer`.
4. `DocumentRouter` runs on `Dispatchers.IO`, selects the matching `DocumentEngine`, and preserves inspected `DocumentMetadata` across **both** `LoadResult.Success` and `LoadResult.Failure`.
5. On success, metadata + reading position are persisted locally (`Room` / IndexedDB) and rendered offline (PDF pages preserve white canvas regardless of app theme).
6. On failure or Level 0 format, `ViewerScreen` presents accurate file details, external-app handoff using the real MIME type, API < 35 encrypted-PDF clarity, or SAF re-pick / history removal on expired URI permissions.

## Adaptive Layouts
- **Compact (`< 600dp` Android / `< 768px` web):** Bottom navigation bar, horizontally scrollable category row, full-width primary action, no sidebar.
- **Medium (`600dp–839dp` Android / `768px–1023px` web):** Compact `NavigationRail` on left with expanded content.
- **Expanded (`>= 840dp` Android / `>= 1024px` web):** Permanent sidebar / drawer, wider category strip, wider management workspace.

## Persistence & Privacy
- **Android:** Room (`oneview_local.db`) for recents, favorites, and reading position; DataStore (`oneview_preferences`) for theme, accent, and reading settings. Zero `INTERNET` or `MANAGE_EXTERNAL_STORAGE` permissions.
- **Web:** IndexedDB (`oneview_local_store`) for cached file blobs (capped at 25 MB each) and metadata; `localStorage` for preferences. No backend uploads.
