# ONEVIEW — Native Android Build, CI & Verification Guide

This guide covers building, linting, unit testing, installing, and verifying `/android/` locally or in CI.

## 1. Prerequisites
- **JDK:** JDK 17 (`JAVA_HOME` configured)
- **Android SDK:** Compile & Target SDK **36**, Build-Tools **36.0.0**, Minimum SDK **26**
- **Gradle:** **9.6.0** (required minimum for Android Gradle Plugin `9.5.0`; configured in `android/gradle/wrapper/gradle-wrapper.properties`)
- **Android Studio:** Panda / Otter / Narwhal or newer supporting AGP `9.5.0`

## 2. Generate the Gradle Wrapper (First Local Checkout)
Because this repository was authored in a Node/Linux sandbox without a preinstalled JDK or Gradle binary, `gradle-wrapper.jar`, `gradlew`, and `gradlew.bat` were **not** fabricated.

- **Option A — Android Studio:** Open `/android/` directly in Android Studio (`File -> Open -> .../android`). Android Studio reads `gradle/wrapper/gradle-wrapper.properties` and provisions Gradle `9.6.0` automatically.
- **Option B — CLI (with Gradle `9.6.0+` installed):**
  ```bash
  cd android
  gradle wrapper --gradle-version 9.6.0
  chmod +x gradlew
  ```

## 3. Build, Test & Lint Commands
Run from `/android/`:
```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --stacktrace
```
Expected Debug APK output path:
```text
android/app/build/outputs/apk/debug/app-debug.apk
```
Expected unit test & lint reports:
- `android/app/build/reports/tests/testDebugUnitTest/index.html`
- `android/app/build/reports/lint-results-debug.html`

## 4. Automated CI (Strategy B)
`.github/workflows/android-ci.yml` runs on push/PR/manual `workflow_dispatch` using `ubuntu-latest`, Temurin JDK 17, Android SDK 36, and Gradle `9.6.0`, producing:
- `oneview-debug-apk` (`app-debug.apk`)
- `oneview-android-reports` (unit test + lint HTML/XML reports)

## 5. Install & Verify on Emulator or Device
```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.oneview.app/.MainActivity
```

### Safe Test Documents (`/test-samples/`)
Push `/test-samples/` to `/sdcard/Download/oneview-samples/`:
```bash
adb push test-samples /sdcard/Download/oneview-samples
```
Verify:
1. **Home / Picker:** Tap `Open a file` -> open `sample.pdf`, `sample.txt`, `sample.md`, `sample.csv`, `sample.json`, `sample.xml`, `sample.png`, `sample.bmp`.
2. **Magic-byte detection:** Open `sample_misnamed_pdf.bin` -> verify `SignatureSniffer` detects `%PDF-` and opens it in `PdfDocumentEngine`.
3. **Level 0 unsupported handling:** Open `unsupported_sample.docx` -> verify honest Level 0 fallback (`Can't open this file`), accurate `View file details`, and `Open with another app`.
4. **Corrupt handling:** Open `corrupt.pdf` -> verify graceful `CorruptedDocument` error without crash.
5. **External Intent Launch (`ACTION_VIEW`):** Share or tap a PDF/image/text file from Android Files / Gmail / WhatsApp and confirm ONEVIEW skips Home and opens directly in `ViewerScreen`.
6. **Runtime Log Diagnostic Capture (if any failure occurs):**
   ```bash
   adb logcat -d -s AndroidRuntime:E OneView:V PdfRenderer:W > oneview-logcat.txt
   ```
