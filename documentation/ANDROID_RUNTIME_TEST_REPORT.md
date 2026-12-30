# ONEVIEW — Autonomous Android Runtime & Release Validation Report

- **Project:** ONEVIEW (`com.oneview.app`, `versionCode = 3`, `versionName = "0.3.0"`, `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`)
- **Verified Commit:** `dfbc26a834` (`main`, `angel1237ik-hash/ONEVIEW-Android`)
- **CI Evidence:**
  - Build, Unit Test, Lint & Direct-Install Release: [`#52792307134`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134) (`success`, `2m 25s`)
  - Headless Android 14 Emulator & Release Build Validation: [`#52792307162`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162) (`success`, `4m 42s`)

---

## 1. Autonomous Android Runtime Discovered & Provisioned
Local workspace containers lack JDK/Gradle/`adb`, so we probed GitHub Actions `ubuntu-latest` KVM hardware (`/dev/kvm` present) and provisioned `.github/workflows/android-runtime-validation.yml` + `.github/scripts/run-emulator-validation.sh`:
- **Emulator Target:** `reactivecircus/android-emulator-runner@v2`, Android 14 (API 34), `x86_64`, `default`, `pixel_6` (`1080×2400`, `420 dpi`), `-gpu swiftshader_indirect`, `3072M` RAM.
- **Preserved Existing CI:** `.github/workflows/android-ci.yml` remained untouched and green alongside the new runtime/release validation workflow.

---

## 2. Executed Emulator Test Results (`#52792307162` — 6/6 Suites `PASSED`, `115.496s`)

| Test Suite | Duration | Executed Interactions & Viewers | Result |
| :--- | :--- | :--- | :--- |
| `t01_firstLaunchNavigationThemingAndSettings` | `8.867s` | First launch, Home screen, `"Open a file"` button, Files empty state + `PDF`/`Web` chips, Saved empty state, Settings `Appearance` + `0.3.0`, Light/Dark theme switch, Clear confirmation dialog, Home Light (`01..07` screenshots) | **PASSED** |
| `t02_pdfSeekableAndNonSeekablePipeRenderingVerification` | `11.588s` | Seekable PDF p1 & p2, double-tap zoom, fit-page, bookmark toggle, immersive controls, landscape rotation state retention, + non-seekable `ESPIPE` pipe PDF (`nonseekable_pipe.pdf`) with pixel-variety verification (`08..11b`) | **PASSED** |
| `t03_pdfCorpusAndRepeatedLifecycleStability` | `19.644s` | `pdf_10pages.pdf`, `pdf_landscape.pdf`, `pdf_mixed_sizes.pdf`, `corrupt.pdf`, `truncated.pdf`, `empty.pdf`, + 8 consecutive PDF open/close cycles with remembered `Page 2` restore (`11c..11e`) | **PASSED** |
| `t04_officeEpubStructuredAndImageViewers` | `49.046s` | Opened 15 real formats via `ACTION_VIEW` with `0` crash dialogs: `.docx`, `.xlsx`, `.pptx`, `.odt`, `.epub` (v3 & v2 + compact overflow check), `.csv`, `.json` (valid & invalid), `.html`, `.svg`, `.rtf`, `.png`, `.zip` (normal & duplicate-entry) (`12..26`) | **PASSED** |
| `t05_errorStatesWrongMimeExtensionlessAndExternalIntents` | `22.141s` | `corrupt.zip`, `empty.bin`, `encrypted_ooxml.docx`, `sample_drm.epub`, `legacy_word.doc`, `corrupt.png`, `no_extension_pdf`, `wrong_mime_pdf.bin`, `inaccessible.pdf`, `PackageManager.queryIntentActivities` chooser resolution across 7 MIMEs, `ACTION_SEND`, `ACTION_SEND_MULTIPLE` (`27..34`) | **PASSED** |
| `t06_recentFilesPopulatedGridAndAccessibility` | `4.210s` | Populated Home recents, Files list & grid views, verified clickable tab semantics (`35..37`) | **PASSED** |

- **Totals:** **`42`** PNG screenshots (`>1 KB`, `3.3 MB` artifact `oneview-runtime-evidence`), **`17`** PDF opens, **`21`** PDF page renders, **`FATAL EXCEPTION: 0`**, **`ANR: 0`**.

---

## 3. Visual, Integration & Accessibility Honesty Caveats
- **Screenshots:** `42` PNG screenshots were captured on the emulator and uploaded to the GitHub Actions `oneview-runtime-evidence` artifact (`sha256:647ffa89...`). Because unauthenticated requests to download GitHub Actions artifact ZIPs return `HTTP 403`, automated CI confirmed non-blank PDF rendering pixel variety via `assertHasVisibleContent` (`>= 4` distinct sampled colors in center viewport) and non-zero PNG outputs (`70–163 KB`), while **human visual inspection of the artifact PNGs requires signed-in download**.
- **External Integrations:** Simulated content-URI intents (`TestDocumentProvider.java`) and resolver queries ran on Android 14; **WhatsApp, Gmail, Telegram, and physical multi-app share sheets were NOT executed** because those apps are not on AOSP CI images.
- **Accessibility:** Compose semantics labels (`"Open a file"`, `"Page X"`, `"Reading and search options"`, `"Actions for ..."`, nav tab clickability, `48dp` header touch targets) and font-scaling tests (`QaRegressionTest` / UI tests) ran; **interactive TalkBack screen-reader audio navigation was NOT executed**.

---

## 4. Production Release Validation (`#52792307162` Job 2 — `PASSED`)

| Release Artifact / Check | Result (`#52792307162`) | Verification Notes |
| :--- | :--- | :--- |
| Version Metadata | `versionCode = 3`, `versionName = "0.3.0"` | Verified via `aapt2 dump badging app-release-unsigned.apk` |
| Manifest & Permissions | **0 forbidden permissions** | Only `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; `INTERNET` & storage permissions absent |
| `application-debuggable` Flag | **ABSENT** | Verified strictly non-debuggable in release APK badging |
| R8 Minification & Resource Shrinking | **ENABLED & PASSED** | Generated `38 MB` `mapping.txt`; shrunk APK from **`20.92 MB` (debug)** to **`1.81 MB` (release unsigned)** |
| Android App Bundle (`.aab`) | **`4,471,341` bytes (`4.26 MiB`)** | `:app:bundleRelease` built cleanly (`sha256:0ed978dd...`) |
| Reproducibility Check | **Byte-identical across runs** | `app-release-unsigned.apk` (`bc00d4b3...`, `1,809,177 B`) & `app-release.aab` (`0ed978dd...`, `4,471,341 B`) matched identically across `a4a6287bcc`, `cdc83ae7d2`, and `dfbc26a834` |
| Signing Keys & Play Store | **NOT SIGNED / NOT PUBLISHED** | Unsigned release artifacts verified without generating or storing private signing keys; no Google Play upload performed |

**Artifact Distinction:**
1. **Debug APK (Live Direct Install):** `20,921,311` bytes (`HTTP/1.1 200`, SHA-256 `b5808f5300be352def926373abcd543efd9b8235c60dfc89885a296c7151e02c`) — debuggable, unshrunk, signed with Android debug keystore for easy testing.
2. **Unsigned Release APK / AAB (CI Verified):** `1,809,177 B` / `4,471,341 B` — R8-minified, resource-shrunk, non-debuggable, **unsigned**.
3. **Signed Production Release:** Requires a private release keystore (`signingConfigs`) provided securely at release time.
4. **Google Play Distribution:** Not triggered; requires owner approval and Play Console upload of signed `.aab`.
