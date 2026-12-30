# ONEVIEW — PDF Compatibility Matrix

- **App Version:** `0.3.0` (`versionCode = 3`)
- **Engine:** Android Framework `android.graphics.pdf.PdfRenderer` (+ `LoadParams` on API 35+)
- **Commit:** `a2478ceb96` (CI verification pending in Runs `#52780937771` & `#52780937743`)

| PDF Scenario | Expected Behavior | API 26–34 | API 35–36 | Verification Status |
| :--- | :--- | :--- | :--- | :--- |
| Standard seekable PDF (portrait) | Opens & renders pages with `ContentScale.Fit`, white backing, LRU cache (3 pages) | Supported | Supported | **Pending API 34 CI emulator run** |
| Non-seekable pipe/stream PDF (`ESPIPE`) | Auto-detects via `Os.lseek`, copies to `viewer_tmp/` (<= 100 MB), renders cleanly | Supported | Supported | **Pending API 34 CI emulator run (`nonseekable_pipe.pdf`)** |
| Multi-page PDF (10 pages) | Loads page 1, navigates pages, tracks position | Supported | Supported | **Pending API 34 CI emulator run (`pdf_10pages.pdf`)** |
| Landscape PDF (`842x595 pt`) | Preserves aspect ratio without stretching or clipping | Supported | Supported | **Pending API 34 CI emulator run (`pdf_landscape.pdf`)** |
| Mixed page sizes PDF | Dynamically rescales each page independently | Supported | Supported | **Pending API 34 CI emulator run (`pdf_mixed_sizes.pdf`)** |
| Extension-less / wrong-MIME PDF | Sniffs `%PDF-` magic bytes and routes to `PDF_RENDERER` | Supported | Supported | **Pending API 34 CI emulator run** |
| Corrupt / truncated / invalid header PDF | Fails honestly with `CorruptedDocument` + `"Open with another app"` | Supported | Supported | **Pending API 34 CI emulator run** |
| Empty (0-byte) PDF | Fails honestly with `EmptyDocument` | Supported | Supported | **Pending API 34 CI emulator run** |
| Password-protected PDF | API <35: honest OS message + external app handoff; API >=35: password prompt + unlock | External handoff only | Native `LoadParams` | **Unit tested only (API 35+ emulator not yet run)** |
| Oversized unseekable stream (>100 MB) | Fails honestly with `FileTooLarge` (no crash/disk fill) | Guarded | Guarded | **Unit tested (`PdfRenderMathTest`)** |
| Tall/extreme aspect page | Caps max dimension at `2560px` to stay within GPU texture limits | Guarded | Guarded | **Unit tested (`PdfRenderMathTest`)** |
| Memory pressure / OOM during render | Evicts LRU cache and retries at `960 → 640 → 480 px` | Guarded | Guarded | **Unit tested (`PdfRenderMathTest`)** |
| Inaccessible / revoked URI | Shows `PermissionDenied` recovery UI without crashing | Supported | Supported | **Pending API 34 CI emulator run (`inaccessible.pdf`)** |
| Text search / text selection / annotations | Not available in framework `PdfRenderer` | Honest `supportsSearch = false` | Honest `supportsSearch = false` | **Known limitation (`KI-021`)** |
| Real WhatsApp / Gmail / Telegram handoff | Uses `ACTION_VIEW`/`ACTION_SEND`/`ACTION_SEND_MULTIPLE` + temp permission | Simulated in CI only | Not tested | **Requires physical device** |

> **Strict Honesty Note:** No scenario is marked **PASSED** in this matrix until the corresponding API 34 emulator run (`#52780937743`) completes cleanly with actual evidence. Physical Android 12 (API 31), Android 15 (API 35), Android 16 (API 36), and third-party app (WhatsApp/Gmail/Telegram) tests require additional runtime targets or hardware.
