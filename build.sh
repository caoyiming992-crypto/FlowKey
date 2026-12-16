#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK path}"
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
abi="${1:-arm64-v8a}"
bash tools/assets.sh
mkdir -p build/{gen,dex}
classes=$(mktemp -d build/classes.XXXXXX)
aapt2 compile --dir res -o build/res.zip
aapt2 link -I "$sdk" --manifest AndroidManifest.xml --java build/gen -o build/base.apk build/res.zip
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$ANDROID_HOME/build-tools/35.0.0/core-lambda-stubs.jar:$sdk" -cp 'build/ort.aar.jar:build/vosk75.aar.jar:build/jna17.aar.jar' -d "$classes" $(find src build/gen -name '*.java')
jar cf build/app.jar -C "$classes" .
d8 --min-api 26 --lib "$sdk" --output build/dex build/app.jar build/*.aar.jar
python3 tools/pack.py "$abi"
zipalign -f -p 4 build/packed.apk build/aligned.apk
store="${FLOW_KEYSTORE:-build/test.jks}"
export FLOW_PASSWORD="${FLOW_PASSWORD:-android}"
if [[ ! -f "$store" ]]; then
    keytool -genkeypair -keystore "$store" -keyalg RSA -keysize 3072 -validity 10000 -alias flow -dname "CN=FlowKey Local Test" -storepass:env FLOW_PASSWORD
fi
out="build/FlowKey-$abi.apk"
apksigner sign --ks "$store" --ks-pass env:FLOW_PASSWORD --v4-signing-enabled false --out "$out" build/aligned.apk
apksigner verify --verbose "$out"
ls -lh "$out"
