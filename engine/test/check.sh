#!/usr/bin/env bash
# Checks a bundle's licence and page size, and lists what it needs from Android. usage: check.sh BUNDLE
set -euo pipefail
R="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
T="$(mktemp)"; trap 'rm -f "$T"' EXIT
for f in "$1"/libav*.so "$1"/libsw*.so; do
  strings "$f" > "$T"
  if grep -qE -- '--enable-(gpl|nonfree|version3)' "$T"; then echo "wrong licence options: $f"; exit 1; fi
  grep -qE 'LGPL version 2.1 or later' "$T" || { echo "no LGPL licence text: $f"; exit 1; }
done
echo "licence: LGPL 2.1 or later"
for f in "$1"/*; do
  [ -f "$f" ] || continue
  "$R" -lW "$f" > "$T"; awk '$1=="LOAD" && $NF!="0x4000" {bad=1} END {exit bad}' "$T" || { echo "not 16 KB pages: $f"; exit 1; }
  "$R" -dW "$f" | sed -n 's/.*Shared library: \[\(.*\)\]/\1/p'
done | sort | uniq -c
ls -l "$1"
