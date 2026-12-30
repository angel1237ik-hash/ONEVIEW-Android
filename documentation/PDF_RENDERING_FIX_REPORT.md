# ONEVIEW — PDF Rendering Fix Report

- **Latest Verified Commit:** `dfbc26a834` (`main`, `angel1237ik-hash/ONEVIEW-Android`, core fix `a4a6287bcc`)
- **App Version:** `0.3.0` (`versionCode = 3`)
- **Verified Green CI Runs:**
  - Build, Unit Test & Lint: [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) (`success`, `2m 25s`)
  - Headless Android 14 Emulator & Release Validation: [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162) (`success`, `4m 42s`, `6/6` instrumented suites green, **`17` PDF opens, `21` PDF page renders, `0` crashes/ANRs**)

---

## Summary of Implemented Fixes

### 1. `/android/app/src/main/kotlin/com/oneview/app/features/viewer/ViewerScreen.kt` *(P0 Fix `PDF-000`, `PDF-002`, `PDF-003`, `PDF-006`)*
- **Eliminated Premature Session Disposal (`PDF-000`, Commit `a4a6287bcc`):**
  Captured `val sessionToDispose = activeSession` into a local `val` before `DisposableEffect(sessionToDispose) { onDispose { sessionToDispose?.close() } }`.
  Previously, `DisposableEffect(activeSession) { onDispose { activeSession?.close() } }` captured the MutableState getter for `activeSession`, causing the `null → PdfDocumentSession` transition to read and **immediately `.close()` the newly opened PDF session** before `LaunchedEffect` rendered Page 1.
- **Immediate Per-URI State Reset (`PDF-003`):** Resets `pdfBitmap`, `pdfRenderError`, `pdfRenderErrorMessage`, `offsetX`, and `offsetY` when `uri` or `passwordAttemptNonce` changes.
- **Stale Completion Guard (`PDF-003`):** Discards async `renderPage` completions if `activeSession !== pdfSession`.
- **Clean Cancellation & Teardown Handling (`PDF-002`):** Ignores `CancellationException` and `ClosedPdfSessionException` instead of triggering `"Page render failed"`.
- **Actionable Error Copy (`PDF-006`):** Displays clear OOM recovery guidance or sanitized exception type with **Retry** and **Open with another app** actions.

### 2. `/android/app/src/main/kotlin/com/oneview/app/engines/pdf/PdfDocumentEngine.kt` *(`PDF-001`, `PDF-002`, `PDF-004`, `PDF-005`)*
- **Non-Seekable FD Auto-Detection (`PDF-001`):** Probes `Os.lseek(fd, 0L, OsConstants.SEEK_CUR) >= 0L`; if negative or throwing (`ESPIPE` pipes/sockets from Downloads, WhatsApp, Gmail, Drive), closes the pipe FD and copies the stream to an isolated `cacheDir/viewer_tmp/` temp file (100 MB cap).
- **Direct Open Fallback:** Falls back automatically to temp copy if `PdfRenderer(pfd)` throws a seek/IO/format error (excluding `SecurityException` and `CancellationException`).
- **0-Byte Copy Protection (`PDF-005`):** Returns `DocumentError.EmptyDocument(diagnostic = "temp_copy_zero_bytes")` if copied bytes == `0`.
- **OOM Recovery & Page Bounds (`PDF-004`):** Validates `page.width > 0 && page.height > 0`, caps bitmap size at `2560 px`, evicts the 3-page LRU cache on `OutOfMemoryError`, and retries at `960 → 640 → 480 px`.
- **Thread-Safe Native Teardown & Non-Sensitive Diagnostics (`PDF-005`):** Guards `PdfRenderer` render/close with `ReentrantLock` + daemon close fallback, and logs `ONEVIEW_PDF` byte sizes, point/pixel dimensions, closed/cancelled warnings, and timings (never document contents).
- **Zero-Permission Hygiene:** Uses purely Android framework APIs; no new dependencies or permissions added.

### 3. `/android/app/src/main/kotlin/com/oneview/app/engines/pdf/PdfRenderMath.kt` *(New)*
- Decouples header validation, page index clamping, GPU-bounded render dimension calculation (`2560 px` max), OOM step-down ladder, seekability error detection, and OS-level `SecurityException` error classification for fast JVM unit testing (`12` dedicated tests in `PdfRenderMathTest.kt`).
