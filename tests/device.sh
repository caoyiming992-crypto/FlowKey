#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p build/checks/{dex,classes,assets}
if [[ -n "${1:-}" ]]; then cp "$1" build/checks/assets/test.pcm; fi
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$ANDROID_HOME/build-tools/35.0.0/core-lambda-stubs.jar:$sdk" -cp 'build/*' -d build/checks/classes tests/DeviceChecks.java
jar cf build/checks/check.jar -C build/checks/classes .
d8 --lib "$sdk" --min-api 26 --output build/checks/dex build/checks/check.jar
aapt2 link -o build/checks/raw.apk -I "$sdk" -A build/checks/assets --manifest tests/AndroidManifest.xml
zip -qj build/checks/raw.apk build/checks/dex/classes.dex
zipalign -f 4 build/checks/raw.apk build/checks/aligned.apk
export FLOW_PASSWORD="${FLOW_PASSWORD:-android}"
apksigner sign --ks "${FLOW_KEYSTORE:-build/test.jks}" --ks-pass env:FLOW_PASSWORD --out build/tests.apk build/checks/aligned.apk
