# ONEVIEW — PDF Rendering Root Cause Report (P0 Investigation)

- **Project:** ONEVIEW Android (`com.oneview.app`, `minSdk 26`, `compileSdk 36`, `targetSdk 36`, `versionCode = 3`, `versionName = "0.3.0"`)
- **Repository:** `https://github.com/angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Investigation Date:** 2026-12-30
- **Prior Reported Defect:** User installed ONEVIEW and hit a rendering failure when attempting to open a PDF. The exact original exception stack trace and affected PDF file are **unavailable**.

---

## 1. Execution Path Diagram (Source-Verified)

```text
Entry Points
  ├─ In-app SAF Picker (OneViewNavHost.kt: OpenDocument(), takePersistableReadPermissionIfGranted)
  ├─ External Intent (MainActivity.kt: ACTION_VIEW / ACTION_SEND / ACTION_SEND_MULTIPLE + ClipData fallback)
  └─ Recent / Saved Documents (Room DB RecentDocumentEntity -> activeViewerUriString)
            │
            ▼
  OneViewNavHost.kt -> ViewerScreen(uri)
            │
            ▼
  LaunchedEffect(uri, passwordAttemptNonce)
            │   (clears loadState, pdfBitmap, pdfRenderError, pdfRenderErrorMessage, offsetX/offsetY)
            ▼
  DocumentRouter.routeAndOpen(uri, password)  [Dispatchers.IO]
            │
            ├─ FileDetector.inspect(uri)
            │     ├─ ContentResolver.getType(uri) (lowercased)
            │     ├─ ContentResolver.query(DISPLAY_NAME, SIZE)
            │     ├─ FilenameHelper.sanitizeDisplayName / extractExtension
            │     ├─ FileDetector.readHeaderBytes(uri, maxBytes = 256)
            │     └─ SignatureSniffer.sniff() -> %PDF- -> EngineId.PDF_RENDERER
            ├─ Size == 0L guard -> DocumentError.EmptyDocument
            └─ PdfDocumentEngine.open(uri, metadata, password)  [Dispatchers.IO]
                  ├─ contentResolver.openFileDescriptor(uri, "r")
                  ├─ Seekability check: Os.lseek(fd, 0L, OsConstants.SEEK_CUR) >= 0L
                  ├─ If seekable -> PdfRenderer(pfd) [or LoadParams(password) on API >= 35]
                  │     └─ If IO/seek/format exception (not SecurityException/CancellationException)
                  │        -> close directPfd & fall back to temp cache copy
                  ├─ If null or non-seekable (ESPIPE pipe/socket)
                  │     -> UriDocumentAccess.copyToTempFile(cacheDir/viewer_tmp, ".pdf", maxBytes = 100 MB)
                  │     -> 0-byte copy returns DocumentError.EmptyDocument
                  │     -> ParcelFileDescriptor.open(copied, MODE_READ_ONLY) -> PdfRenderer(filePfd)
                  ├─ pageCount <= 0 guard -> DocumentError.CorruptedDocument
                  └─ Returns PdfDocumentSession (3-page LruCache, ReentrantLock, Mutex, closed flag)
            │
            ▼
  ViewerScreen.kt: LaunchedEffect(activeSession, currentPage, renderRetryNonce)
            │
            ├─ pdfSession.renderPage(currentPage, targetWidthPx = 1440)  [Dispatchers.IO]
            │     ├─ Validates page.width > 0 && page.height > 0
            │     ├─ PdfRenderMath.calculateRenderDimensions() (clamped to <= 2560px)
            │     ├─ Allocates ARGB_8888 Bitmap, erases WHITE, calls page.render(..., FOR_DISPLAY)
            │     ├─ OOM recovery loop: evicts cache & retries 960 -> 640 -> 480 px
            │     └─ Rethrows CancellationException cleanly; returns ClosedPdfSessionException if closed
            ├─ Stale completion guard: if (activeSession !== pdfSession) return@LaunchedEffect
            └─ Renders Image(bitmap.asImageBitmap()) with ContentScale.Fit, double-tap zoom, pinch/pan
