#!/usr/bin/env bash
# T003: cross-build the renderer's C libraries for android-arm64 with the NDK.
# usage: ANDROID_NDK_HOME=... engine/deps/build.sh [prefix]     (default: work/android/prefix)
#
# Static, position independent, API 31. Linkers must pass -Wl,-z,max-page-size=16384 (NDK 28+
# does so by default). Every source is pinned by SHA-256 below and listed in engine/versions.lock.
# LGPL parts (Cairo, FriBidi, libexif) are static here for the feasibility stage only: ship them
# as shared libraries, or with relinkable objects, before any release.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PREFIX="${1:-$ROOT/work/android/prefix}"
API=31
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}"
BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
DL="$ROOT/work/android/dl"; SRC="$ROOT/work/android/src"; LOG="$ROOT/work/android/log"
mkdir -p "$PREFIX/lib/pkgconfig" "$PREFIX/include" "$DL" "$SRC" "$LOG"
JOBS="${JOBS:-$(nproc)}"
UB=https://archive.ubuntu.com/ubuntu/pool/main

fetch() { # fetch <name> <sha256> <url>   -> unpacked, clean, in $SRC/<name>
  local f="$DL/$1-$(basename "$3")"
  [ -f "$f" ] || curl -fsSL --retry 3 -o "$f" "$3"
  if [ "$2" = "?" ]; then echo "PIN $1 $(sha256sum "$f" | cut -d' ' -f1)" >&2
  else echo "$2  $f" | sha256sum -c --quiet - || { echo "checksum mismatch: $1" >&2; exit 1; }; fi
  rm -rf "${SRC:?}/$1"; mkdir -p "$SRC/$1"; tar -xf "$f" -C "$SRC/$1" --strip-components=1
}
run() { # run <name> <command...>: quiet unless it fails
  local n="$1"; shift
  "$@" >> "$LOG/$n.log" 2>&1 || { echo "FAILED: $n ($*)" >&2; tail -n 30 "$LOG/$n.log" >&2; exit 1; }
}
have() { [ -f "$PREFIX/.done-$1" ] && { echo "cached  $1"; return 0; }; : > "$LOG/${1%%-*}.log"; return 1; }
mark() { touch "$PREFIX/.done-$1"; echo "built   $1"; }

