# ONEVIEW — Format Support & Capability Matrix

Capability levels follow the master specification:
- **Level 0:** Recognized but unsupported (honest fallback shown; no fake rendering)
- **Level 1:** Basic viewing
- **Level 2:** Viewing, searching and navigation
- **Level 3:** Text selection, copy or annotation
- **Level 4:** Basic editing
- **Level 5:** High-fidelity editing

| Format Group | Extensions | MIME Types | Detection | Web Engine / Level | Android Engine / Level | Offline | Editing | Status | Limitations |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **PDF** | `.pdf` | `application/pdf` | Magic `%PDF-` + MIME + ext | `pdfjs-dist 6.5.438` (L2) | `PdfRenderer` API 21+ / API 35 password (L1) | Yes | No | Active | Read-only; no annotations/form fill. Android encrypted PDFs require API 35+; search pending `androidx.pdf`. |
| **Plain Text / Logs / Writing** | `.txt .log .ini .cfg .conf .rst` (web also `.adoc .tex .org .opml .bib .ris`) | `text/plain` | BOM (UTF-8 / UTF-16) + MIME + ext | `TextViewer` (L2) | `TextDocumentEngine` (L2) | Yes | No | Active | Read-only; 8 MB web cap / 512K char Android cap with explicit truncation banner. |
| **Markdown** | `.md .markdown` | `text/markdown` | Ext + MIME + BOM | Safe React `TextViewer` (L2) | `TextDocumentEngine` raw + line search (L2) | Yes | No | Active | Android displays raw Markdown source with search and font-size/wrap controls; rich formatting planned later. |
| **CSV / TSV** | `.csv .tsv` (web also `.tab`) | `text/csv`, `text/tab-separated-values` | Ext + MIME | `CsvViewer` RFC-4180 (L2) | `TextDocumentEngine` raw + line search (L2 raw) | Yes | No | Active | Web renders RFC-4180 table (capped at 2,000 rows); Android displays raw delimited text with search. |
| **JSON / XML / YAML** | `.json .xml .yaml .yml` (web also `.rss .atom .ipynb .mml`) | `application/json`, `application/xml`, `text/xml` | Ext + MIME + UTF-8/16 | `TextViewer` (L2) | `TextDocumentEngine` raw monospace + search (L2) | Yes | No | Active | Valid JSON pretty-printed safely on web; Android displays monospace source with line search. |
| **HTML / XHTML** | `.html .htm .xhtml` | `text/html`, `application/xhtml+xml` | Ext + MIME | Sandboxed `<iframe>` (L1) | Unsupported (L0) | Yes | No | Web Active | Scripts, forms, same-origin, and network blocked via `sandbox=""` + CSP on web. |
| **Common Images** | `.jpg .jpeg .png .webp .gif .bmp` (web also `.avif .ico`) | `image/*` | Magic bytes (JPEG/PNG/WEBP/GIF/BMP) + MIME + ext | `ImageViewer` (L2) | `ImageDocumentEngine` + Coil 3.3.0 (L1) | Yes | No | Active | Zoom, pan, rotate, fit. Multi-page TIFF and HEIC remain Level 0. |
| **SVG** | `.svg` | `image/svg+xml` | Ext + MIME | Isolated `<img>` (L1) | Unsupported (L0) | Yes | No | Web Active | Never inline-injected; scripts cannot execute. |
| **ZIP / CBZ** | `.zip .cbz` | `application/zip` | Magic `PK\x03\x04` + ext | `JSZip` entry browser (L1) | `archive_zip` Level 0 (`ARCHIVE_BOUNDARY`) | Yes | No | Web Active | Read-only entry listing on web (traversal-sanitized, 1,000 entry cap); Android archive viewer planned Phase 9. |
| **Microsoft Word** | `.docx .doc .docm .dotx .dot .rtf` | OOXML / `msword` / `rtf` | OOXML ZIP / OLE2 + ext | Unsupported (L0) | `OfficeEngineBoundary` (L0) | No | No | Planned (Ph 6) | Requires verified Office engine (Collabora/LibreOfficeKit MPL-2.0 vs ONLYOFFICE). |
| **Microsoft Excel** | `.xlsx .xls .xlsm .xlsb .xltx .xlt` | OOXML / `ms-excel` | OOXML ZIP / OLE2 + ext | Unsupported (L0) | `OfficeEngineBoundary` (L0) | No | No | Planned (Ph 6) | Formula/layout fidelity requires Phase 6 engine. |
| **Microsoft PowerPoint** | `.pptx .ppt .pptm .pps .ppsx` | OOXML / `ms-powerpoint` | OOXML ZIP / OLE2 + ext | Unsupported (L0) | `OfficeEngineBoundary` (L0) | No | No | Planned (Ph 6) | Slide rendering requires Phase 6 engine. |
| **OpenDocument** | `.odt .ods .odp .odg .odf` | OASIS ODF MIMEs | ZIP + ext/MIME | Unsupported (L0) | `OfficeEngineBoundary` (L0) | No | No | Planned (Ph 7) | Deferred to Phase 7. |
| **EPUB** | `.epub` | `application/epub+zip` | ZIP + ext/MIME | Unsupported (L0) | `EBOOK_BOUNDARY` (L0) | No | No | Planned (Ph 8) | Readium Kotlin Toolkit planned; DRM is never bypassed. |
| **Other eBooks** | `.mobi .azw .azw3 .fb2 .chm` etc. | Various | Ext | Unsupported (L0) | Unsupported (L0) | No | No | Planned | Kindle DRM intentionally unsupported. |
| **TIFF / HEIC / JP2** | `.tif .tiff .heic .heif .jp2` | `image/tiff`, `image/heic` | Ext | Unsupported (L0) | Unsupported (L0) | No | No | Planned | Deferred codec verification. |
| **RAR / 7Z / TAR / GZ** | `.rar .7z .tar .gz .bz2 .xz .cbr` | Archive MIMEs | Ext/MIME | Unsupported (L0) | `archive_zip` (L0) | No | No | Planned (Ph 9) | Android archive browser deferred to Phase 9. |
| **Email & Calendar** | `.eml .emlx .msg .mbox .pst .ost .vcf .ics` | `message/rfc822`, `text/vcard` | Ext + MIME | Unsupported (L0) | Unsupported (L0) | No | No | Planned | MBOX/PST require streaming indexers. |
| **Apple / Legacy / Publishing** | `.pages .numbers .key .wps .wpd .hwp .pub .indd` | Various | Ext | Unsupported (L0) | Unsupported (L0) | No | No | Planned | No verified lightweight open-source offline Android renderer. |
