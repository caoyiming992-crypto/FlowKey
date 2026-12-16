#!/usr/bin/env bash
# Rebuild Flow locally on Linux or WSL2, without changing the system SDK or JDK.
set -euo pipefail
cd "$(dirname "$0")"
[[ "$(uname -s)/$(uname -m)" = Linux/x86_64 ]] || { echo 'Requires x86_64 Linux or WSL2'; exit 1; }
for tool in python3 curl unzip zip tar sha256sum; do
    command -v "$tool" >/dev/null || { echo "Missing $tool"; exit 1; }
done
python3 -c 'import sys; assert sys.version_info[:2] in [(3,11),(3,12)], "Use Python 3.11 or 3.12"'
envdir="$PWD/.local-build"
mkdir -p "$envdir/downloads" "$envdir/sdk/platforms" "$envdir/sdk/build-tools"
fetch() {
    local dest="$envdir/downloads/$1" url="$2" hash="$3"
    if [[ ! -f "$dest" ]]; then
        curl -fLsS --proto '=https' --proto-redir '=https' --retry 3 "$url" -o "$dest.part"
        printf '%s  %s\n' "$hash" "$dest.part" | sha256sum -c -
        mv "$dest.part" "$dest"
    else
        printf '%s  %s\n' "$hash" "$dest" | sha256sum -c -
    fi
}
if [[ ! -x "$envdir/jdk/bin/javac" ]]; then
    fetch jdk.tgz https://corretto.aws/downloads/resources/21.0.13.1.2/amazon-corretto-21.0.13.1.2-linux-x64.tar.gz 2aaa2a9a43143b20ff0b28c8d0da27407b97dc40b160d9a2f60a26965815e948
    stage=$(mktemp -d "$envdir/jdk.XXXXXX")
    tar -xzf "$envdir/downloads/jdk.tgz" -C "$stage" --strip-components=1
    mv "$stage" "$envdir/jdk"
fi
export JAVA_HOME="$envdir/jdk" ANDROID_HOME="$envdir/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
if [[ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ]]; then
    fetch platform.zip https://dl.google.com/android/repository/platform-35_r02.zip 0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0
    unzip -qo "$envdir/downloads/platform.zip" -d "$ANDROID_HOME/platforms"
fi
if [[ ! -x "$ANDROID_HOME/build-tools/35.0.0/aapt2" ]]; then
    fetch build.zip https://dl.google.com/android/repository/build-tools_r35_linux.zip bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88
    unzip -qo "$envdir/downloads/build.zip" -d "$ANDROID_HOME/build-tools"
    mv "$ANDROID_HOME/build-tools/android-15" "$ANDROID_HOME/build-tools/35.0.0"
fi
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/35.0.0:$PATH"
if [[ ! -x "$envdir/python/bin/python" ]]; then python3 -m venv "$envdir/python"; fi
source "$envdir/python/bin/activate"
lock=$(sha256sum tools/requirements.{txt,lock})
if [[ ! -f "$envdir/packages" || "$(cat "$envdir/packages")" != "$lock" ]]; then
    python -m pip install --only-binary=:all: -r tools/requirements.lock
    python -m pip check
    printf '%s\n' "$lock" > "$envdir/packages"
fi
bash build.sh arm64-v8a
if [[ "${1-}" == --test ]]; then
    bash tests/host.sh
    python3 tests/decoder_test.py
fi
