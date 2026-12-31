#!/usr/bin/env bash
# Puts a checked bundle into the test app. usage: app-files.sh BUNDLE   (after bundle.sh and check.sh)
# Android only unpacks files named lib*.so, so the programs get such names too.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"; B="$1"; M="$ROOT/studio/app/src/main"; L="$M/jniLibs/arm64-v8a"; A="$M/assets"
rm -rf "$L" "$A"; mkdir -p "$L" "$A"/{films,refs,fonts}
cp "$B"/lib*.so "$L/"
for p in project project_render ffmpeg ffprobe; do cp "$B/$p" "$L/lib$p.so"; done
cp "$B/render-client" "$L/librender_client.so"
cp "$B"/films/* "$A/films/"; cp "$B"/fonts/* "$A/fonts/"; cp "$ROOT"/engine/golden/*-f48.png "$A/refs/"
chmod 755 "$L"/*; ls "$L"
