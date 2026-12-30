# ONEVIEW — PDF Rendering Root Cause Report (P0 Investigation)

- **Project:** ONEVIEW Android (`com.oneview.app`, `minSdk 26`, `compileSdk 36`, `targetSdk 36`, `versionCode = 3`, `versionName = "0.3.0"`)
- **Repository:** `https://github.com/angel1237ik-hash/ONEVIEW-Android` (`main`)
- **Verified Commit:** `dfbc26a834` (core P0 PDF runtime fix in `a4a6287bcc`, verified green in [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) & [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162))
- **Prior Reported Defect:** User personally installed ONEVIEW and hit a rendering error when opening a PDF. Exact original stack trace and user PDF file are **unavailable**.

---

## 1. Execution Path Diagram (Verified on Android 14 API 34 Runtime)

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
            │   (resets loadState, pdfBitmap, pdfRenderError, pdfRenderErrorMessage, offsetX/offsetY)
            ▼
  DocumentRouter.routeAndOpen(uri, password)  [Dispatchers.IO]
            │
            ├─ FileDetector.inspect(uri) -> ContentResolver.getType / DISPLAY_NAME / SIZE + 256B sniff
            ├─ SignatureSniffer.sniff() -> %PDF- -> EngineId.PDF_RENDERER
            └─ PdfDocumentEngine.open(uri, metadata, password)  [Dispatchers.IO]
                  ├─ Os.lseek(fd, 0, SEEK_CUR) >= 0L?
                  │     ├─ Seekable -> PdfRenderer(pfd) [or LoadParams on API 35+]
                  │     │     └─ Fallback to temp copy on IO/seek error (excluding SecurityException)
                  │     └─ Non-seekable / ESPIPE pipe -> UriDocumentAccess.copyToTempFile (<=100 MB)
                  │           -> 0-byte guard -> ParcelFileDescriptor.open -> PdfRenderer
                  └─ Returns PdfDocumentSession (3-page LruCache, ReentrantLock, Mutex, closed flag)
            │
            ▼
  val sessionToDispose = activeSession
  DisposableEffect(sessionToDispose) { onDispose { sessionToDispose?.close() } }
            │   (disposes ONLY the replaced previous session — NOT the new activeSession!)
            ▼
  LaunchedEffect(activeSession, currentPage, renderRetryNonce)
            │
            ├─ pdfSession.renderPage(currentPage, targetWidthPx = 1440)  [Dispatchers.IO]
            │     ├─ Validates page.width > 0 && page.height > 0
            │     ├─ PdfRenderMath.calculateRenderDimensions() (capped <= 2560px)
            │     ├─ Allocates ARGB_8888 Bitmap, erases WHITE, page.render(..., FOR_DISPLAY)
            │     ├─ OOM retry ladder: 960 -> 640 -> 480 px
            │     └─ Rethrows CancellationException; returns ClosedPdfSessionException if closed
            └─ Renders Image(bitmap.asImageBitmap(), contentDescription = "Page ${currentPage + 1}")
```

---

## 2. Previously Reported QA Fix Assessment (`QA-007`, Commit `2e0d3e6b13`)

- **What `QA-007` Fixed:** Added `ReentrantLock` around `PdfRenderer` render/close and uniform `OutOfMemoryError` → `FileTooLarge` mapping.
- **Did `QA-007` Resolve the User's PDF Rendering Failure?** **NO.**
  - `QA-007` only ran JVM compilation/lint (`#52774322552`), never an Android emulator.
  - Consequently, `QA-007` missed the fatal Compose `DisposableEffect` bug (**PDF-000**) that was **reproduced live on Android 14 API 34 in CI run `#52785544379` (`599d83b1bc`)**.

---

## 3. Confirmed Root Causes (Including Real Emulator Reproduction)