cat > "$PREFIX/cross.ini" <<INI
[binaries]
c = '$BIN/aarch64-linux-android$API-clang'
cpp = '$BIN/aarch64-linux-android$API-clang++'
ar = '$BIN/llvm-ar'
strip = '$BIN/llvm-strip'
pkg-config = 'pkg-config'
[properties]
pkg_config_libdir = '$PREFIX/lib/pkgconfig'
ipc_rmid_deferred_release = false
[built-in options]
c_args = ['-I$PREFIX/include']
cpp_args = ['-I$PREFIX/include']
c_link_args = ['-L$PREFIX/lib']
[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
INI

meson_lib() { # meson_lib <name> <options...>
  local n="$1"; shift
  run "$n" meson setup "$SRC/$n/_b" "$SRC/$n" --cross-file "$PREFIX/cross.ini" --prefix "$PREFIX" --libdir lib \
    --default-library static --buildtype release -Db_staticpic=true --wrap-mode nofallback "$@"
  run "$n" ninja -C "$SRC/$n/_b" -j "$JOBS" install
}
cmake_lib() { # cmake_lib <name> <source-subdir> <options...>
  local n="$1" s="$2"; shift 2
  run "$n" cmake -S "$SRC/$n/$s" -B "$SRC/$n/_b" -G Ninja -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-$API -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$PREFIX" \
    -DCMAKE_FIND_ROOT_PATH="$PREFIX" -DBUILD_SHARED_LIBS=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON "$@"
  run "$n" cmake --build "$SRC/$n/_b" -j "$JOBS" --target install
}

# zlib comes from the NDK. Its pkg-config file does not, and several builds ask for one.
printf 'Name: zlib\nDescription: NDK zlib\nVersion: 1.3.1\nLibs: -lz\nCflags:\n' > "$PREFIX/lib/pkgconfig/zlib.pc"

have png || { fetch png 2540302a1844ad2b2b501977abecfa850f265f97b78f065a712ab4074a89f5b5 https://github.com/pnggroup/libpng/archive/refs/tags/v1.6.59.tar.gz
  cmake_lib png . -DPNG_SHARED=OFF -DPNG_TESTS=OFF -DPNG_TOOLS=OFF; mark png; }
have expat || { fetch expat 4b85df712560046e50a272887c0d558ad0c58528dd49fd40cae3630993d4e813 https://github.com/libexpat/libexpat/archive/refs/tags/R_2_11_0.tar.gz
  cmake_lib expat expat -DEXPAT_BUILD_TOOLS=OFF -DEXPAT_BUILD_EXAMPLES=OFF -DEXPAT_BUILD_TESTS=OFF -DEXPAT_BUILD_DOCS=OFF; mark expat; }
have freetype || { fetch freetype 87c7f1f8699b91e89f773f7dcfa505b044e1dae67f62a55d4e29c3afdcac4fb8 https://github.com/freetype/freetype/archive/refs/tags/VER-2-15-0.tar.gz
  meson_lib freetype -Dpng=enabled -Dzlib=system -Dharfbuzz=disabled -Dbrotli=disabled -Dbzip2=disabled -Dtests=disabled; mark freetype; }
have harfbuzz || { fetch harfbuzz 4e0a74d85b38a5ade5e4556e00d07fbfb9fa6b0ef24816949d46518fea89e2df https://github.com/harfbuzz/harfbuzz/archive/refs/tags/15.2.0.tar.gz
  meson_lib harfbuzz -Dfreetype=enabled -Dglib=disabled -Dgobject=disabled -Dcairo=disabled -Dicu=disabled \
    -Dtests=disabled -Ddocs=disabled -Dutilities=disabled; mark harfbuzz; }
have fribidi || { fetch fribidi 01f15887e32a9d84503121e2da031f166ac07ca8e0c350aef2dbbeaad0f75b1d https://github.com/fribidi/fribidi/archive/refs/tags/v1.0.18.tar.gz
  meson_lib fribidi -Dtests=false -Ddocs=false -Dbin=false; mark fribidi; }
have fontconfig || { fetch fontconfig 63a0658d0e06e0fa886106452b58ef04f21f58202ea02a94c39de0d3335d7c0e $UB/f/fontconfig/fontconfig_2.15.0.orig.tar.xz
  # Its config belongs in /system/etc on the phone, so install into a scratch root, not this computer's.
  DESTDIR="$SRC/fontconfig/_root" meson_lib fontconfig -Ddoc=disabled -Dtests=disabled -Dtools=disabled -Dcache-build=disabled -Dnls=disabled \
    --sysconfdir /system/etc --localstatedir /data/local/tmp
  cp -R "$SRC/fontconfig/_root$PREFIX/." "$PREFIX/"; mark fontconfig; }
have pixman || { fetch pixman ea1480efada2fd948bc75366f7c349e1c96d3297d09a3fe62626e38e234a625e $UB/p/pixman/pixman_0.42.2.orig.tar.gz
  # The old arm64 assembly doesn't build with current Clang; Cairo only draws small masks here.
  meson_lib pixman -Da64-neon=disabled -Dtests=disabled -Dgtk=disabled -Dlibpng=disabled -Dopenmp=disabled -Dcpu-features-path=; mark pixman; }
have cairo || { fetch cairo 243a0736b978a33dee29f9cca7521733b78a65b5418206fef7bd1c3d4cf10b64 $UB/c/cairo/cairo_1.18.0.orig.tar.xz
  sed -i "/^subdir('util')/d" "$SRC/cairo/meson.build"  # debugging tools that need glibc's backtrace
  meson_lib cairo -Dfreetype=enabled -Dfontconfig=enabled -Dpng=enabled -Dzlib=enabled -Dxlib=disabled -Dxcb=disabled \
    -Dquartz=disabled -Dtee=disabled -Dtests=disabled -Dglib=disabled -Dspectre=disabled -Dsymbol-lookup=disabled -Dgtk_doc=false; mark cairo; }
have exif || { fetch exif 4a055ed6575e61ca46c3172be3c753cc16c9becd0f99ec71d58dd0e471476c0c https://github.com/libexif/libexif/releases/download/v0.6.26/libexif-0.6.26.tar.xz
  ( cd "$SRC/exif" && run exif ./configure --host=aarch64-linux-android --prefix="$PREFIX" --disable-shared --enable-static \
      --with-pic --disable-nls --disable-docs CC="$BIN/aarch64-linux-android$API-clang" AR="$BIN/llvm-ar" RANLIB="$BIN/llvm-ranlib" \
    && run exif make -j "$JOBS" install ); mark exif; }
have glu || { fetch glu 24effdfb952453cc00e275e1c82ca9787506aba0282145fff054498e60e19a65 $UB/libg/libglu/libglu_9.0.2.orig.tar.gz
  # The engine uses only GLU's polygon tessellator, which makes no OpenGL calls. Build just that,
  # against the desktop GL headers from Mesa (Android has none).
  mkdir -p "$PREFIX/include/GL" "$PREFIX/include/KHR" "$SRC/glu/_b"
  cp "$SRC/glu/include/GL/glu.h" "$PREFIX/include/GL/"
  for h in GL/gl.h GL/glext.h KHR/khrplatform.h; do cp "${GL_HEADERS:-/usr/include}/$h" "$PREFIX/include/$h"; done
  for c in "$SRC"/glu/src/libtess/*.c; do case "$c" in */priorityq-heap.c) continue;; esac  # included by priorityq.c
    run glu "$BIN/aarch64-linux-android$API-clang" -c -O2 -fPIC -I"$PREFIX/include" -I"$SRC/glu/src/include" "$c" -o "$SRC/glu/_b/$(basename "$c" .c).o"; done
  rm -f "$PREFIX/lib/libGLU.a"; run glu "$BIN/llvm-ar" rcs "$PREFIX/lib/libGLU.a" "$SRC"/glu/_b/*.o; mark glu; }
have zimg || { fetch zimg be89390f13a5c9b2388ce0f44a5e89364a20c1c57ce46d382b1fcc3967057577 https://github.com/sekrit-twc/zimg/archive/refs/tags/release-3.0.6.tar.gz
  ( cd "$SRC/zimg" && run zimg ./autogen.sh && run zimg ./configure --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static --with-pic CC="$BIN/aarch64-linux-android$API-clang" CXX="$BIN/aarch64-linux-android$API-clang++" \
      AR="$BIN/llvm-ar" RANLIB="$BIN/llvm-ranlib" && run zimg make -j "$JOBS" install )
  sed -i "s/^Libs:.*/Libs: -L\${libdir} -lzimg -lc++_static -lc++abi -lm/" "$PREFIX/lib/pkgconfig/zimg.pc"; mark zimg; }
have desktop || { mkdir -p "$SRC/desktop"
  # The engine's offscreen GPU path lives in its Linux desktop shell, which only compiles when the
  # Wayland, XCB and xkbcommon headers exist. Android has no such desktop, so use the headers and
  # link stand-ins that name themselves and abort. Offscreen rendering must never call them.
  # Needs the host packages libwayland-dev libxcb1-dev libxkbcommon-dev for headers and symbol names.
  H="${GL_HEADERS:-/usr/include}"; HL="$(dirname "$(gcc -print-file-name=libwayland-client.so)")"
  cp "$H"/wayland-*.h "$PREFIX/include/"; rm -f "$PREFIX/include"/wayland-{server,egl,cursor}*.h
  mkdir -p "$PREFIX/include/xcb"; cp "$H"/xcb/{xcb,xcbext,xproto,bigreq,xc_misc}.h "$PREFIX/include/xcb/"; cp -r "$H/xkbcommon" "$PREFIX/include/"
  for l in wayland-client xcb xkbcommon; do
    { printf '#include <stdio.h>\n#include <stdlib.h>\n'
      nm -D --defined-only "$HL/lib$l.so" | sed 's/@.*//' | awk '
        $2=="T" && $3=="xkb_context_new" {print "void *xkb_context_new(int f) { (void)f; return NULL; }"; next}  # opened, never used, offscreen
        $2=="T" && /^[^ ]* T xkb_.*_unref$/ {printf "void %s(void *p) { (void)p; }\n",$3; next}
        $2=="T" {printf "void %s(void) { fputs(\"bloodshot: desktop call %s on Android\\n\", stderr); abort(); }\n",$3,$3}
        $2 ~ /[DRB]/ && $3 !~ /^_/ {printf "const void *const %s[8] = {0};\n",$3}'; } > "$SRC/desktop/$l.c"
    run desktop "$BIN/aarch64-linux-android$API-clang" -c -O2 -fPIC -ffunction-sections -fno-builtin "$SRC/desktop/$l.c" -o "$SRC/desktop/$l.o"
    rm -f "$PREFIX/lib/lib$l.a"; run desktop "$BIN/llvm-ar" rcs "$PREFIX/lib/lib$l.a" "$SRC/desktop/$l.o"
  done; mark desktop; }
echo "done: $PREFIX"
