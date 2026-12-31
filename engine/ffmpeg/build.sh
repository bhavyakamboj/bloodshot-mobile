#!/usr/bin/env bash
# T004: LGPL-only FFmpeg for android-arm64, with MediaCodec. Run engine/deps/build.sh first.
# usage: ANDROID_NDK_HOME=... engine/ffmpeg/build.sh [prefix]
#
# The engine needs FFmpeg 8 or newer: when it adds sound it stream-copies the picture and checks
# FFmpeg's frame count, which FFmpeg 6 reports as 0 for copied streams.
# Extra configure options can be passed in FFMPEG_EXTRA; the licence check still applies.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PREFIX="${1:-$ROOT/work/android/prefix}"
API=31 VER=n8.1.4 SHA=accaca88bdcfa2ee534ab8fbd49c8d6ec204067f203e4113e02dc9c8cb8446b0
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}"
BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
W="$ROOT/work/android"; F="$W/dl/ffmpeg-$VER.tar.gz"; S="$W/src/ffmpeg"; L="$W/log/ffmpeg.log"
mkdir -p "$W/dl" "$W/log"
[ -f "$PREFIX/lib/pkgconfig/zimg.pc" ] || { echo "run engine/deps/build.sh first" >&2; exit 1; }
[ -f "$F" ] || curl -fsSL --retry 3 -o "$F" "https://github.com/FFmpeg/FFmpeg/archive/refs/tags/$VER.tar.gz"
echo "$SHA  $F" | sha256sum -c --quiet - || { echo "checksum mismatch: ffmpeg" >&2; exit 1; }
rm -rf "$S"; mkdir -p "$S"; tar -xf "$F" -C "$S" --strip-components=1
# Programs and libraries look for each other in their own folder. A linker response file keeps
# $ORIGIN safe from the several rounds of shell and make quoting.
echo '-rpath=$ORIGIN' > "$W/rpath.rsp"
cd "$S"; echo "${VER#n}" > VERSION  # otherwise it reports this repository's commit
# shellcheck disable=SC2086
PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig" ./configure --prefix="$PREFIX" --target-os=android --arch=aarch64 --cpu=armv8-a \
  --enable-cross-compile --cc="$BIN/aarch64-linux-android$API-clang" --cxx="$BIN/aarch64-linux-android$API-clang++" \
  --ar="$BIN/llvm-ar" --nm="$BIN/llvm-nm" --ranlib="$BIN/llvm-ranlib" --strip="$BIN/llvm-strip" --pkg-config=pkg-config \
  --enable-shared --disable-static --enable-pic --disable-doc --disable-ffplay --disable-network --disable-autodetect \
  --enable-zlib --enable-jni --enable-mediacodec --enable-libzimg --disable-vulkan --disable-indevs --enable-indev=lavfi --disable-outdevs \
  --extra-ldflags="-Wl,-z,max-page-size=16384 -Wl,@$W/rpath.rsp" ${FFMPEG_EXTRA:-} > "$L" 2>&1 \
  || { tail -n 20 "$L" ffbuild/config.log >&2; exit 1; }
# Licence gate: stop if anything GPL, version 3 or non-free is enabled.
bad="$(grep -E '^#define CONFIG_(GPL|NONFREE|VERSION3|GPLV3|LGPLV3|LIBX264|LIBX265|LIBXVID|LIBFDK_AAC) 1$' config.h || true)"
[ -z "$bad" ] || { printf 'licence check failed:\n%s\n' "$bad" >&2; exit 1; }
for need in H264_MEDIACODEC_ENCODER HEVC_MEDIACODEC_ENCODER ZSCALE_FILTER AAC_ENCODER LAVFI_INDEV; do
  grep -q "^#define CONFIG_$need 1$" config_components.h || { echo "missing $need" >&2; exit 1; }
done
make -j "${JOBS:-$(nproc)}" >> "$L" 2>&1 || { tail -n 30 "$L" >&2; exit 1; }
make install >> "$L" 2>&1
grep '^License' "$L"; "$BIN/llvm-strip" "$PREFIX/bin/ffmpeg" "$PREFIX/bin/ffprobe" "$PREFIX"/lib/lib{av,sw}*.so
for f in "$PREFIX/bin/ffmpeg" "$PREFIX/lib/libavcodec.so"; do
  "$BIN/llvm-readelf" -d "$f" | grep -qF '[$ORIGIN]' || { echo "$f: wrong library path" >&2; exit 1; }
done
ls -l "$PREFIX/bin/ffmpeg" "$PREFIX/bin/ffprobe" "$PREFIX"/lib/lib{av,sw}*.so
