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

echo "=== Parsing Connected Test JUnit XML Results ==="
python3 - <<'PY' | tee android/runtime-evidence/junit-summary.txt
import glob, xml.etree.ElementTree as ET

xml_files = sorted(glob.glob("android/app/build/outputs/androidTest-results/connected/**/TEST-*.xml", recursive=True))
if not xml_files:
    print("NO_ANDROID_TEST_XML_FOUND")
for xf in xml_files:
    root = ET.parse(xf).getroot()
    print(f"SUITE: {root.attrib.get('name')} tests={root.attrib.get('tests')} failures={root.attrib.get('failures')} errors={root.attrib.get('errors')} skipped={root.attrib.get('skipped')} time={root.attrib.get('time')}s")
    for tc in root.findall("testcase"):
        name = tc.attrib.get("name")
        t = tc.attrib.get("time", "?")
        fail = tc.find("failure")
        err = tc.find("error")
        skip = tc.find("skipped")
        if fail is not None or err is not None:
            node = fail if fail is not None else err
            msg = (node.attrib.get("message") or "").strip()
            body = "\n".join((node.text or "").strip().splitlines()[:18])
            print(f"FAIL: {name} ({t}s) | {msg}")
            if body:
                print(body)
        elif skip is not None:
            print(f"SKIP: {name} ({t}s)")
        else:
            print(f"PASS: {name} ({t}s)")
PY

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
    echo "#### Cold Start & Device Info"
    echo '```text'
    cat android/runtime-evidence/device-info.txt || true
    cat android/runtime-evidence/cold-start.txt || true
    echo '```'
    echo "#### JUnit Instrumented Test Results"
    echo '```text'
    cat android/runtime-evidence/junit-summary.txt || true
    echo '```'
    echo "#### Screenshot Index"
    echo '```text'
    cat android/runtime-evidence/screenshot-index.txt || true
    echo '```'
    if [ -s android/runtime-evidence/logcat-highlights.txt ]; then
      echo "#### Highlighted Runtime Logcat (\`ONEVIEW_PDF\` / \`ONEVIEW_QA\`)"
      echo '```text'
      tail -n 60 android/runtime-evidence/logcat-highlights.txt
      echo '```'
    fi
  } >> "$GITHUB_STEP_SUMMARY"
fi

# Emit compact GitHub annotation (always visible even without auth log download)
LEVEL="notice"
if [ "$TEST_RC" -ne 0 ]; then
  LEVEL="error"
fi
SUMMARY_BLOB=$(python3 - <<'PY'
import os
parts = []
for label, path, limit in [
    ("SUMMARY", "android/runtime-evidence/runtime-summary.txt", 400),
    ("DEVICE", "android/runtime-evidence/device-info.txt", 250),
    ("COLD_START", "android/runtime-evidence/cold-start.txt", 400),
    ("JUNIT", "android/runtime-evidence/junit-summary.txt", 2600),
    ("LOGCAT", "android/runtime-evidence/logcat-highlights.txt", 2200),
    ("SHOTS", "android/runtime-evidence/screenshot-index.txt", 1400),
]:
    if os.path.exists(path):
        txt = open(path, errors="ignore").read().strip()
        if txt:
            parts.append(f"[{label}]\n{txt[:limit]}")
msg = "\n\n".join(parts)
print(msg.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A"))
PY
)
echo "::${LEVEL} title=ONEVIEW Emulator Runtime Report (exit=${TEST_RC})::${SUMMARY_BLOB}"

exit "$TEST_RC"
