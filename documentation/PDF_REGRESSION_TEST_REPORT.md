# ONEVIEW — PDF Regression Test Report

- **Commit:** `a2478ceb96`
- **Total JVM Test Suite:** **11 test classes, 79 `@Test` methods** (`67` baseline + **`12` new PDF tests**) across **33 document fixtures**.
- **Android Instrumented Test Suite:** `OneViewRuntimeTest.kt` + `TestDocumentProvider.kt` (isolated in `src/androidTest/` — never merged into main/release APK).

---

## 1. JVM Unit Tests (`PdfRenderMathTest.kt` — 12 New `@Test` Methods)
| Test Method | Covers |
| :--- | :--- |
| `pdfHeaderValidationMatchesStandardMagicBytes` | `%PDF-1.4`, `1.7`, `2.0`, short/ZIP/empty rejection |
| `pageIndexClampHandlesEmptyAndOutOfBounds` | `0`-page, negative, in-bounds, and overflow page indices |
| `standardPortraitPagePreservesAspectRatio` | US Letter (`612×792 pt`) proportional scaling at `1440 px` |
| `landscapePageDoesNotStretchOrExceedCap` | Landscape (`792×612 pt`) aspect ratio preservation |
| `extremelyTallPageCapsHeightWithinGpuLimit` | Extreme tall page clamped within `2560 px` GPU limit |
| `zeroDimensionPageIsRejectedCleanly` | `0×792` rejected with `IllegalArgumentException` |
| `negativeDimensionPageIsRejectedCleanly` | `612×-10` rejected with `IllegalArgumentException` |
| `targetWidthIsClampedToSafeRange` | Clamping to `MIN_TARGET_WIDTH_PX (320)` / `MAX_TARGET_WIDTH_PX (1800)` |
| `oomFallbackResolutionStepsDownMonotonically` | `1440 → 960 → 640 → 480 → null` |
| `seekableFallbackDetectsNonSeekableAndIoErrors` | `IllegalArgumentException`, `IOException(ESPIPE)`, pipe msg vs `SecurityException` |
| `securityExceptionMapsPasswordErrorsByApiLevel` | API < 35 honest OS message vs API >= 35 missing/wrong password |
| `fileNotFoundOomAndCacheLimitMapToHonestErrors` | `FileNotFound`, `OOM`, 100 MB temp cache limit, corrupt error mapping |

## 2. Instrumented Emulator PDF Tests (`OneViewRuntimeTest.kt` + `TestDocumentProvider.kt`)
- **Non-seekable pipe streaming (`nonseekable_pipe.pdf`, `PDF-001`):** Serves a real Linux pipe via `ParcelFileDescriptor.createPipe()` with `SIZE = null` to reproduce Downloads/WhatsApp/Gmail/Drive `ESPIPE` behavior.
- **Pixel non-blank verification (`assertHasVisibleContent`):** Samples a 24×24 grid across the center of each captured PDF screenshot and asserts `>= 4` distinct colors so blank white/black screens fail CI.
- **Multi-page, landscape, mixed-size corpus:** `pdf_10pages.pdf`, `pdf_landscape.pdf`, `pdf_mixed_sizes.pdf`.
- **Negative error tests:** `corrupt.pdf`, `truncated.pdf`, `empty.pdf`, `inaccessible.pdf` (simulated revoked URI permission).
- **Magic-byte sniffing tests:** `no_extension_pdf` (`application/octet-stream`) and `wrong_mime_pdf.bin` (`text/plain`).
- **Interactive gestures & rotation:** Page 1 → 2 navigation, double-tap zoom, fit-page reset, bookmark toggle, immersive controls, landscape rotation state retention.
- **Lifecycle stability:** 8 consecutive open/close PDF stress cycles.
- **External intents:** `ACTION_VIEW` chooser visibility, `ACTION_SEND`, and `ACTION_SEND_MULTIPLE`.

## 3. Execution Status
- **GitHub Actions Run `#52780937771` (`ONEVIEW Android Build`):** *In progress — pending completion.*
- **GitHub Actions Run `#52780937743` (`ONEVIEW Android Runtime & Release Validation`):** *In progress — pending completion.*
