# ONEVIEW — PDF Regression Test Report

- **Commit:** `dfbc26a834` (`main`, `angel1237ik-hash/ONEVIEW-Android`)
- **JVM Unit Test Suite (CI Run [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134)):** **11 test classes, 79 `@Test` methods** (`67` baseline + **`12` new PDF tests**) across **33 document fixtures** — **ALL PASSED**.
- **Android Instrumented Suite (CI Run [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162)):** `OneViewRuntimeTest.kt` + `TestDocumentProvider.java` (strictly isolated in `src/androidTest/`) — **6/6 suites PASSED** on Pixel 6 API 34 emulator (`115.496s`, **`17` PDF opens, `21` page renders, `0` crashes/ANRs**).

---

## 1. JVM Unit Tests (`PdfRenderMathTest.kt` — 12 `@Test` Methods)
| Test Method | Covers | Result (`#52792307134`) |
| :--- | :--- | :--- |
| `pdfHeaderValidationMatchesStandardMagicBytes` | `%PDF-1.4`, `1.7`, `2.0`, short/ZIP/empty rejection | **PASSED** |
| `pageIndexClampHandlesEmptyAndOutOfBounds` | `0`-page, negative, in-bounds, and overflow page indices | **PASSED** |
| `standardPortraitPagePreservesAspectRatio` | US Letter (`612×792 pt`) proportional scaling at `1440 px` | **PASSED** |
| `landscapePageDoesNotStretchOrExceedCap` | Landscape (`792×612 pt`) aspect ratio preservation | **PASSED** |
| `extremelyTallPageCapsHeightWithinGpuLimit` | Extreme tall page clamped within `2560 px` GPU limit | **PASSED** |
| `zeroDimensionPageIsRejectedCleanly` | `0×792` rejected cleanly with `IllegalArgumentException` | **PASSED** |
| `negativeDimensionPageIsRejectedCleanly` | `612×-10` rejected cleanly with `IllegalArgumentException` | **PASSED** |
| `targetWidthIsClampedToSafeRange` | Clamping to `MIN_TARGET_WIDTH_PX (320)` / `MAX_TARGET_WIDTH_PX (1800)` | **PASSED** |
| `oomFallbackResolutionStepsDownMonotonically` | `1440 → 960 → 640 → 480 → null` | **PASSED** |
| `seekableFallbackDetectsNonSeekableAndIoErrors` | `IllegalArgumentException`, `IOException(ESPIPE)`, pipe messages vs `SecurityException` | **PASSED** |
| `securityExceptionMapsPasswordErrorsByApiLevel` | API < 35 honest OS message vs API >= 35 missing/wrong password | **PASSED** |
| `fileNotFoundOomAndCacheLimitMapToHonestErrors` | `FileNotFound`, `OOM`, 100 MB temp cache limit, corrupt error mapping | **PASSED** |

---

## 2. Instrumented Emulator PDF Tests (`OneViewRuntimeTest.kt` + `TestDocumentProvider.java`)
`TestDocumentProvider.java` is written in pure Java (zero Kotlin stdlib references) because Android hosts `androidTest` `<provider>` instances inside `com.oneview.app.test`, which does not bundle `kotlin-stdlib` from the target APK.

| Instrumented Method / Scenario | Covers | Result (`#52792307162`) |
| :--- | :--- | :--- |
| `t02_pdfSeekableAndNonSeekablePipeRenderingVerification` (`11.588s`) | Seekable 2-page PDF (`openMs=77`), page navigation (`1 / 2 → 2 / 2`), double-tap zoom, fit-page, bookmark, immersive hide/show controls, real landscape rotation retention, AND non-seekable pipe PDF (`ESPIPE`, `nonseekable_pipe.pdf`, `viaTemp=true`, `openMs=23`, `renderMs=15`) + non-blank pixel assertion | **PASSED** |
| `t03_pdfCorpusAndRepeatedLifecycleStability` (`19.644s`) | 10-page PDF, native landscape PDF (`842×595`), mixed-sizes 3-page PDF, `corrupt.pdf`, `truncated.pdf`, `empty.pdf`, and 8 consecutive PDF open/close cycles verifying Room reading-position restoration (`Page 2`) + non-blank rendered bitmap nodes | **PASSED** |
| `t05_errorStatesWrongMimeExtensionlessAndExternalIntents` (`22.141s`) | Extension-less `%PDF-` (`no_extension_pdf`), wrong-MIME PDF (`wrong_mime_pdf.bin`), `inaccessible.pdf` permission-denied simulation, `PackageManager.queryIntentActivities` chooser check, `ACTION_SEND`, `ACTION_SEND_MULTIPLE` | **PASSED** |
