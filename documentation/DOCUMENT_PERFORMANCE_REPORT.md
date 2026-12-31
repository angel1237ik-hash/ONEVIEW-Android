# ONEVIEW Android — Document Performance Report

**Date:** 2026-12-31  
**Note:** No runtime benchmarks were measured in this container. This document specifies the **bounded memory caps, caching strategy, and lazy rendering design** implemented across the updated viewers.

## Memory & Caching Bounds

| Component | Bound / Policy | Rationale |
|---|---|---|
| PDF page bitmap cache (`pageCache`) | `LruCache<String, Bitmap>(6)` (raised from `3`) | Keeps adjacent pages warm during continuous vertical `LazyColumn` scrolling without holding the whole PDF in heap |
| PDF thumbnail cache (`thumbCache`) | `LruCache<Int, Bitmap>(16)` at `120–360px` width | Fast reopening of `PdfThumbnailDialog` with tiny bitmap footprint |
| PDF page dimension cache (`pageSizeCache`) | `HashMap<Int, Pair<Int, Int>>` | Avoids reopening native `PdfRenderer.Page` repeatedly for aspect-ratio layout |
| PDF teardown | Both `pageCache` & `thumbCache` evicted in `close()`, guarded by `ReentrantLock` | Prevents native crashes and leaked bitmaps on rapid document switches |
| PDF OOM recovery | Step-down retry width loop + `evictAll()` | Gracefully degrades resolution instead of crashing on low-memory devices |
| JSON / XML tree flatten | `maxRows = 4_000`, `collect*ExpandablePaths` `maxDepth = 8–10`, `maxPaths = 1_500` | Prevents giant documents from locking the main thread or `LazyColumn` |
| Text / JSON / XML stream decode | `512,000` characters (`TextStreamDecoder`) | Caps peak memory for huge logs/dumps |
| HTML / Markdown / RTF / SVG decode | `1,000,000` characters (`RichWebDocumentEngine`) | Keeps WebView DOM responsive offline |
| Spreadsheets (`parseXlsx`, `parseOds`, `parseCsvTable`) | `2,000` rows × `64` columns | Smooth `LazyColumn` + horizontal scroll on mobile |
| Archives (`SafeZipReader`) | `2,000` entries; `6 MB` max image preview; `512 KB` max text preview | Guards against zip bombs and heap spikes |
| CBZ Comic Reader bitmaps | `decodeSampledBitmap(..., maxDimPx = 1800)` power-of-2 `inSampleSize` | Prevents OOM decoding high-DPI scanned comic pages |
| Office inline embedded images | `MAX_INLINE_IMAGE_BYTES = 2 MB` | Avoids bloated base64 HTML strings in WebView |
| Sandboxed WebView | `LOAD_NO_CACHE`, JS off, destroyed on `DisposableEffect.onDispose` | Eliminates WebView heap retention across screen exits |

## Performance Follow-Ups to Measure on Emulator

- Continuous vertical scroll frame time (jank % / 95th percentile) on a 50+ page mixed-orientation PDF.
- `SpreadsheetViewer` horizontal scroll smoothness on 64-column XLSX fixtures.
- `JsonTreeViewer` "Expand all" latency on a 500 KB nested JSON file.
- `CbzComicReader` swipe latency with 4K PNG pages inside a CBZ archive.
