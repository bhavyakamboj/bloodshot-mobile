#!/usr/bin/env bash
# Collects the Android build and the test films. usage: bundle.sh OUT  (needs ffmpeg and fonts-noto-core)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"; A="$ROOT/work/android"; B="$1"; mkdir -p "$B"/{films,fonts}
cp "$A"/engine/{project,project_render,render-client,host-test,libbloodshot.so,libbloodshot_jni.so} "$B/"
cp "$A"/prefix/bin/{ffmpeg,ffprobe} "$A"/prefix/lib/lib{av,sw}*.so "$ROOT/deps/wgpu-29/lib/libwgpu_native.so" "$B/"
cp "$ROOT"/engine/golden/*.json "$B/films/"
cp /usr/share/fonts/truetype/noto/NotoSans-{Regular,Bold}.ttf "$B/fonts/"
ffmpeg -y -loglevel error -f lavfi -i testsrc2=size=1920x1080:rate=24:duration=4 -pix_fmt yuv420p "$B/films/input.mp4"
ffmpeg -y -loglevel error -f lavfi -i sine=frequency=220:sample_rate=48000:duration=4 -ac 2 "$B/films/music.wav"
