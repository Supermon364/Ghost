#!/usr/bin/env bash
# Pharaoh Ghost QA gate: run before sending any APK.
# 1) compile app + unit tests  2) run unit tests  3) Android Lint
# 4) assemble debug APK        5) inspect APK icon/permissions
set -euo pipefail
cd "$(dirname "$0")"

./build-m0.sh --offline :app:compileDebugUnitTestKotlin :app:lintDebug :app:assembleDebug

./run-tests.sh

echo "--- Lint summary ---"
grep -o 'severity="[A-Za-z]*"' app/build/reports/lint-results-debug.xml | sort | uniq -c || true
if grep -q 'severity="Error"' app/build/reports/lint-results-debug.xml; then
  echo "QA GATE FAILED: Lint errors present"
  exit 1
fi

echo "--- APK inspection ---"
"$HOME/workspace/tools/android-sdk/build-tools/36.0.0/aapt" dump badging \
  app/build/outputs/apk/debug/app-debug.apk | grep -E "package:|application:|uses-permission"
ls -lh app/build/outputs/apk/debug/app-debug.apk
echo "QA GATE PASSED (unit + Robolectric Compose UI tests + lint + build + APK inspection)."
echo "Still required before release: real-device WebView checks and Play closed testing."
