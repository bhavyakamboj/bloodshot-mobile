#!/usr/bin/env bash
# T007: build the timeline tool and renderer, as programs and as one library, for android-arm64 on a Linux x86-64 computer, with
# the official Blood compiler and the NDK. No Termux and no third-party compiler.
# Needs engine/deps/build.sh and engine/ffmpeg/build.sh first. Output: work/android/engine/
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; U="$ROOT/upstream"; OUT="$ROOT/work/android/engine"
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}"
REF=d4907bcc55dc0484dc63fcafeaeab30393fe9495
WGPU_SHA=721741f1b05a20c1738166bedf7a5efb2ba4b382da689526d3fc33de22bdd573
mkdir -p "$OUT" "$U"; printf '%s\n' "$ANDROID_NDK_HOME" > "$ROOT/work/android/ndk-path"
if [ "$(git -C "$U" rev-parse HEAD 2>/dev/null || true)" != "$REF" ] || [ ! -e "$U/.git" ]; then
  git -C "$U" init -q; git -C "$U" fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$REF"
  git -C "$U" checkout -q --detach "$REF"
fi
[ -f "$U/pkg/ui/package.blood" ] || (cd "$U" && bash scripts/install-toolchain.sh)
bash "$ROOT/scripts/apply-patches.sh" "$U"
if [ ! -f "$ROOT/deps/wgpu-29/include/webgpu/webgpu.h" ]; then
  Z="$ROOT/work/android/dl/wgpu-android-29.0.1.1.zip"; mkdir -p "$(dirname "$Z")"
  curl -fsSL --retry 3 -o "$Z" https://github.com/gfx-rs/wgpu-native/releases/download/v29.0.1.1/wgpu-android-aarch64-release.zip
  echo "$WGPU_SHA  $Z" | sha256sum -c --quiet -
  mkdir -p "$ROOT/deps/wgpu-29"; unzip -qo "$Z" -d "$ROOT/deps/wgpu-29"
fi
rm -f "$ROOT/deps/wgpu-29/lib/libwgpu_native.a"  # keep one shared copy
TC="$U/.toolchain/blood-0.0.26-5e39bf1df"
export XDG_CACHE_HOME="$ROOT/work/android/cache"  # Blood's shared cache misses changes in headers and in cc-ndk; delete this folder after changing either
export BLOOD_STD_STORE="$TC/bin/std-store" BLOOD_CC="$ROOT/engine/cc-ndk"
cd "$U"
"$TC/bin/blood" build --target android-arm64 bloodshot.project_cli.main -o "$OUT/project"
"$TC/bin/blood" build --target android-arm64 bloodshot.project_render.main -o "$OUT/project_render"
"$TC/bin/blood" build --target android-arm64 --emit cdylib --emit-header "$OUT/bloodshot_android.h" bloodshot.android_host -o "$OUT/libbloodshot.so"
CC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"; F=(--target=aarch64-linux-android31 -O2 -Wall -Wextra -Werror -Wl,-z,max-page-size=16384 -Wl,-rpath,'$ORIGIN')
"$CC" "${F[@]}" -shared -fPIC -I"$OUT" "$ROOT/engine/jni/bridge.c" -L"$OUT" -lbloodshot -Wl,--allow-shlib-undefined -Wl,-soname,libbloodshot_jni.so -o "$OUT/libbloodshot_jni.so"
"$CC" "${F[@]}" "$ROOT/engine/jni/render-client.c" -o "$OUT/render-client"
"$CC" "${F[@]}" "$ROOT/engine/jni/host-test.c" -ldl -o "$OUT/host-test"
ls -l "$OUT"
