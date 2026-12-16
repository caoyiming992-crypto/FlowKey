#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
base=${1:-.}
mode=${2:-typing}
classes=$(mktemp -d build/perf.XXXXXX)
cp="$classes:cache/ort-linux.jar"
draft="$base/src/dev/flowkey/Draft.java"
# Version 0.2 performed the same phrase check and a fresh decode per style.
if [[ ! -f "$draft" ]]; then draft=tests/LegacyDraft.java; fi
javac -encoding UTF-8 -cp "$cp" -d "$classes" "$base"/src/dev/flowkey/{Pinyin,WordIndex,Marian,Tone}.java "$draft" tests/Performance.java
java -Xms128m -Xmx512m -cp "$cp" dev.flowkey.Performance "$base/build/assets" "$mode"
