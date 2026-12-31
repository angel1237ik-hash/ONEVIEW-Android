# ONEVIEW Android — Document Viewer Architecture

**Last Updated:** 2026-12-31  
**Package Root:** `com.oneview.app`

## Architectural Shift

The pre-overhaul `ViewerScreen.kt` (`1,146` lines) mixed document loading, Room persistence, PDF bitmap state, raw text fallbacks, and format-specific chrome in a single composable. The new architecture separates **engine parsing**, **shared sandboxed primitives**, **format-specific viewer composables**, and the **screen orchestrator**.

## Module Layout

### 1. Engine & Parser Layer (`engines/`)

| File | Responsibility |
|---|---|
| `engines/structured/StructuredTreeModels.kt` *(new)* | `ReaderTheme` (`LIGHT`, `SEPIA`, `DARK`), `SpreadsheetCellMeta`, `JsonValueKind`, `JsonTreeRow`, `StructuredTreeParsers` (JSON & XXE-safe XML tree parsing, flattening, expandable path collection) |
| `engines/structured/StructuredParsers.kt` *(updated)* | `ParsedTableData` with `cellMeta`/`frozenRows`/`frozenCols`; `wrapOfflineHtmlDocument` theme palettes + container CSS; Markdown code language header & safe `data:image/`; RTF `\colortbl`, `\fsN`, immediate `\qc/\qr/\qj/\ql` alignment |
| `engines/pdf/PdfDocumentEngine.kt` *(updated)* | Hardened `PdfRenderer` with `ReentrantLock`, pipe/ESPIPE temp-copy fallback, OOM step-down, `pageCache` (LRU 6), `thumbCache` (LRU 16), `getPageSizePt`, `renderThumbnail` |
| `engines/office/OfficeParsers.kt` *(updated)* | DOCX headers/footers, run color/size/shading, paragraph alignment, table `gridSpan` & shading; XLSX `styles.xml`, `%`/date/currency formatting, `<f>` formulas, `<mergeCells>`; PPTX `sldSz` aspect ratio, `bg` solid hex, subtitle/paragraph/bullet differentiation |
| `engines/office/OfficeDocumentEngine.kt` *(updated)* | Optional `ReaderTheme` for DOCX/ODT paper canvas; aspect-ratio & background-aware slide HTML card |
| `engines/epub/EpubDocumentEngine.kt` *(updated)* | `ReaderTheme`, `lineHeight`, `maxWidthPx = 720`, chapter-1 book metadata header (title, author, publisher, language) |
| `engines/web/RichWebDocumentEngine.kt` *(updated)* | Optional `ReaderTheme` forwarded to Markdown/RTF/HTML fragment rendering |
| `engines/text/TextDocumentEngine.kt` *(unchanged)* | BOM-aware UTF-8/UTF-16 decoding, bounded 512 KB cap, CSV/TSV/JSON/XML pre-parsing |
| `engines/archive/ArchiveDocumentEngine.kt` *(unchanged)* | Safe streaming ZIP/CBZ/JAR/TAR/GZ/TGZ listing + bounded in-memory entry previews |

### 2. Modular Viewer UI Layer (`features/viewer/viewers/`)

| File | Primary Composables | Key Capabilities |
|---|---|---|
| `SharedViewerComponents.kt` | `SandboxedOfflineWebView`, `FidelityNoticeBanner`, `FindInDocumentBar`, `ReaderThemeSelectorRow`, `PageJumpDialog`, `DocumentDetailsDialog` | Locked-down offline WebView (JS off, network/file/content off, HTTP 403 block, leak-free dispose), shared search/theme/dialogs |
| `PdfViewer.kt` | `PdfContinuousViewer`, `PdfThumbnailDialog` | Continuous vertical `LazyColumn`, mixed aspect ratios, pinch/double-tap zoom + horizontal pan when zoomed, fit-to-width toggle, thumbnail grid |
| `StructuredTreeViewers.kt` | `JsonTreeViewer`, `XmlTreeViewer` | Collapsible syntax-highlighted tree, JSONPath/XPath bar, copy to clipboard, Expand/Collapse All, search auto-expand, malformed banner, raw toggle |
| `SpreadsheetViewer.kt` | `SpreadsheetViewer` | Excel column headers (`A, B, C...`), styled cells (`cellMeta`), merge indicator badge, formula bar inspector, copy cell/formula, jump-to-cell dialog, zoom scale buttons, sheet tabs |
| `PresentationViewer.kt` | `PresentationViewer`, `SlideThumbnailDialog`, `SpeakerNotesDialog` | `HorizontalPager` swipe navigation synced with bottom bar, slide background & aspect-ratio cards, thumbnail grid, speaker notes |
| `EbookViewer.kt` | `EbookViewer`, `EpubTocDialog` | `LinearProgressIndicator` chapter progress bar, Light/Sepia/Dark theme selector, find-in-chapter, TOC dialog |
| `ArchiveViewer.kt` | `ArchiveViewer`, `ArchiveBrowserView` | Dual-mode: `CbzComicReader` (`HorizontalPager` + sampled bitmap zoom) and sorted safe archive browser with text/image preview dialogs |
| `PlainTextViewer.kt` | `PlainTextViewer` | `SelectionContainer`, line numbers gutter toggle, encoding badge (`charsetName`), line count, word-wrap toggle, inline search highlighting |
| `RichDocumentViewer.kt` | `RichWebDocumentViewer`, `OfficeRichDocumentViewer` | Theme selector for reflowable docs, find-in-document bar, preview/raw-source toggle |

### 3. Screen Orchestrator & Backward Compatibility

- `features/viewer/ViewerScreen.kt`: Orchestrates document loading, Room recent/favorite/reading-position persistence, API 35+ PDF password prompt, immersive full-screen toggle, top app bar, contextual `ViewerBottomBar`, dialogs, and delegates content rendering cleanly to `features/viewer/viewers/*`.
- `features/viewer/RichViewerComponents.kt` (`106` lines): Retained strictly as thin delegating wrappers (`SandboxedOfflineWebView`, `SpreadsheetTableView`, `ArchiveBrowserView`, `EpubTocDialog`, `PageJumpDialog`) so no external caller breaks.

## Security Invariants Preserved

- **WebView sandboxing:** `javaScriptEnabled = false`, `blockNetworkLoads = true`, `blockNetworkImage = true`, `allowFileAccess = false`, `allowContentAccess = false`, `domStorageEnabled = false`, `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`, non-`data:` resource interception returns HTTP `403`.
- **XML / XXE protection:** `StructuredTreeParsers.parseXmlTree` uses `SafeXmlParser.parse(..., namespaceAware = true)` exclusively.
- **Archive Zip-Slip & Bomb protection:** `SafeZipReader` caps entries (`2,000`), entry bytes, and total uncompressed bytes; CBZ images are downsampled with `inSampleSize`.
- **Inline Markdown images:** Only `data:image/` URIs are emitted as `<img>`; external `http://`/`https://` image URLs are never fetched.
- **No new Gradle dependencies:** Uses existing `compose-bom 2026.04.01`, `material-icons-extended`, `kotlinx-serialization-json 1.9.0`, and `coil 3.3.0`.
