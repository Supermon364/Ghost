#!/usr/bin/env bash
# M0 build with preserved local toolchain. Do not delete tools/caches.
# Gradle daemon greeting fails in this sandbox, so client and daemon JVM
# options are matched exactly to run in-process (org.gradle.daemon=false).
# Proxy settings are read from the environment at runtime, never stored.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/tools/jdk17"
export ANDROID_HOME="$HOME/workspace/tools/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$HOME/workspace/tools/gradle-home"
export GRADLE_OPTS="-Xmx2g -Xms256m -Dfile.encoding=US-ASCII -Duser.country=US -Duser.language=en"
cat > /tmp/pg-proxy-init.gradle <<'EOF'
def raw = System.getenv('https_proxy') ?: System.getenv('HTTPS_PROXY')
if (raw) {
    def u = new URI(raw)
    ['http','https'].each { scheme ->
        System.setProperty("${scheme}.proxyHost", u.host)
        System.setProperty("${scheme}.proxyPort", String.valueOf(u.port))
        if (u.userInfo) {
            def parts = u.userInfo.split(':', 2)
            System.setProperty("${scheme}.proxyUser", URLDecoder.decode(parts[0], 'UTF-8'))
            if (parts.length > 1) System.setProperty("${scheme}.proxyPassword", URLDecoder.decode(parts[1], 'UTF-8'))
        }
        System.setProperty("${scheme}.nonProxyHosts", 'localhost|127.0.0.1')
    }
}
EOF
echo "sdk.dir=$ANDROID_HOME" > local.properties
exec "$HOME/workspace/tools/gradle-8.14.3/bin/gradle" -I /tmp/pg-proxy-init.gradle "$@"
