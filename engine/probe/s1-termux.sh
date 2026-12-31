#!/usr/bin/env bash
# M0 spike S1, first half: does the timeline tool compile and run against bionic?
# Runs inside termux/termux-docker:aarch64. Uses a software Vulkan driver, so it says
# nothing about phone GPUs or speed. Every step is recorded; a failure doesn't stop later steps.
set -uo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${1:-$ROOT/work/s1}"; mkdir -p "$OUT/log"
U="$ROOT/upstream"; TC="$U/.toolchain/blood-0.0.26-5e39bf1df"
export BLOOD_STD_STORE="$TC/bin/std-store"
# The container has no /bin/sh, and Blood starts the C compiler with a reduced environment.
# Real phones have /bin/sh, so this shim belongs to the probe, not to android/cc-wrap.
export BLOOD_CC="$OUT/cc"
cat > "$BLOOD_CC" <<SHIM
#!$PREFIX/bin/sh
export PREFIX="$PREFIX" PATH="$PREFIX/bin"
exec "$PREFIX/bin/sh" "$ROOT/android/cc-wrap" "\$@"
SHIM
chmod 755 "$BLOOD_CC"
: > "$OUT/summary.tsv"

step() { # step <name> <timeout-s> <command...>
  local name="$1" limit="$2" t0=$SECONDS rc; shift 2
  timeout "$limit" "$@" > "$OUT/log/$name.log" 2>&1; rc=$?
  printf '%s\t%s\t%ss\n' "$name" "$([ $rc = 0 ] && echo PASS || echo "FAIL($rc)")" "$((SECONDS-t0))" | tee -a "$OUT/summary.tsv"
  [ $rc = 0 ] || tail -n 25 "$OUT/log/$name.log"
  return $rc
}

step setup 3000 bash "$ROOT/scripts/setup-termux.sh"
step build-film 3600 bash "$ROOT/android/build-film.sh" copper_relay   # control: known to work
step build-project 3600 env -C "$U" "$TC/bin/blood" build --target android-arm64 bloodshot.project_cli.main -o target/project
step build-project-render 3600 env -C "$U" "$TC/bin/blood" build --target android-arm64 bloodshot.project_render.main -o target/project_render

# Phones have these in /system/lib64; the container only has Termux's copies, which wgpu-native
# doesn't look for. Expose just those files, and only where the real one is missing.
mkdir -p "$OUT/stub"
for lib in libandroid.so libvulkan.so; do
  [ -e "/system/lib64/$lib" ] || ln -sf "$PREFIX/lib/$lib" "$OUT/stub/$lib"
done
export LD_LIBRARY_PATH="$OUT/stub"

P="$U/target/project"
export BLOODSHOT_PROJECT_RENDER="$U/target/project_render"
file "$P" "$BLOODSHOT_PROJECT_RENDER" > "$OUT/binaries.txt" 2>&1
ls -l "$P" "$BLOODSHOT_PROJECT_RENDER" >> "$OUT/binaries.txt" 2>&1

if [ ! -x "$P" ] || [ ! -x "$BLOODSHOT_PROJECT_RENDER" ]; then
  echo "timeline tool did not build; skipping the film steps"; exit 1
fi

W="$OUT/films"; mkdir -p "$W"; cp "$ROOT"/engine/golden/*.json "$W/"
step make-inputs 300 bash -c "cd '$W' && ffmpeg -y -loglevel error -f lavfi -i testsrc2=size=1920x1080:rate=24:duration=4 -pix_fmt yuv420p input.mp4 && ffmpeg -y -loglevel error -f lavfi -i sine=frequency=220:sample_rate=48000:duration=4 -ac 2 music.wav"
step schema 60 "$P" schema --index
film() {
  local f="$1" n
  n="$(basename "$f" .json)"
  step "validate-$n" 120 "$P" validate "$f"
  step "still-$n" 600 "$P" still "$f" --engine vulkan --at f48 -o "$W/$n-f48.png"
  step "range-$n" 1200 "$P" render "$f" --engine vulkan --codec h264 --from f24 --to f48 -o "$W/$n-range.mp4"
}
# Independent films; this checks correctness only, so sharing the CPU is fine.
for f in "$W"/0*.json; do film "$f" & done; wait
echo "== summary"; cat "$OUT/summary.tsv"
grep -q '^build-project-render.PASS' "$OUT/summary.tsv" && ! grep -q FAIL "$OUT/summary.tsv"
