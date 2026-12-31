# ONEVIEW Android — Visual Fidelity Report

**Date:** 2026-12-31  
**Verdict:** **VERDICT 3 — VIEWERS IMPROVED, RUNTIME VISUAL VERIFICATION PENDING**

## Honesty Statement

No Android emulator, JDK, or Gradle toolchain is available inside this workspace container. Accordingly, **no post-overhaul screenshots were captured and no visual runtime pass is claimed**. All visual scores below separate **source-level architectural capability** from **unverified runtime rendering**.

## Visual Improvements Implemented in Source

### PDF (`PdfContinuousViewer` + `PdfThumbnailDialog`)
- Neutral elevated canvas (`#0A0E17` dark / `#E9EDF3` light) with crisp white page cards, rounded corners (`4.dp`), and soft drop shadow (`3.dp`).
- Accurate per-page aspect ratios via `PdfDocumentSession.getPageSizePt`, eliminating cropping or distortion on mixed portrait/landscape PDFs.
- Continuous vertical scrolling via `LazyColumn`, pinch-to-zoom (`1x–3.5x`), double-tap zoom (`2.25x`), horizontal pan when zoomed, fit-to-width vs padded margins toggle, and 3-column thumbnail grid dialog.

### JSON & XML (`JsonTreeViewer` + `XmlTreeViewer`)
- Replaced raw unstyled text dump with indented collapsible trees, distinct dark/light-aware syntax hues (keys/tags blue, strings/attr values green, numbers/attr names amber, booleans violet, null muted).
- Added sticky JSONPath/XPath bar with copy-to-clipboard, Expand All / Collapse All buttons, auto-expanding search matches, malformed syntax banner, and raw source toggle.

### Word / DOCX / ODT (`OfficeRichDocumentViewer`)
- Content framed inside `.ov-paper` with subtle border and elevation, capped at `820px` readable line measure.
- Preserves paragraph alignment (`center`, `right`, `justify`), run font color, font size (`pt`), highlight shading, table column spans (`colspan`), cell background fills, and subtle header/footer bars (`.ov-hf`, `.ov-hf-footer`).
- Added Light / Sepia / Dark `ReaderThemeSelectorRow`.

### Spreadsheets (`SpreadsheetViewer`)
- Applies `SpreadsheetCellMeta`: bold text, text color hex, solid fill background hex, horizontal alignment, right-aligned numeric cells, and `[col×row]` merge indicator badges.
- Sticky Excel column letters (`A, B, C...`), highlighted active row/column headers, bordered active cell, formula bar showing cell ref + `fx =...` expression + copy button, jump-to-cell dialog, and zoom controls (`-`/`+`).

### Presentations (`PresentationViewer`)
- Centered `.ov-slide` canvas applying slide `aspectRatio` and `bgColorHex`, with `HorizontalPager` swipe transitions.
- Differentiates title, subtitle, single paragraph, and multi-line bullet lists instead of forcing every shape into `<ul>`.
- Added 2-column `SlideThumbnailDialog` with background color preview and speaker-notes badge.

### eBooks, Markdown, RTF (`EbookViewer`, `RichWebDocumentViewer`)
- **EPUB:** `LinearProgressIndicator` reading progress bar, Light / Sepia / Dark themes (`#FFFFFF` / `#F8F1E3` / `#0B0F1A`), `max-width: 720px`, `1.72` line height, chapter-1 book metadata card.
- **Markdown:** `.ov-code-block` with uppercase `.ov-code-lang` header bar and safe inline `data:image/` rendering.
- **RTF:** `\colortbl` colors, `\fsN` sizes, and immediate `\ql/\qc/\qr/\qj` alignment applied directly to the active paragraph.

### CBZ Comics, Archives & Plain Text
- **CBZ:** Dark-canvas `HorizontalPager` comic reader with page indicator bar, sampled bitmaps, pinch/double-tap zoom, and quick switch to archive file browser.
- **TXT / Logs:** Clean `SelectionContainer`, optional right-aligned line-number gutter, charset/line-count metadata strip, word-wrap toggle, and yellow inline search highlights.

## Visual Verification Checklist (Pending Emulator Run)

- [ ] Capture screenshots on API 34 emulator (dark & light system themes) for PDF (portrait, landscape, mixed), DOCX, XLSX, PPTX, EPUB (Light/Sepia/Dark), JSON tree, XML tree, Markdown, RTF, CBZ comic, and TXT with line numbers.
- [ ] Verify touch gesture arbitration between `LazyColumn` vertical scroll and two-finger pinch-to-zoom on `PdfContinuousViewer`.
- [ ] Verify `HorizontalPager` swipe transitions and inner WebView zoom behavior on `PresentationViewer`.
- [ ] Verify formula bar truncation and horizontal scroll smoothness on wide XLSX workbooks (20+ columns).
