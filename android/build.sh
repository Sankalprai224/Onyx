#!/usr/bin/env bash
# Builds android/build/onyx.apk without Gradle: aapt2 + javac + d8 + apksigner.
# DEBUGGABLE=1 makes a debuggable build (adb run-as works). Needs a JDK 17+, and an Android SDK with a platform and build-tools (ANDROID_HOME).
set -euo pipefail
cd "$(dirname "$0")"
sdk=${ANDROID_HOME:-$HOME/Android/sdk}
[ -z "${JAVA_HOME:-}" ] || export PATH=$JAVA_HOME/bin:$PATH
tools=$sdk/build-tools/${BUILD_TOOLS:-35.0.0}
jar=$sdk/platforms/android-${PLATFORM:-35}/android.jar
[ -f "$jar" ] && [ -x "$tools/aapt2" ] || { echo "Set ANDROID_HOME to an SDK with platform 35 and build-tools 35.0.0" >&2; exit 1; }

rm -rf build && mkdir -p build/classes build/dex build/gen
"$tools/aapt2" compile --dir res -o build/res.zip
"$tools/aapt2" link -I "$jar" --manifest AndroidManifest.xml --java build/gen ${DEBUGGABLE:+--debug-mode} -o build/base.apk build/res.zip
javac -Xlint:all -Xlint:-options -source 11 -target 11 -classpath "$jar" -d build/classes \
    build/gen/app/padlink/R.java src/app/padlink/*.java
"$tools/d8" --release --min-api 29 --lib "$jar" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && jar --update --file ../base.apk classes.dex)
"$tools/zipalign" -p -f 4 build/base.apk build/aligned.apk
store=${PADLINK_KEYSTORE:-$HOME/.android/padlink-local.keystore}
export PADLINK_KEYSTORE_PASS=${PADLINK_KEYSTORE_PASS:-android}
if [ ! -f "$store" ]; then
    mkdir -p "$(dirname "$store")"
    keytool -genkeypair -keystore "$store" -storepass:env PADLINK_KEYSTORE_PASS -keypass:env PADLINK_KEYSTORE_PASS \
        -alias padlink -keyalg RSA -keysize 2048 -validity 10000 -dname CN=padlink
fi
"$tools/apksigner" sign --ks "$store" --ks-pass env:PADLINK_KEYSTORE_PASS --out build/onyx.apk build/aligned.apk
echo "Built $PWD/build/onyx.apk ($(du -k build/onyx.apk | cut -f1) KB)"
