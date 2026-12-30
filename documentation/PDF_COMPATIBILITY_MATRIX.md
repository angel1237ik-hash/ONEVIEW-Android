# ONEVIEW — PDF Compatibility Matrix

- **App Version:** `0.3.0` (`versionCode = 3`)
- **Engine:** Android Framework `android.graphics.pdf.PdfRenderer` (+ `LoadParams` on API 35+)
- **Verified Commit:** `dfbc26a834` (CI Build [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) & Runtime [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162))

| PDF Scenario | Expected Behavior | API 26–33 / 35–36 | API 34 Emulator (`#52792307162`) | Verification Status |
| :--- | :--- | :--- | :--- | :--- |
| Standard seekable PDF (portrait) | Opens & renders pages (`ContentScale.Fit`, white canvas, 3-page LRU cache) | Supported | `openMs=77`, p1 `45ms`, p2 `13ms` (`px=1440x2037`) | **PASSED (API 34 Emulator + Pixel Non-Blank Check)** |
| Non-seekable pipe/stream PDF (`ESPIPE`) | Auto-detects via `Os.lseek`, copies to `viewer_tmp/` (<=100 MB), renders cleanly | Supported | `viaTemp=true`, `openMs=23`, `renderMs=15` (`nonseekable_pipe.pdf`) | **PASSED (API 34 Emulator + Pixel Non-Blank Check)** |
| Multi-page PDF (`pdf_10pages.pdf`) | Loads page 1, navigates pages, updates position | Supported | `openMs=7`, p1 `13ms`, p2 `18ms` | **PASSED (API 34 Emulator + Pixel Non-Blank Check)** |
| Landscape PDF (`842x595 pt`) | Preserves aspect ratio (`1440x1017 px`) without clipping | Supported | `openMs=7`, `renderMs=10` | **PASSED (API 34 Emulator + Pixel Non-Blank Check)** |
| Mixed page sizes PDF (3 pages) | Dynamically scales portrait (`595x842`), landscape (`842x595`), and narrow (`420x600`) pages | Supported | `openMs=15`, `9ms / 6ms / 38ms` | **PASSED (API 34 Emulator)** |
| Double-tap zoom, fit-page, landscape rotation | Zooms cleanly, resets pan, survives rotation via `configChanges` | Supported | Verified in `t02` (`2 / 2` + `Page 2` retained) | **PASSED (API 34 Emulator)** |
| Repeated open/close + remembered page restore | 8 consecutive open/close cycles restore `Page 2` without leaks/crashes | Supported | 8/8 cycles passed in `t03` | **PASSED (API 34 Emulator)** |
| Extension-less (`no_extension_pdf`) & wrong-MIME (`wrong_mime_pdf.bin`) | Sniffs `%PDF-` magic header and opens `PDF_RENDERER` | Supported | Both rendered `1 / 2` in `t05` | **PASSED (API 34 Emulator)** |
| `ACTION_SEND` / `ACTION_SEND_MULTIPLE` & `ACTION_VIEW` chooser | Opens first shared PDF cleanly & appears in resolver | Supported | Verified in `t05` | **PASSED (Simulated Intents on API 34 Emulator)** |
| Corrupt, truncated, & empty (0B) PDF | Shows honest `CorruptedDocument` / `EmptyDocument` UI + `"Open with another app"` | Supported | Passed in `t03` (`0` crashes) | **PASSED (API 34 Emulator)** |
| Revoked/inaccessible URI permission | Shows `PermissionDenied` UI safely | Supported | `inaccessible.pdf` passed in `t05` | **PASSED (API 34 Emulator)** |
| Password-protected PDF | API <35: honest OS message + handoff; API >=35: password unlock (`LoadParams`) | Not executed on API 31/35/36 | Logic unit tested (`PdfRenderMathTest`) | **Unit tested only (API 35+ runtime not tested)** |
| >100 MB unseekable stream / extreme aspect / OOM pressure | Honest `FileTooLarge`, `2560px` GPU cap, `960→640→480px` OOM retry | Guarded | Guarded | **Unit tested (`PdfRenderMathTest`)** |
| Real WhatsApp / Gmail / Telegram / Downloads app handoff | Opens shared PDFs via system temp URI grants | Not executed with real 3P apps | Simulated via `TestDocumentProvider` | **Requires physical device with 3P apps installed** |

> **Scope Honesty Note:** Emulator verification executed on headless **Android 14 (API 34, x86_64 Pixel 6)**. Android 12 (API 31), Android 15 (API 35), Android 16 (API 36), password unlock UI on API 35+, and real third-party apps (WhatsApp, Gmail, Telegram) have **not** been executed in this CI environment.
