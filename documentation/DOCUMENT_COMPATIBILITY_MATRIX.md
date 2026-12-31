# ONEVIEW Android — Document Compatibility Matrix

**Last Updated:** 2026-12-31  
**Verification State:** Source code updated; **overhaul runtime visual verification pending** (VERDICT 3).

| Format Family | Extensions | Engine / Viewer | Pre-Overhaul Level | Target Post-Overhaul Level | Runtime Status |
|---|---|---|---|---|---|
| PDF | `pdf` | `PdfDocumentEngine` + `PdfContinuousViewer` | `2` (single-page only) | `3` (continuous scroll, mixed aspect ratios, zoom/pan, thumbnail grid) | Baseline `v0.3.0` verified; overhaul **Unverified** on emulator |
| JSON | `json` | `TextDocumentEngine` + `JsonTreeViewer` | `1` (raw monospace) | `3` (collapsible syntax-colored tree, JSONPath, search, copy, raw toggle) | **Unverified** (pending CI/emulator) |
| XML / Schema | `xml`, `xsl`, `xsd` | `TextDocumentEngine` + `XmlTreeViewer` | `1` (raw monospace) | `3` (XXE-safe collapsible tree, attrs/namespaces, XPath, copy, raw toggle) | **Unverified** (pending CI/emulator) |
| Word (OOXML) | `docx`, `docm`, `dotx` | `OfficeDocumentEngine` + `OfficeRichDocumentViewer` | `2` (plain structure) | `3` (colors, sizes, shading, align, `gridSpan`, headers/footers, paper frame, themes) | **Unverified** (pending CI/emulator) |
| OpenDocument Text | `odt` | `OfficeDocumentEngine` + `OfficeRichDocumentViewer` | `2` | `2–3` (headings, lists, tables, images, paper frame, themes) | **Unverified** (pending CI/emulator) |
| Excel (OOXML) | `xlsx`, `xlsm`, `xltx` | `OfficeDocumentEngine` + `SpreadsheetViewer` | `2` (unstyled text grid) | `3` (styles, fills, `%`/currency/dates, `<f>` formula bar, merge badge, jump-to-cell, zoom) | **Unverified** (pending CI/emulator) |
| OpenDocument Sheet | `ods` | `OfficeDocumentEngine` + `SpreadsheetViewer` | `2` | `2–3` (multi-sheet grid, formula bar, jump-to-cell, zoom, filter) | **Unverified** (pending CI/emulator) |
| CSV / TSV | `csv`, `tsv` | `TextDocumentEngine` + `SpreadsheetViewer` | `2` | `3` (delimiter auto-detect, formula bar inspector, jump-to-cell, zoom, raw toggle) | **Unverified** (pending CI/emulator) |
| PowerPoint (OOXML) | `pptx`, `pptm`, `ppsx` | `OfficeDocumentEngine` + `PresentationViewer` | `2` (all text as `<ul>`, no swipe) | `3` (aspect ratio, bg color, text color, subtitle vs para vs bullets, `HorizontalPager`, thumbnails, speaker notes) | **Unverified** (pending CI/emulator) |
| OpenDocument Deck | `odp` | `OfficeDocumentEngine` + `PresentationViewer` | `2` | `2–3` (`HorizontalPager`, thumbnails, speaker notes) | **Unverified** (pending CI/emulator) |
| EPUB 2 / 3 | `epub` | `EpubDocumentEngine` + `EbookViewer` | `2` | `3` (Light/Sepia/Dark themes, progress bar, metadata header, TOC, chapter search) | **Unverified** (pending CI/emulator) |
| Markdown | `md`, `markdown` | `RichWebDocumentEngine` + `RichWebDocumentViewer` | `2` | `3` (GFM tables/tasks, code language header, safe `data:image/`, themes, source toggle) | **Unverified** (pending CI/emulator) |
| RTF | `rtf` | `RichWebDocumentEngine` + `RichWebDocumentViewer` | `2` | `3` (`\colortbl` colors, `\fsN` sizes, `\qc/\qr/\qj` alignment, themes, source toggle) | **Unverified** (pending CI/emulator) |
| HTML / XHTML | `html`, `htm`, `xhtml` | `RichWebDocumentEngine` + `RichWebDocumentViewer` | `2` | `2–3` (strict offline CSP, JS disabled, find-in-document, source toggle) | **Unverified** (pending CI/emulator) |
| SVG | `svg` | `RichWebDocumentEngine` + `RichWebDocumentViewer` | `2` | `2–3` (sanitized vector canvas, zoom, source toggle) | **Unverified** (pending CI/emulator) |
| Comic Archive | `cbz` | `ArchiveDocumentEngine` + `ArchiveViewer` (`CbzComicReader`) | `1` (file list only) | `3` (`HorizontalPager` comic reader, zoom/pan, page counter, toggle to file list) | **Unverified** (pending CI/emulator) |
| Archives | `zip`, `jar`, `tar`, `gz`, `tgz` | `ArchiveDocumentEngine` + `ArchiveBrowserView` | `2` | `2–3` (sorted by name/size, file/folder counts, safe in-memory text/image preview, optional comic mode for image ZIPs) | **Unverified** (pending CI/emulator) |
| Plain Text / Config | `txt`, `log`, `yaml`, `yml`, `ini`, `cfg`, `conf`, `rst` | `TextDocumentEngine` + `PlainTextViewer` | `1–2` | `2–3` (`SelectionContainer`, line numbers toggle, encoding badge, wrap toggle, search highlight) | **Unverified** (pending CI/emulator) |
| Raster Images | `png`, `jpg`, `webp`, `gif`, `bmp`, `heic`, etc. | `ImageDocumentSession` (Coil 3) | `3` | `3` (pinch/double-tap zoom, pan, rotate, fit-to-screen) | Baseline `v0.3.0` verified |
| Legacy Binary Office | `doc`, `xls`, `ppt`, `xlsb` | Boundary / external handoff | `0` | `0` (honest boundary message + Open with another app) | By design |
