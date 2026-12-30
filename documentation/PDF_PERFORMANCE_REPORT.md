# ONEVIEW — PDF & Runtime Performance Report

- **Measured Platform:** Pixel 6 profile, Android 14 (API 34, `x86_64`), `1080×2400` (`420 dpi`), GitHub Actions KVM runner
- **CI Source:** Run [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162) & Run [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) (`dfbc26a834`)

---

## 1. Cold-Start Launch & Process Memory (`adb shell am start -W` & `dumpsys meminfo`)

| Metric | Measured Value (`#52792307162`) | Notes |
| :--- | :--- | :--- |
| Cold Start `TotalTime` | **`2,569 ms`** | `am start -W -n com.oneview.app/.MainActivity` (`LaunchState: COLD`) |
| Cold Start `WaitTime` | **`2,574 ms`** | Measured immediately after fresh APK install (`adb install -r -t`) |
| `TOTAL PSS` (idle home after cold start) | **`104,931 KB` (~`102.5 MiB`)** | Measured via `dumpsys meminfo com.oneview.app` |
| `TOTAL RSS` | **`214,764 KB`** | `TOTAL SWAP (KB): 0` |
| `Native Heap` (PSS / Size) | `15,302 KB` / `22,832 KB` | Alloc: `18,596 KB` |
| `Dalvik Heap` (PSS / Size) | `5,923 KB` / `14,264 KB` | — |
| Views / Activities / WebViews | `Views: 8` · `Activities: 1` · `WebViews: 0` | — |

---

## 2. Measured PDF Open & Page Render Latency (`ONEVIEW_PDF` Logcat)

| Fixture | Size | Via Temp? | Open Time | Page Renders Measured (`1440 px` target width) |
| :--- | :--- | :--- | :--- | :--- |
| `generated_sample.pdf` (2p) | `39,723 B` | No (`seekable`) | `77 ms` | p1: `45 ms` (`595×842 pt → 1440×2037 px`) · p2: `13 ms` |
| `nonseekable_pipe.pdf` (2p pipe) | `39,723 B` | **Yes (`viaTemp=true`)** | **`23 ms`** | p1: `15 ms` (`595×842 pt → 1440×2037 px`) |
| `pdf_10pages.pdf` (10p) | `100,082 B` | No | `7 ms` | p1: `13 ms` · p2: `18 ms` |
| `pdf_landscape.pdf` (2p) | `42,078 B` | No | `7 ms` | p1: `10 ms` (`842×595 pt → 1440×1017 px`) |
| `pdf_mixed_sizes.pdf` (3p) | `48,627 B` | No | `15 ms` | p1: `9 ms` (`1440×2037`) · p2: `6 ms` (`1440×1017`) · p3: `38 ms` (`1440×2057`) |

---

## 3. Caching, Bounds & Binary Footprint

- **LRU Cache:** Bounded **3-page** `LruCache<String, Bitmap>` (`"$safeIndex@$clampedWidth"`) per open `PdfDocumentSession`, evicted immediately on `close()` or OOM.
- **Safety Bounds:** Max bitmap dimension capped at `2560 px`; target width clamped `[320..1800 px]`; OOM step-down retries `960 → 640 → 480 px`; unseekable stream cache copy capped at **`100 MB`**.
- **Binary Size Comparison (`#52792307162` & `#52792307134`):**
  - Debug APK (`app-debug.apk`): **`20,921,311` bytes** (`19.95 MiB`, 17 DEX files)
  - Unsigned R8 + Resource-Shrunk Release APK (`app-release-unsigned.apk`): **`1,809,177` bytes** (**`1.73 MiB` — 91.35% smaller!**)
  - Unsigned R8 + Resource-Shrunk Release AAB (`app-release.aab`): **`4,471,341` bytes** (`4.26 MiB`)

> **Measurement Gap:** Large 100+ MB real-world scanned PDFs and device thermal/sustained OOM stress have not been benchmarked in CI (stream cap & OOM ladder are JVM unit tested).
