#!/usr/bin/env bash
# Run all unit + Robolectric Compose UI tests on the JVM.
# Gradle's test executor cannot connect in this sandbox, and Java
# proxy auth cannot fetch Robolectric's android-all jar, so tests run
# via JUnitCore with the preserved local-maven android-all (SDK 35).
set -euo pipefail
cd "$(dirname "$0")"

# generateDebugUnitTestConfig + packageDebugUnitTestForUnitTest must
# run too: Robolectric resolves ComponentActivity through the merged
# manifest in test_config.properties, and a release lint/build can
# leave that config missing, failing every Compose UI test.
./build-m0.sh --offline -I ../print-test-classpath.gradle \
  :app:compileDebugUnitTestKotlin :app:generateDebugUnitTestConfig \
  :app:packageDebugUnitTestForUnitTest \
  :app:printTestRuntimeClasspath > /tmp/pg-testcp.txt 2>&1

python3 - <<'PY'
import os, zipfile
os.makedirs('/tmp/pg-aar', exist_ok=True)
cp = []
for line in open('/tmp/pg-testcp.txt'):
    p = line.strip()
    if not p.startswith('/home') or not os.path.exists(p):
        continue
    if p.endswith('.aar'):
        out = f"/tmp/pg-aar/{os.path.basename(os.path.dirname(os.path.dirname(p)))}-{os.path.basename(p)[:-4]}-classes.jar"
        with zipfile.ZipFile(p) as z:
            names = [n for n in z.namelist() if n == 'classes.jar' or (n.startswith('libs/') and n.endswith('.jar'))]
            if 'classes.jar' in names:
                open(out, 'wb').write(z.read('classes.jar'))
                cp.append(out)
            for n in names:
                if n != 'classes.jar':
                    o = '/tmp/pg-aar/' + os.path.basename(n)
                    open(o, 'wb').write(z.read(n))
                    cp.append(o)
    elif p.endswith('.jar'):
        cp.append(p)
base = os.path.expanduser('~/workspace/browser-app/android/app/build')
prefix = [
    f'{base}/tmp/kotlin-classes/debugUnitTest',
    f'{base}/tmp/kotlin-classes/debug',
    f'{base}/intermediates/unit_test_config_directory/debugUnitTest/generateDebugUnitTestConfig/out',
    f'{base}/intermediates/java_res/debugUnitTest/processDebugUnitTestJavaRes/out',
    f'{base}/intermediates/java_res/debug/processDebugJavaRes/out',
    f'{base}/intermediates/compile_and_runtime_not_namespaced_r_class_jar/debug/processDebugResources/R.jar',
]
open('/tmp/pg-cp.txt', 'w').write(':'.join(prefix + cp))
PY

cd app
# Phase161LogicTest runs FIRST: it uses a real local HTTP server,
# and Robolectric's HttpURLConnection shadow (installed by later
# classes) would otherwise intercept those connections.
# Roborazzi goldens (src/test/screenshots) verify on every run.
# Re-record ONLY for an intentional, owner-approved design change:
#   ROBORAZZI_RECORD=1 ./run-tests.sh
# An unexpected diff fails the run and writes *_compare.png next
# to the golden; inspect it before re-recording anything.
if [ "${ROBORAZZI_RECORD:-}" = "1" ]; then
  ROBORAZZI_PROP="-Droborazzi.test.record=true"
else
  ROBORAZZI_PROP="-Droborazzi.test.verify=true"
fi
exec "$HOME/workspace/tools/jdk17/bin/java" -Xmx2g \
  "$ROBORAZZI_PROP" \
  -Drobolectric.offline=true \
  -Drobolectric.dependency.dir="$HOME/workspace/tools/local-maven/org/robolectric/android-all-instrumented/15-robolectric-13954326-i7" \
  --add-opens=java.base/java.lang=ALL-UNNAMED \
  --add-opens=java.base/java.util=ALL-UNNAMED \
  --add-opens=java.base/java.io=ALL-UNNAMED \
  --add-opens=java.base/java.net=ALL-UNNAMED \
  --add-opens=java.base/java.nio=ALL-UNNAMED \
  --add-opens=java.base/sun.nio.ch=ALL-UNNAMED \
  --add-opens=java.base/java.lang.reflect=ALL-UNNAMED \
  --add-opens=java.base/java.text=ALL-UNNAMED \
  -cp "$HOME/workspace/tools/android-sdk/platforms/android-36/android.jar:$(cat /tmp/pg-cp.txt)" \
  org.junit.runner.JUnitCore \
  com.pharaohghost.browser.Phase161LogicTest \
  com.pharaohghost.browser.Phase162LogicTest \
  com.pharaohghost.browser.ComposeUiTest \
  com.pharaohghost.browser.CoreTest \
  com.pharaohghost.browser.LocalSyncTest \
  com.pharaohghost.browser.OmniboxTest \
  com.pharaohghost.browser.UiLogicTest \
  com.pharaohghost.browser.WarningPagesLogicTest \
  com.pharaohghost.browser.ThemeStoreLogicTest \
  com.pharaohghost.browser.ThemeStoreUiTest \
  com.pharaohghost.browser.SitePermissionsLogicTest \
  com.pharaohghost.browser.SitePermissionsUiTest \
  com.pharaohghost.browser.Phase141LogicTest \
  com.pharaohghost.browser.Phase141UiTest \
  com.pharaohghost.browser.Phase14LogicTest \
  com.pharaohghost.browser.Phase14UiTest \
  com.pharaohghost.browser.Phase15LogicTest \
  com.pharaohghost.browser.Phase15DatabaseTest \
  com.pharaohghost.browser.Phase15UiTest \
  com.pharaohghost.browser.Phase16LogicTest \
  com.pharaohghost.browser.Phase16UiTest \
  com.pharaohghost.browser.Phase1602LogicTest \
  com.pharaohghost.browser.Phase1602UiTest \
  com.pharaohghost.browser.Phase1603LogicTest \
  com.pharaohghost.browser.Phase1603UiTest \
  com.pharaohghost.browser.Phase161UiTest \
  com.pharaohghost.browser.Phase162UiTest \
  com.pharaohghost.browser.GoldenScreenshotTest
