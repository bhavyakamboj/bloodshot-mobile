#!/usr/bin/env bash
# Runs upstream's encoder tests, including the MediaCodec one from patches/0004, on Ubuntu 24.04 x86-64.
# With `project` it instead builds the timeline tool for this computer, work/host/project, which the studio's core tests need.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"; U="$ROOT/upstream"; H="$ROOT/work/host"; mkdir -p "$H/dl"
sudo apt-get update -qq
sudo apt-get install -y -qq clang-20 pkg-config ffmpeg fonts-noto-core lib{avcodec,avformat,swscale,cairo2,exif,fontconfig,freetype,fribidi,harfbuzz,png,wayland,xkbcommon,xkbcommon-x11,xcb1}-dev libglu1-mesa-dev mesa-vulkan-drivers libvulkan1 > /dev/null
REF="$(sed -n 's/^REF=//p' "$ROOT/engine/build.sh")"
if [ ! -e "$U/.git" ]; then
  git init -q "$U"; git -C "$U" fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$REF"; git -C "$U" checkout -q --detach "$REF"
fi
[ -f "$U/pkg/ui/package.blood" ] || (cd "$U" && bash scripts/install-toolchain.sh)
bash "$ROOT/scripts/apply-patches.sh" "$U"
Z="$H/dl/wgpu.zip"; [ -f "$Z" ] || curl -fsSL --retry 3 -o "$Z" https://github.com/gfx-rs/wgpu-native/releases/download/v29.0.1.1/wgpu-linux-x86_64-release.zip
echo "95a4d90c071005a98d03eab348beaa6b07e16eb00d1dcdb9f8348f75eb97ec5a  $Z" | sha256sum -c --quiet -
mkdir -p "$H/wgpu" "$H/bin"; unzip -qo "$Z" -d "$H/wgpu"
cat > "$H/bin/cc" <<CC
#!/bin/sh
I="-I$H/wgpu/include $(pkg-config --cflags cairo harfbuzz freetype2 fontconfig fribidi libpng libexif wayland-client xkbcommon) -Wno-incompatible-function-pointer-types"
for a in "\$@"; do case "\$a" in -c|-E|-v|--version|-print*) exec clang-20 \$I "\$@";; esac; done
exec clang-20 \$I -L$H/wgpu/lib -Wl,-rpath,$H/wgpu/lib "\$@"
CC
chmod +x "$H/bin/cc"; TC="$(ls -d "$U"/.toolchain/blood-*/bin | head -1)"
cd "$U"; export BLOOD_STD_STORE="$TC/std-store" BLOOD_CC="$H/bin/cc"
if [ "${1:-}" = project ]; then "$TC/blood" build bloodshot.project_cli.main -o "$H/project"; else "$TC/blood" test -k bloodshot.encode; fi
