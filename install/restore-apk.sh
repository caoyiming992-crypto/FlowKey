#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
file=FlowKey-0.4-arm64.apk
read -r expected name < SHA256SUMS.txt
[[ "$name" = "$file" && "$expected" =~ ^[a-f0-9]{64}$ ]] || { echo '校验文件格式错误。' >&2; exit 1; }
check() {
    local actual
    if command -v sha256sum >/dev/null; then
        actual=$(sha256sum "$1") || return 1
    else
        actual=$(shasum -a 256 "$1") || return 1
    fi
    [[ "${actual%% *}" = "$expected" ]]
}
if [[ -e "$file" ]]; then
    check "$file" || { echo '现有 APK 校验不符，请先将它改名再试。' >&2; exit 1; }
else
    tmp=$(mktemp "$file.tmp.XXXXXXXX")
    trap 'rm -f "$tmp"' EXIT
    cat "$file".001 "$file".002 "$file".003 > "$tmp"
    check "$tmp" || { echo 'APK 校验失败，请重新下载完整的三个分卷。' >&2; exit 1; }
    mv "$tmp" "$file"
fi
echo "SHA-256 校验通过，安装包位于 $PWD/$file"
