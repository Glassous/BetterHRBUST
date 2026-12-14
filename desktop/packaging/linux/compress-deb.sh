#!/usr/bin/env bash
# Preserve mygo's control archive, file modes, paths and links byte-for-byte.
set -euo pipefail
src=$(realpath "$1")
out=$(realpath -m "$2")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
# Fail visibly if a future packager adds members (e.g. signatures).
[[ $(ar t "$src") == $'debian-binary\ncontrol.tar.gz\ndata.tar.gz' ]] || {
    echo "Unexpected DEB members in $src" >&2
    exit 1
}
ar x "$src"
gzip -dc data.tar.gz | xz -T1 -9e > data.tar.xz
ar rcD result.deb debian-binary control.tar.gz data.tar.xz
cmp <(gzip -dc data.tar.gz) <(xz -dc data.tar.xz)
mv result.deb "$out"
