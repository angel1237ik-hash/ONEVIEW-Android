# ONEVIEW Android — Document Rendering Limitations & Next Steps

**Date:** 2026-12-31  
**Verdict:** **VERDICT 3 — VIEWERS IMPROVED, RUNTIME VISUAL VERIFICATION PENDING**

## Known Format & Engine Limitations

| Format | Limitation | Why |
|---|---|---|
| PDF | No in-PDF text selection or search highlights; no form filling or annotations | Built on Android framework `PdfRenderer` (raster-only on API 26–34) to keep APK lean and offline-safe |
| PDF (password) | Password unlock UI only available on **Android 15 (API 35+)** | `PdfRenderer` `LoadParams` password API was added in API 35 |
| DOCX / ODT | Approximate reflowable preview (not exact Word pagination); complex floating text boxes, tracked changes, footnotes, SmartArt, and charts omitted | Pure-Kotlin XML-to-HTML converter without LibreOffice/native layout engine |
| DOCX | Table `vMerge` (row spans) not yet rendered (`gridSpan` column spans are supported) | Kept parser focused & low-risk for this pass |
| XLSX / ODS | Displays **cached** formula results plus formula text in the inspector bar; **does not recalculate formulas live**; charts, pivot tables, conditional formatting, and theme-indexed colors (`theme="..."` tints) are not evaluated | Full spreadsheet formula engine is outside offline viewer scope |
| PPTX / ODP | Simplified slide cards (no animations, transitions, freeform vector shapes, SmartArt, or exact absolute `xfrm` positioning) | Uses semantic flow inside aspect-ratio-aware slide cards |
| EPUB | No page-curl/column pagination within a single long chapter; DRM-encrypted EPUBs honestly rejected | Reflowable vertical WebView per chapter keeps offline security tight |
| Markdown / HTML | External web images, CSS stylesheets, and JavaScript are strictly blocked | Offline privacy & XSS security invariant |
| RTF | Embedded `\pict` images, tables, and complex list numbering are simplified | Pure-Kotlin state-machine parser |
| Archives (`tar`/`tgz`) | Listing supported; inline entry preview only for ZIP, CBZ, and standalone GZIP | Sequential tar streaming avoids temp extraction to disk |
| Legacy Office (`doc`, `xls`, `ppt`, `xlsb`) | Not rendered natively; honest boundary screen offers external handoff | Binary OLE2 / BIFF formats remain deferred (see `LEGACY_FORMATS_INVESTIGATION.md`) |

## Build & Verification Gap in This Environment

Because this container lacks `java`, `javac`, `gradle`, `adb`, `gh`, and `.git` remote history:

1. **Not yet compiled:** Run `./gradlew assembleDebug` to confirm Kotlin 2.2.10 + Compose BOM 2026.04.01 compilation.
2. **Not yet unit-tested:** Run `./gradlew testDebugUnitTest` to execute all 12 JVM suites (11 existing + `StructuredTreeAndOverhaulTest`).
3. **Not yet visually tested on emulator:** Install on API 34 emulator and inspect every upgraded viewer in dark & light themes.
4. **Not yet pushed/released:** Push the updated `android/` and `documentation/` directories to `https://github.com/angel1237ik-hash/ONEVIEW-Android` to trigger GitHub Actions CI and publish a new direct-install APK.
