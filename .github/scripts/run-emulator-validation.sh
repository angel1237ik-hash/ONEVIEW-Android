#!/usr/bin/env bash
set -uo pipefail

mkdir -p android/runtime-evidence/screenshots

echo "=== Device Properties ===" | tee android/runtime-evidence/device-info.txt
adb shell getprop ro.build.version.release | tee -a android/runtime-evidence/device-info.txt
adb shell getprop ro.build.version.sdk | tee -a android/runtime-evidence/device-info.txt
adb shell getprop ro.product.cpu.abi | tee -a android/runtime-evidence/device-info.txt
adb shell wm size | tee -a android/runtime-evidence/device-info.txt
adb shell wm density | tee -a android/runtime-evidence/device-info.txt

echo "=== Installing Debug APK for Cold-Start Probe ==="
adb install -r -t android/app/build/outputs/apk/debug/app-debug.apk

echo "=== Cold Start Launch Measurement ===" | tee android/runtime-evidence/cold-start.txt
adb logcat -c
adb shell am start -W -n com.oneview.app/.MainActivity | tee -a android/runtime-evidence/cold-start.txt
sleep 2
adb shell dumpsys meminfo com.oneview.app | tee android/runtime-evidence/meminfo-initial.txt || true
adb exec-out screencap -p > android/runtime-evidence/screenshots/00_adb_cold_start.png || true

echo "=== Clearing Pre-Installed Packages Before Instrumentation Suite ==="
adb shell am force-stop com.oneview.app || true
adb uninstall com.oneview.app || true
adb uninstall com.oneview.app.test || true

echo "=== Executing Instrumented Compose / PDF / Intent / Viewer Suite ==="
TEST_RC=0
(cd android && ./gradlew :app:connectedDebugAndroidTest --stacktrace) 2>&1 | tee android/runtime-evidence/connected-test.log || TEST_RC=$?

echo "=== Pulling Captured Screenshots ==="
adb pull /sdcard/Android/data/com.oneview.app/files/qa_screenshots/. android/runtime-evidence/screenshots/ || true
ls -lh android/runtime-evidence/screenshots/ | tee android/runtime-evidence/screenshot-index.txt || true

echo "=== Post-Suite Memory & Logcat ==="
adb shell dumpsys meminfo com.oneview.app | tee android/runtime-evidence/meminfo-post.txt || true
adb logcat -d -v threadtime > android/runtime-evidence/logcat-full.txt || true
grep -nE 'ONEVIEW_PDF|ONEVIEW_QA|FATAL EXCEPTION|AndroidRuntime|ANR in com\.oneview\.app|E/StrictMode|SecurityException' android/runtime-evidence/logcat-full.txt > android/runtime-evidence/logcat-highlights.txt || true

echo "=== Runtime Summary ==="
SHOT_COUNT=$(find android/runtime-evidence/screenshots -name '*.png' -size +1k 2>/dev/null | wc -l | tr -d ' ')
FATAL_COUNT=$(grep -c 'FATAL EXCEPTION' android/runtime-evidence/logcat-full.txt 2>/dev/null || true)
ANR_COUNT=$(grep -c 'ANR in com\.oneview\.app' android/runtime-evidence/logcat-full.txt 2>/dev/null || true)
PDF_OPEN_COUNT=$(grep -c 'PDF opened successfully' android/runtime-evidence/logcat-full.txt 2>/dev/null || true)
PDF_RENDER_COUNT=$(grep -c 'Rendered page=' android/runtime-evidence/logcat-full.txt 2>/dev/null || true)

echo "Screenshots (>1KB): $SHOT_COUNT | PDF opens: $PDF_OPEN_COUNT | PDF page renders: $PDF_RENDER_COUNT | FATAL EXCEPTION: $FATAL_COUNT | ANR: $ANR_COUNT | connectedTest exit: $TEST_RC" | tee android/runtime-evidence/runtime-summary.txt

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### Android API 34 Emulator Runtime Validation"
    echo "- Screenshots captured (>1KB): \`$SHOT_COUNT\`"
    echo "- \`ONEVIEW_PDF\` successful opens: \`$PDF_OPEN_COUNT\`"
    echo "- \`ONEVIEW_PDF\` rendered pages: \`$PDF_RENDER_COUNT\`"
    echo "- FATAL EXCEPTION count: \`$FATAL_COUNT\`"
    echo "- ANR count: \`$ANR_COUNT\`"
    echo "- \`connectedDebugAndroidTest\` exit code: \`$TEST_RC\`"
    echo '```text'
    cat android/runtime-evidence/cold-start.txt || true
    echo '```'
    if [ -s android/runtime-evidence/logcat-highlights.txt ]; then
      echo "#### Highlighted Runtime Logcat (\`ONEVIEW_PDF\` / \`ONEVIEW_QA\`)"
      echo '```text'
      tail -n 60 android/runtime-evidence/logcat-highlights.txt
      echo '```'
    fi
  } >> "$GITHUB_STEP_SUMMARY"
fi

exit "$TEST_RC"