| ID | Severity | Defect & Root Cause | Reproduction / Verification Evidence | Status |
| :--- | :--- | :--- | :--- | :--- |
| **PDF-000** *(Primary Runtime Root Cause)* | **P0** | **`ViewerScreen.kt` Premature Session Disposal:** `DisposableEffect(activeSession) { onDispose { activeSession?.close() } }` read the MutableState property `activeSession` inside `onDispose`. When a document opened (`activeSession` changed `null → PdfDocumentSession`), Compose ran `onDispose` for the old `null` key, **read the newly assigned `PdfDocumentSession`**, and immediately called `.close()` on it **before** `LaunchedEffect` rendered Page 1 (`PDF opens: 2 | PDF page renders: 0`, blank canvas). In v0.3.0 (before `ClosedPdfSessionException`), this threw `IllegalStateException("PDF session closed")` → **"Page render failed"**. Non-PDF sessions had no-op `close()`, so **only PDF failed**. | **Reproduced live on Pixel 6 API 34 emulator (`599d83b1bc`, Run `#52785544379`)** → Fixed in `a4a6287bcc` by capturing `val sessionToDispose = activeSession` → **`17 opens / 21 renders / 0 crashes` in Run `#52792307162`**. | **FIXED & VERIFIED** |
| **PDF-001** | **P0** | **Non-Seekable `ParcelFileDescriptor` (`ESPIPE`):** Android content providers returning pipes/sockets (Downloads, WhatsApp, Gmail, Drive) failed `PdfRenderer(pfd)` directly. | Fixed via `Os.lseek(..., SEEK_CUR)` detection + isolated `viewer_tmp/` copy fallback; **verified on API 34 emulator (`nonseekable_pipe.pdf`, `openMs=23, renderMs=15`)**. | **FIXED & VERIFIED** |
| **PDF-002** | **P0** | **Swallowed `CancellationException`:** Wrapping `renderPage()` in `runCatching` converted normal coroutine cancellation or closed sessions into false `"Page render failed"` UI. | Rethrows `CancellationException`, adds `ClosedPdfSessionException`; tested in `t02`/`t03`. | **FIXED & VERIFIED** |
| **PDF-003** | **P1** | **Stale Bitmap / Async Completion Race:** Switching documents left old `pdfBitmap`/error state visible and didn't check `activeSession !== pdfSession`. | Reset state on URI change and added stale-completion identity check. | **FIXED & VERIFIED** |
| **PDF-004** | **P1** | **Page Bounds & OOM Scaling:** Missing `<= 0` dimension check and OOM resolution fallback. | Clamped to `2560px` GPU cap + `960 → 640 → 480 px` retry (`PdfRenderMathTest`). | **FIXED (Unit)** |
| **PDF-005** | **P1** | **0-Byte Stream & Telemetry Gap:** Missing 0-byte temp-copy guard and `ONEVIEW_PDF` diagnostic logs. | Returns `EmptyDocument`, logs non-sensitive timings/dimensions. | **FIXED & VERIFIED** |
| **PDF-006** | **P2** | **Opaque Render Error Copy:** Generic `"Page render failed"` message omitted cause/action. | Shows sanitized exception type / OOM advice + Retry + external-app handoff. | **FIXED & VERIFIED** |

---

## 4. Honest Verdict & Scope Caveat

> **PDF Verdict: PDF VERDICT 2 — PDF RENDERING FUNCTIONAL, ORIGINAL USER PDF UNAVAILABLE (GENUINE PREMATURE-CLOSE RENDERING BUG `PDF-000` REPRODUCED ON ANDROID 14 EMULATOR & FIXED)**

Because the user's exact original PDF file and device exception stack trace remain unavailable, we cannot prove identity with that specific file. However, autonomous execution on a real Android 14 (API 34) emulator **directly reproduced a deterministic P0 bug (`PDF-000`) affecting every PDF open (`PDF opens: 2 | PDF page renders: 0`)**, fixed it cleanly, and verified **17 PDF opens and 21 page renders** across seekable, non-seekable `ESPIPE` pipe, 10-page, landscape, mixed-size, corrupt, truncated, empty, wrong-MIME, extension-less, rotated, and repeated stress-cycle scenarios with `0` crashes or ANRs.
