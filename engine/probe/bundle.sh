#!/usr/bin/env bash
# M0 probe: collect the engine, FFmpeg and every library they need into one flat folder an ordinary
# Android app can carry. Runs in Termux after s1-termux.sh. usage: bundle.sh <s1-output> <bundle>
#
# Android only unpacks files named lib*.so, and system libraries share names with some of ours
# (libcrypto, libxml2, libz ...). So every bundled library is renamed libbs_*.so and found through
# $ORIGIN, with no LD_LIBRARY_PATH. TEST ONLY: Termux's FFmpeg is GPL (x264/x265), so this bundle
# must not ship in the product; T003/T004 replace it.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
S1="$1"; B="$2"; L="$B/jniLibs/arm64-v8a"; A="$B/assets"
rm -rf "$B"; mkdir -p "$L" "$A/films" "$A/refs" "$A/fonts"
SEARCH=("$ROOT/deps/wgpu-29/lib" "$PREFIX/lib")
# Provided by Android itself; never bundle Termux's stubs of these.
SYSTEM=" libc.so libm.so libdl.so liblog.so libandroid.so libmediandk.so libvulkan.so libOpenSLES.so "

needed() { patchelf --print-needed "$1"; }
newname() { local n="${1#lib}"; n="${n//.so/}"; printf 'libbs_%s.so' "${n//[^A-Za-z0-9_]/_}"; }

declare -A SRC=()
add() { # collect the libraries $1 needs, recursively
  local n d p
  for n in $(needed "$1"); do
    [[ "$SYSTEM" == *" $n "* || -n "${SRC[$n]:-}" ]] && continue
    p=""; for d in "${SEARCH[@]}"; do [ -e "$d/$n" ] && { p="$d/$n"; break; }; done
    [ -n "$p" ] || { echo "bundle: $n (needed by $1) not found" >&2; exit 1; }
    SRC[$n]="$p"; add "$p"
  done
}
cp "$ROOT/upstream/target/project" "$L/libproject.so"
cp "$ROOT/upstream/target/project_render" "$L/libproject_render.so"
cp "$PREFIX/bin/ffmpeg" "$L/libffmpeg.so"; cp "$PREFIX/bin/ffprobe" "$L/libffprobe.so"
clang -O2 -Wall -Werror -o "$L/libffmpeg_mc.so" "$ROOT/engine/probe/ffmpeg-mediacodec.c"
for f in "$L"/*.so; do add "$f"; done
clang -O2 -Wall -Werror -shared -fPIC -Wl,-soname,libbs_archfix.so -o "$L/libbs_archfix.so" "$ROOT/engine/probe/archfix.c"
for n in "${!SRC[@]}"; do cp -L "${SRC[$n]}" "$L/$(newname "$n")"; done
[ "$(ls "$L" | wc -l)" = "$(( ${#SRC[@]} + 6 ))" ] || { echo "bundle: two libraries got the same name" >&2; exit 1; }
chmod 755 "$L"/*.so
fix() {
  local f="$1" n args=(--set-rpath '$ORIGIN')
  [[ "$(basename "$f")" == libbs_* ]] && args+=(--set-soname "$(basename "$f")")
  for n in $(needed "$f"); do [ -n "${SRC[$n]:-}" ] && args+=(--replace-needed "$n" "$(newname "$n")"); done
  patchelf "${args[@]}" "$f"
}
for f in "$L"/*.so; do fix "$f"; done
# First in the search order, so it answers before Android's C library.
for f in libproject.so libproject_render.so; do
  patchelf --add-needed libbs_archfix.so "$L/$f"
  [ "$(needed "$L/$f" | head -1)" = libbs_archfix.so ] || { echo "bundle: archfix is not first in $f" >&2; exit 1; }
done
for f in "$L"/*.so; do for n in $(needed "$f"); do
  [[ "$SYSTEM" == *" $n "* || -e "$L/$n" ]] || { echo "bundle: $(basename "$f") still needs $n" >&2; exit 1; }
done; done

cp "$S1"/films/0?-*.json "$S1"/films/input.mp4 "$S1"/films/music.wav "$A/films/"
cp "$S1"/films/*-f48.png "$A/refs/"
cp "$PREFIX"/share/fonts/TTF/DejaVuSans.ttf "$PREFIX"/share/fonts/TTF/DejaVuSans-Bold.ttf "$A/fonts/"
echo "bundle: ${#SRC[@]} libraries, $(du -sh "$B" | cut -f1)"
