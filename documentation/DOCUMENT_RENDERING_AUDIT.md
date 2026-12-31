# ONEVIEW Android — Document Rendering Audit

**Audit Date:** 2026-12-31  
**Baseline:** `v0.3.0` (`versionCode = 3`, prior P0 PDF pipe/ESPIPE fixes verified earlier on GitHub Actions `#52792307134` / `#52792307162`)  
**Target Repository:** `https://github.com/angel1237ik-hash/ONEVIEW-Android`  
**Final Overhaul Verdict:** **VERDICT 3 — VIEWERS IMPROVED, RUNTIME VISUAL VERIFICATION PENDING**

## Executive Summary

An end-to-end audit of the Android document viewer layer identified **9 structural and rendering fidelity gaps** centered around a monolithic `1,146`-line `ViewerScreen.kt`, raw plain-text fallback for JSON/XML, single-page-only PDF display, stripped Office styling metadata, and missing comic/reading themes.

All parser, engine, modular viewer UI, and JVM unit-test upgrades have been implemented in source code. However, because this build container does not include `java`, `javac`, `gradle`, `adb`, `gh`, or a `.git` repository with remote credentials, **runtime compilation, JVM test execution, and emulator visual verification remain pending**.

## Fidelity Scale (0–5)

| Level | Meaning |
|---|---|
| `0` | Unsupported / fails safely |
| `1` | Raw text dump / flat listing only |
| `2` | Basic readable structure, significant styling/layout lost |
| `3` | Structured, interactive viewer preserving core formatting & navigation |
| `4` | High-fidelity visual layout closely matching authoring tools |
| `5` | Reference-grade native fidelity (annotations, live formulas, full typography/charts) |

## Pre-Overhaul Audit Findings

| # | Area | Finding (Before) | Severity | Resolution Implemented |
|---|---|---|---|---|
| 1 | JSON / XML / XSL / XSD | Rendered as raw monospace `Text(...)` with no tree, collapse, syntax colors, or path copy | High | Added `StructuredTreeModels.kt` + `JsonTreeViewer` & `XmlTreeViewer` (collapsible tree, syntax colors, JSONPath/XPath copy, Expand/Collapse All, search, raw toggle) |
| 2 | PDF | Single-page `Image` only; no continuous scroll, no mixed aspect-ratio sizing, no thumbnail navigation | High | Added `PdfContinuousViewer` (`LazyColumn`, `getPageSizePt`, pinch/double-tap zoom, fit-width toggle) + `PdfThumbnailDialog` (`renderThumbnail`, LRU caches) |
| 3 | DOCX | Ignored run colors, font sizes, shading, paragraph alignment, `w:gridSpan` merges, headers/footers | High | Upgraded `OfficeParsers.parseDocx` + `.ov-paper` / `.ov-hf` / `.ov-hf-footer` + `ReaderThemeSelectorRow` |
| 4 | XLSX | Ignored `xl/styles.xml`, number formats (`%`, currency, dates), `<f>` formulas, `<mergeCells>`, no cell inspector | High | Upgraded `OfficeParsers.parseXlsx` (`SpreadsheetCellMeta`) + `SpreadsheetViewer` (formula bar, jump-to-cell, zoom buttons, merge badge, styled cells) |
| 5 | PPTX | Ignored `<p:sldSz>` aspect ratio, `<p:bg>` color, forced every text box into `<ul>`, no swipe nav or thumbnails | High | Upgraded `OfficeParsers.parsePptx` + `PresentationViewer` (`HorizontalPager`, `SlideThumbnailDialog`, `SpeakerNotesDialog`, subtitle vs paragraph vs bullet differentiation) |
| 6 | EPUB | No Light/Sepia/Dark reading themes, no reading progress bar, minimal metadata header | Medium | Upgraded `EpubDocumentSession.renderChapterHtml` + `EbookViewer` (`ReaderTheme`, `LinearProgressIndicator`, author/publisher/language header, TOC dialog) |
| 7 | Markdown / RTF | Fenced code blocks lacked language header; Markdown blocked inline `data:image/`; RTF ignored `\colortbl`, `\fsN`, `\qc/\qr/\qj` | Medium | Upgraded `StructuredParsers.markdownToHtml` and `rtfToHtml` (with immediate current-paragraph alignment tracking) |
| 8 | CBZ / Archives | CBZ comic archives opened as a flat filename list instead of a page-by-page reader | Medium | Upgraded `ArchiveViewer` with dual-mode `CbzComicReader` (`HorizontalPager`, sampled bitmaps, pinch/double-tap zoom) + sorted `ArchiveBrowserView` |
| 9 | TXT / Architecture | TXT lacked `SelectionContainer`, line numbers toggle, and encoding badge; `ViewerScreen.kt` was a `1,146`-line monolith | Medium | Created `PlainTextViewer` + split viewer UI into 9 focused files under `features/viewer/viewers/` |

## Static Audit Defects Caught & Fixed

While auditing the new Kotlin files without a local JDK, a custom Kotlin-aware lexer and static import checker identified and resolved **5 real defects**:

1. `OfficeParsers.kt` (lines 111–113, 245–246): triple-quoted strings ending with `""""` (invalid Kotlin syntax) — replaced with escaped double-quoted strings.
2. `StructuredParsers.kt` (line 113): 6-element destructuring on `List<String>` (Kotlin stdlib only defines `component1..5`) — replaced with indexed palette lookup.
3. `PdfViewer.kt`: `calculateZoom(event)` / `calculatePan(event)` called as top-level functions instead of `PointerEvent` extensions, plus conditional `detectTransformGestures` that blocked pinch-in from `1f` — replaced with custom pinch-aware `awaitPointerEventScope` preserving single-finger `LazyColumn` scroll.
4. `SpreadsheetViewer.kt`: double `=` prefix (`"fx ==SUM(...)"`) on formulas already prefixed with `=` by `OfficeParsers.kt` — normalized via `removePrefix("=")`.
5. `StructuredTreeAndOverhaulTest.kt`: triple-quoted string ending with `""""` in `colspan="2"` assertion — replaced with escaped string.
