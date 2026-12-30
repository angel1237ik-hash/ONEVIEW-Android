# ONEVIEW — PDF Rendering Fix Report

- **Commit:** `a2478ceb96` (`main`, `angel1237ik-hash/ONEVIEW-Android`)
- **App Version:** `0.3.0` (`versionCode = 3`)
- **CI Verification:** Runs `#52780937771` (`ONEVIEW Android Build`) and `#52780937743` (`ONEVIEW Android Runtime & Release Validation`) — *results pending completion*.

---

## Summary of Implemented Fixes

### 1. `/android/app/src/main/kotlin/com/oneview/app/engines/pdf/PdfRenderMath.kt` *(New)*
Pure JVM-testable PDF helpers decoupled from Android framework APIs:
- `isPdfHeader(bytes)`: verifies `%PDF-` magic header.
- `clampPageIndex(pageIndex, pageCount)`: prevents negative or out-of-bounds page loads.
- `calculateRenderDimensions(pageWidthPt, pageHeightPt, targetWidthPx, maxDimensionPx)`: preserves aspect ratio, rejects `<= 0` dimensions cleanly, clamps target width (`320..1800 px`), and caps maximum bitmap dimension at **`2560 px`** to stay safely within GPU/Canvas texture limits.
- `nextFallbackWidth(currentWidthPx)`: monotonic OOM step-down ladder (`1440 → 960 → 640 → 480 px`).
- `isSeekableFallbackCandidate(error)`: identifies `IllegalArgumentException`, `IOException`, and seek/pipe/format errors (explicitly excluding `SecurityException` password errors).
- `classifyOpenError(error, sdkInt, hasPassword)`: maps `SecurityException` to OS-aware `PasswordRequired` (API < 35) vs `PasswordRequired`/`IncorrectPassword` (API >= 35), `FileNotFoundException` → `FileNotFound`, `OutOfMemoryError`/100 MB cache limit → `FileTooLarge`, and other errors → `CorruptedDocument`.

### 2. `/android/app/src/main/kotlin/com/oneview/app/engines/pdf/PdfDocumentEngine.kt` *(Rewritten)*
- **Non-seekable FD auto-detection (`PDF-001`):** Probes `Os.lseek(fd, 0L, OsConstants.SEEK_CUR) >= 0L`; if negative or throwing (`ESPIPE` pipe/socket from Downloads, WhatsApp, Gmail, Drive, etc.), closes the pipe descriptor and copies the stream to an isolated `cacheDir/viewer_tmp/` temp file (100 MB cap).
- **Direct open fallback:** If `PdfRenderer(pfd)` throws a seek/IO/format error (not `SecurityException` or `CancellationException`), falls back automatically to a temp cache copy.
- **0-byte copy protection (`PDF-005`):** Returns `DocumentError.EmptyDocument(diagnostic = "temp_copy_zero_bytes")` if the copied file is empty.
- **Coroutine cancellation & closed-session safety (`PDF-002`):** Rethrows `CancellationException` directly instead of wrapping it into `Result.failure`, and introduces `ClosedPdfSessionException` for teardown races.
- **OOM recovery & page bounds validation (`PDF-004`):** Rejects `page.width <= 0 || page.height <= 0`, caps dimensions at `2560px`, evicts the 3-page LRU cache on `OutOfMemoryError`, and retries rendering at lower widths (`960 → 640 → 480 px`).
- **Thread-safe native teardown:** Protects `PdfRenderer` rendering and closing with `ReentrantLock` (plus daemon close thread if lock is contended), and intentionally avoids premature `Bitmap.recycle()` on cached bitmaps that Compose may still be drawing.
- **Non-sensitive diagnostic logging (`PDF-005`):** Emits `ONEVIEW_PDF` logs recording fd seekability, byte size, page count, point/pixel dimensions, cache hits, OOM retries, and open/render durations — **never** document text or user file paths.
- **Zero-permission hygiene:** Uses only standard Android framework APIs; **no** new Gradle dependencies and **no** permissions added.

### 3. `/android/app/src/main/kotlin/com/oneview/app/features/viewer/ViewerScreen.kt` *(Edited)*
- **Immediate state reset (`PDF-003`):** Resets `pdfBitmap = null`, `pdfRenderError = false`, `pdfRenderErrorMessage = null`, `offsetX = 0f`, and `offsetY = 0f` in `LaunchedEffect(uri, passwordAttemptNonce)`.
- **Stale completion guard (`PDF-003`):** Discards async `renderPage` completions if `activeSession !== pdfSession`.
- **No false render errors (`PDF-002`):** Ignores `CancellationException` and `ClosedPdfSessionException` instead of triggering `"Page render failed"`.
- **Actionable error copy (`PDF-006`):** Displays sanitized error details (`OutOfMemoryError` guidance or exception class name) with **Retry** and **Open with another app** actions.

### 4. CI Diagnostics (`.github/workflows/android-runtime-validation.yml`)
- Added `Publish runtime build/test failure annotation` (`if: failure()`) to print exact Gradle/Kotlin/JUnit errors into GitHub Actions annotations and `$GITHUB_STEP_SUMMARY`.
