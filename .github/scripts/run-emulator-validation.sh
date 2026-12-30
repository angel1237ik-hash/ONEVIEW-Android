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
adb shell rm -rf /data/local/tmp/oneview_qa || true
adb shell am force-stop com.oneview.app || true
adb uninstall com.oneview.app || true
adb uninstall com.oneview.app.test || true

echo "=== Executing Instrumented Compose / PDF / Intent / Viewer Suite ==="
TEST_RC=0
(cd android && ./gradlew :app:connectedDebugAndroidTest --stacktrace) 2>&1 | tee android/runtime-evidence/connected-test.log || TEST_RC=$?

echo "=== Pulling Captured Screenshots ==="
adb pull /data/local/tmp/oneview_qa android/runtime-evidence/qa_pulled || true
if [ -d android/runtime-evidence/qa_pulled ]; then
  find android/runtime-evidence/qa_pulled -maxdepth 2 -type f -name '*.png' -exec mv {} android/runtime-evidence/screenshots/ \; 2>/dev/null || true
  rm -rf android/runtime-evidence/qa_pulled
fi
adb pull /sdcard/Android/data/com.oneview.app/files/qa_screenshots android/runtime-evidence/ext_pulled || true
if [ -d android/runtime-evidence/ext_pulled ]; then
  find android/runtime-evidence/ext_pulled -maxdepth 2 -type f -name '*.png' -exec mv -n {} android/runtime-evidence/screenshots/ \; 2>/dev/null || true
  rm -rf android/runtime-evidence/ext_pulled
fi
ls -lh android/runtime-evidence/screenshots/ | tee android/runtime-evidence/screenshot-index.txt || true

echo "=== Post-Suite Memory & Logcat ==="
adb shell dumpsys meminfo com.oneview.app | tee android/runtime-evidence/meminfo-post.txt || true
adb logcat -d -v threadtime > android/runtime-evidence/logcat-full.txt || true
grep -n -A 12 -E 'FATAL EXCEPTION|ANR in com\.oneview\.app' android/runtime-evidence/logcat-full.txt > android/runtime-evidence/logcat-crashes.txt || true
grep -nE 'ONEVIEW_PDF|ONEVIEW_QA|FATAL EXCEPTION|AndroidRuntime|ANR in com\.oneview\.app|SecurityException' android/runtime-evidence/logcat-full.txt > android/runtime-evidence/logcat-highlights.txt || true
grep -n 'ONEVIEW_PDF' android/runtime-evidence/logcat-full.txt | sed -E 's/^.*ONEVIEW_PDF: //' > android/runtime-evidence/logcat-pdf.txt || true
grep -nE 'TOTAL PSS:|Native Heap|Dalvik Heap|Views:|Activities:|App Summary' android/runtime-evidence/meminfo-initial.txt | head -n 12 > android/runtime-evidence/meminfo-summary.txt || true

echo "=== Parsing Connected Test JUnit XML Results ==="
python3 - <<'PY' | tee android/runtime-evidence/junit-summary.txt
import glob, xml.etree.ElementTree as ET

xml_files = sorted(glob.glob("android/app/build/outputs/androidTest-results/connected/**/TEST-*.xml", recursive=True))
if not xml_files:
    print("NO_ANDROID_TEST_XML_FOUND")
for xf in xml_files:
    root = ET.parse(xf).getroot()
    suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite"))
    for suite in suites:
        print(f"SUITE: {suite.attrib.get('name')} tests={suite.attrib.get('tests')} failures={suite.attrib.get('failures')} errors={suite.attrib.get('errors')} skipped={suite.attrib.get('skipped')} time={suite.attrib.get('time')}s")
    tcs = list(root.iter("testcase"))
    if not tcs:
        print("RAW_XML_PREVIEW:")
        print(open(xf, errors="ignore").read()[:1500])
    for tc in tcs:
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
SHOT_COUNT=$(find android/runtime-evidence/screenshots -type f -name '*.png' -size +1k 2>/dev/null | wc -l | tr -d ' ')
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

LEVEL="notice"
if [ "$TEST_RC" -ne 0 ]; then
  LEVEL="error"
fi
SUMMARY_BLOB=$(python3 - <<'PY'
import os
parts = []
for label, path, limit in [
    ("SUMMARY", "android/runtime-evidence/runtime-summary.txt", 350),
    ("DEVICE", "android/runtime-evidence/device-info.txt", 200),
    ("COLD_START", "android/runtime-evidence/cold-start.txt", 300),
    ("MEMINFO", "android/runtime-evidence/meminfo-summary.txt", 600),
    ("JUNIT", "android/runtime-evidence/junit-summary.txt", 1400),
    ("LOGCAT_PDF", "android/runtime-evidence/logcat-pdf.txt", 1200),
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

TELEMETRY_BLOB=$(python3 - <<'PY'
import os
parts = []
for label, path, limit in [
    ("LOGCAT_PDF", "android/runtime-evidence/logcat-pdf.txt", 2400),
    ("SHOTS", "android/runtime-evidence/screenshot-index.txt", 1600),
]:
    if os.path.exists(path):
        txt = open(path, errors="ignore").read().strip()
        if txt:
            parts.append(f"[{label}]\n{txt[:limit]}")
msg = "\n\n".join(parts)
print(msg.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A"))
PY
)
echo "::notice title=ONEVIEW PDF & Screenshot Telemetry::${TELEMETRY_BLOB}"

exit "$TEST_RC"
