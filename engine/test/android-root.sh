#!/usr/bin/env bash
# Runs the Android build on Google's own Android 16 system files, without an emulator: a chroot
# with the real linker, libc and system libraries. Needs Linux and root; on x86-64 also qemu-user
# with binfmt_misc. It has no GPU, video encoder, app sandbox or Java, so it proves none of those.
# ANDROID_CC is an arm64 C compiler, needed only when `cc` isn't one.
# usage: android-root.sh BUNDLE OUT [TERMUX_PREFIX]
#   BUNDLE: programs, libraries, films/ and fonts/.  OUT: results.
#   TERMUX_PREFIX: folder holding Termux's software Vulkan driver and loader; without it no frames.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$(cd "$HERE/../.." && pwd)"
BUNDLE="$(realpath "$1")"; mkdir -p "$2"; OUT="$(realpath "$2")"; TERMUX="${3:+$(realpath "$3")}"
W="${BLOODSHOT_ANDROID_ROOT:-$ROOT/work/android-root}"; mkdir -p "$W"/{img,apex/com.android.runtime,apex/com.android.i18n,data/t/tmp,lc,sys}
ZIP=arm64-v8a-36_r02.zip; SHA=c6194eb8ace128b174ea86b5fbc0c78204147123b3b5ce6d0e3d615a06ad31d1

if [ ! -f "$W/img/system.img" ]; then
  [ -f "$W/$ZIP" ] || curl -fsSL --retry 3 -o "$W/$ZIP" "https://dl.google.com/android/repository/sys-img/android/$ZIP"
  echo "$SHA  $W/$ZIP" | sha256sum -c --quiet -
  unzip -qo -j "$W/$ZIP" arm64-v8a/system.img -d "$W"
  python3 -I "$HERE/split-super.py" "$W/system.img" "$W/img" system
  rm -f "$W/system.img" "$W/$ZIP"
  for a in runtime i18n; do
    debugfs -R "dump /system/apex/com.android.$a.apex $W/img/$a.apex" "$W/img/system.img" 2>/dev/null
    unzip -p "$W/img/$a.apex" apex_payload.img > "$W/img/$a.img"; rm "$W/img/$a.apex"
  done
fi

R="$W/sys"; made=()
cleanup() { local i; for ((i=${#made[@]}-1; i>=0; i--)); do umount "${made[i]}" || true; done; }
trap cleanup EXIT
m() { mount "$@"; made+=("${@: -1}"); }
m -o ro,loop "$W/img/system.img" "$R"
m --bind "$W/apex" "$R/apex"
m -o ro,loop "$W/img/runtime.img" "$R/apex/com.android.runtime"
m -o ro,loop "$W/img/i18n.img" "$R/apex/com.android.i18n"
m --bind "$W/data" "$R/data"; m --bind "$W/lc" "$R/linkerconfig"; m --bind /dev "$R/dev"; m -t proc proc "$R/proc"
rm -rf "$W/data/t"; mkdir -p "$W/data/t/tmp"; cp -R "$BUNDLE/." "$W/data/t/"; cp "$HERE/on-android.sh" "$W/data/t/"
if [ -n "$TERMUX" ]; then
  mkdir -p "$W/data/data/com.termux/files/usr"; m --bind "$TERMUX" "$R/data/data/com.termux/files/usr"
  # Android's own libraries expect Android-only functions that the desktop-style loader lacks, so a
  # small libvulkan.so supplies those as stubs and passes everything else on to that loader.
  L="$(readelf -d "$(realpath "$TERMUX/lib/libvulkan.so")" | sed -n 's/.*SONAME.*\[\(.*\)\]/\1/p')"
  [ "$L" = libvulkan.so.1 ] || { echo "unexpected Vulkan loader name: $L" >&2; exit 1; }
  cp -L "$TERMUX/lib/libvulkan.so" "$W/data/t/$L"
  debugfs -R "dump /system/lib64/libvulkan.so $W/img/libvulkan.so" "$W/img/system.img" 2>/dev/null
  funcs() { nm -D --defined-only "$1" | awk '$2 ~ /[TW]/{sub(/@.*/,"",$3); print $3}' | sort -u; }
  comm -23 <(funcs "$W/img/libvulkan.so") <(funcs "$W/data/t/$L") | awk '{print "long " $1 "(void) { return 0; }"}' > "$W/img/vulkan.c"
  echo "stubbed Android-only Vulkan functions: $(wc -l < "$W/img/vulkan.c")"
  ${ANDROID_CC:-cc} -shared -fPIC -nostdlib -w -fno-builtin -Wl,-soname,libvulkan.so -Wl,--no-as-needed "$W/img/vulkan.c" "$W/data/t/$L" -o "$W/data/t/libvulkan.so"
fi
# wgpu also starts OpenGL ES, and Android's libEGL aborts the program when the system has no GPU
# driver at all. Phones have one. Here a stand-in answers "no display" so that Vulkan gets its turn.
debugfs -R "dump /system/lib64/libEGL.so $W/img/libEGL.so" "$W/img/system.img" 2>/dev/null
nm -D --defined-only "$W/img/libEGL.so" | awk '$2=="T"{sub(/@.*/,"",$3); print "long " $3 "(void) { return " ($3=="eglGetError" ? "0x3001" : "0") "; }"}' > "$W/img/egl.c"
${ANDROID_CC:-cc} -shared -fPIC -nostdlib -w -fno-builtin -Wl,-soname,libEGL.so "$W/img/egl.c" -o "$W/data/t/libEGL.so"
cat > "$W/lc/ld.config.txt" <<'CONF'
dir.all = /system/bin
dir.all = /data
[all]
namespace.default.isolated = false
namespace.default.search.paths = /data/t:/system/lib64:/apex/com.android.runtime/lib64/bionic:/apex/com.android.runtime/lib64:/apex/com.android.i18n/lib64
CONF
rc=0; env -i ${TERMUX:+GPU=1} "$(command -v chroot)" "$R" /system/bin/sh /data/t/on-android.sh || rc=$?
cp -R "$W/data/t/out/." "$OUT/"
exit $rc
