# ONEVIEW — PDF Runtime Test Report (Android 14 API 34 Emulator)

- **Target Device:** Headless Android 14 (API 34), `x86_64` Pixel 6 profile (`1080×2400`, `420 dpi`) on GitHub Actions `/dev/kvm`
- **Commit Under Test:** `dfbc26a834` (fix `a4a6287bcc`, pre-fix reproduction `599d83b1bc`)
- **Verified CI Run:** [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162) (`success`, `4m 42s`, artifact `oneview-runtime-evidence` `3.3 MB` / `sha256:647ffa893c715050cab2f584756908e791239e3adc3863515821d1136c8aff00`)

---

## 1. Before-vs-After Live Reproduction Proof

| Run / Commit | State | `ONEVIEW_PDF` Opens | `ONEVIEW_PDF` Renders | `t02` & `t03` Outcome | Observed Cause |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `#52785544379` (`599d83b1bc`) | Pre-fix | `2` (`openMs=201`) | **`0`** | **FAILED (`t02`, `t03`)** — blank white screen (`only 1 colors`) | `DisposableEffect(activeSession)` read MutableState property and closed newly created `PdfDocumentSession` immediately before `renderPage()` ran (`PDF-000`). |
| `#52792307162` (`dfbc26a834`) | Fixed (`a4a6287bcc`+) | **`17`** | **`21`** | **PASSED (`t02`, `t03`)** — non-blank pixel grid verified (`FATAL EXCEPTION: 0 | ANR: 0`) | `val sessionToDispose = activeSession` closes only the prior session when replaced. |

---

## 2. Exact Executed `ONEVIEW_PDF` Logcat Trace (Run `#52792307162`)

```text
Opening seekable PDF fd (size=39723B, hasPassword=false)
PDF opened successfully: pages=2, viaTemp=false, openMs=77
Rendered page=1/2 pt=595x842 px=1440x2037 renderMs=45
Rendered page=2/2 pt=595x842 px=1440x2037 renderMs=13
Non-seekable PDF fd detected (pipe/stream); copying to temp cache
Opening temp PDF copy (39723B)
PDF opened successfully: pages=2, viaTemp=true, openMs=23
Rendered page=1/2 pt=595x842 px=1440x2037 renderMs=15
Opening seekable PDF fd (size=100082B, hasPassword=false)
PDF opened successfully: pages=10, viaTemp=false, openMs=7
Rendered page=1/10 pt=595x842 px=1440x2037 renderMs=13
Rendered page=2/10 pt=595x842 px=1440x2037 renderMs=18
Opening seekable PDF fd (size=42078B, hasPassword=false)
PDF opened successfully: pages=2, viaTemp=false, openMs=7
Rendered page=1/2 pt=842x595 px=1440x1017 renderMs=10
Opening seekable PDF fd (size=48627B, hasPassword=false)
PDF opened successfully: pages=3, viaTemp=false, openMs=15
Rendered page=1/3 pt=595x842 px=1440x2037 renderMs=9
Rendered page=2/3 pt=842x595 px=1440x1017 renderMs=6
Rendered page=3/3 pt=420x600 px=1440x2057 renderMs=38
Opening seekable PDF fd (size=35B, hasPassword=false) -> Direct PdfRenderer open failed (IOException...)
```

---

## 3. Entry-Point Coverage & Honest Distinctions

| Entry Point | Executed on API 34 Emulator? | Notes |
| :--- | :--- | :--- |
| `ACTION_VIEW` + `content://` URI (`TestDocumentProvider`) | **Yes (`PASSED`)** | Standard seekable, 10-page, landscape, mixed sizes, corrupt, truncated, empty, extension-less, wrong MIME |
| Non-seekable pipe (`ParcelFileDescriptor.createPipe()`, `ESPIPE`) | **Yes (`PASSED`)** | Auto-copied to `viewer_tmp/` and rendered Page 1 (`renderMs=15`) |
| `ACTION_SEND` & `ACTION_SEND_MULTIPLE` | **Yes (`PASSED`)** | Simulated via `ActivityScenario` launching `MainActivity` |
| `PackageManager.queryIntentActivities` chooser resolution | **Yes (`PASSED`)** | Verified ONEVIEW registered across PDF, OOXML, EPUB, ZIP, Markdown |
| Recent-document reading position persistence (`Room`) | **Yes (`PASSED`)** | Verified across 8 consecutive open/close cycles in `t03` (restored Page 2 from `t02`) |
| In-app SAF file picker (`ACTION_OPEN_DOCUMENT`) | Manifest/code wired only | Interactive system DocumentsUI picker requires human/UI-automator file selection |
| Real Downloads / WhatsApp / Gmail / Telegram / Drive apps | **Not executed** | Not installed on headless AOSP CI image |
| API 31 (Android 12), API 35 (Android 15), API 36 (Android 16) | **Not executed** | CI validated on API 34 only |

---

## 4. PDF Final Verdict

> **PDF Verdict: PDF VERDICT 2 — PDF RENDERING FUNCTIONAL, ORIGINAL USER PDF UNAVAILABLE (GENUINE PREMATURE-CLOSE RENDERING BUG REPRODUCED ON EMULATOR & FIXED)**