```

---

## 2. Current PDF Library & SDK Configuration

- **Rendering Engine:** Android framework `android.graphics.pdf.PdfRenderer` (no third-party PDF binary bundled; keeps APK compact and offline-first).
- **Password-Protected PDFs:** `android.graphics.pdf.LoadParams` guarded by `Build.VERSION.SDK_INT >= 35` (Android 15+). On API 26–34, `SecurityException` maps to an explicit OS-requirement `DocumentError.PasswordRequired` message with `"Open with another app"` handoff.
- **Native Search / Text Selection:** Not exposed by `PdfRenderer`; `supportsSearch = false` honestly reported in UI and `FormatRegistry`.
- **SDK Targets:** `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`.
- **Manifest Permissions:** **0** `<uses-permission>` entries in `main`/`release` `AndroidManifest.xml`.

---

## 3. Previously Reported QA Fix Assessment (`QA-007`)

- **Commit:** `2e0d3e6b13` (Run `#52774322552`)
- **What `QA-007` Fixed:** Added `ReentrantLock` around `PdfRenderer` render/close and uniform `OutOfMemoryError` → `FileTooLarge` mapping.
- **Did `QA-007` Fix the User's PDF Rendering Failure?** **NOT PROVEN / INSUFFICIENT.** The audit did **not** run on an Android runtime/emulator and missed non-seekable `ParcelFileDescriptor` (`ESPIPE`) handling, swallowed `CancellationException` errors, and stale-session races.

---

## 4. Confirmed Source-Level PDF Defects Discovered in This Investigation

| ID | Severity | Defect & Exact Mechanism | Evidence Location | Status |
| :--- | :--- | :--- | :--- | :--- |
| **PDF-001** | **P0** | Non-seekable `ParcelFileDescriptor` returned non-null by Android providers (Downloads, WhatsApp, Gmail, Drive, pipes) threw `ESPIPE` / `IOException` / `IllegalArgumentException` inside `PdfRenderer(pfd)` and falsely reported `"Corrupted document"`. Previously only `openFileDescriptor() == null` fell back to temp copy. | `PdfDocumentEngine.kt` (`open()`) | **Fixed** (`a2478ceb96`) |
| **PDF-002** | **P0** | `PdfDocumentSession.renderPage()` wrapped `runCatching { ... }` around native rendering, swallowing `CancellationException` and `"PDF session closed"` into `Result.failure`, which `ViewerScreen` displayed as a false `"Page render failed"` error during normal navigation/teardown. | `PdfDocumentEngine.kt`, `ViewerScreen.kt` | **Fixed** (`a2478ceb96`) |
| **PDF-003** | **P1** | Switching PDF URIs or retrying password unlock did not immediately clear `pdfBitmap`, `pdfRenderError`, `pdfRenderErrorMessage`, or pan offsets, and did not discard stale async `renderPage` completions via `activeSession !== pdfSession`. | `ViewerScreen.kt` | **Fixed** (`a2478ceb96`) |
| **PDF-004** | **P1** | Missing explicit `page.width <= 0 || page.height <= 0` validation, `2800px` max height risked GPU texture caps on some devices, and no progressive `OutOfMemoryError` resolution step-down retry (`960 → 640 → 480 px`). | `PdfRenderMath.kt`, `PdfDocumentEngine.kt` | **Fixed** (`a2478ceb96`) |
| **PDF-005** | **P1** | Missing `EmptyDocument` check when temp copy yielded `0` bytes, and no non-sensitive `ONEVIEW_PDF` diagnostic logs (sizes, dimensions, timings). | `PdfDocumentEngine.kt` | **Fixed** (`a2478ceb96`) |
| **PDF-006** | **P2** | `ViewerScreen` hid the exception class/reason behind a generic `"Page render failed"` message instead of a sanitized actionable message. | `ViewerScreen.kt` | **Fixed** (`a2478ceb96`) |

---

## 5. Additional Third-Party Provider Risk (Not Yet Triggered in Tests)

- **One-Shot Non-Seekable Streams:** `FileDetector.readHeaderBytes()` calls `contentResolver.openInputStream(uri)` to sniff up to 256 bytes and closes it; then `PdfDocumentEngine.open()` opens the URI a second time. Most Android providers (including `MediaStore`, `DocumentsProvider`, and our `TestDocumentProvider`) allow multiple opens, **but** rare single-use pipe providers from third-party messaging/email apps can return EOF on the second open.
- **Recommended Follow-Up:** Add optional single-pass temp-stream capture in `DocumentRouter` if a provider reports non-seekable/unknown size and `openInputStream` fails on a second read.

---

## 6. Relationship to the User's Original Failure

Because neither the user's exact PDF file nor the original logcat exception was provided, **we cannot claim the exact original exception was reproduced**. However, **PDF-001** (non-seekable `ESPIPE` descriptors from Downloads/WhatsApp/Gmail/Drive) and **PDF-002** (swallowed `CancellationException` causing false `"Page render failed"`) are two of the most common real-world causes of PDF rendering failures in Android `PdfRenderer` apps.

- **Pending CI Runtime Evidence:** Monitoring GitHub Actions Runs `#52780937771` (`ONEVIEW Android Build`) and `#52780937743` (`ONEVIEW Android Runtime & Release Validation`, commit `a2478ceb96`). This section will be updated with exact executed results once both runs complete.
