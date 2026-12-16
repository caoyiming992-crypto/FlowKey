#!/usr/bin/env bash
set -eu
for file in build/assets/{pinyin.bin,english.bin,next.bin,pieces.bin,encoder.flow,decoder.flow,cn.zip} \
    build/{ort,vosk75,jna17}.aar.jar; do
    if [[ ! -s "$file" ]]; then exec python3 tools/prepare.py; fi
done
for src in tools/{prepare.py,indexes.py,decoder.py,Initials.java,expanded.txt.gz,common.txt,follows.txt} \
    src/dev/flowkey/WordIndex.java assets/english.txt; do
    if [[ "$src" -nt build/assets/pinyin.bin ]]; then exec python3 tools/prepare.py; fi
done
