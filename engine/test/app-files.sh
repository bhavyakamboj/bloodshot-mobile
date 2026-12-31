#!/usr/bin/env bash
# Puts a checked bundle into the studio's modules: engine and fonts into render, sample films into the M0 test app. usage: app-files.sh BUNDLE   (after bundle.sh and check.sh)
# Android only unpacks files named lib*.so, so the programs get such names too.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"; B="$1"; R="$ROOT/studio/render/src/main"; L="$R/jniLibs/arm64-v8a"; F="$R/assets/fonts"; A="$ROOT/studio/m0/src/main/assets"
rm -rf "$L" "$F" "$A"; mkdir -p "$L" "$F" "$A"/{films,refs}
cp "$B"/lib*.so "$L/"
for p in project project_render ffmpeg ffprobe; do cp "$B/$p" "$L/lib$p.so"; done
cp "$B/render-client" "$L/librender_client.so"
cp "$B"/films/* "$A/films/"; cp "$B"/fonts/* "$F/"; cp "$ROOT"/engine/golden/*-f48.png "$A/refs/"
chmod 755 "$L"/*; ls "$L"
