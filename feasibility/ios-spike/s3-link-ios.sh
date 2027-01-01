#!/usr/bin/env bash
# Spike S3 (throwaway), run on a Mac with Xcode. Carries on past failures and prints what is needed next.
# 1. Checks whether an iOS simulator runtime is installed. It does NOT install one.
# 2. Builds the engine's Blood host (bloodshot.android_host) for ios-sim-arm64 and ios-arm64 with Blood 0.0.28.
# 3. Compiles the ported macOS sources (mac/*.m) for the simulator into objects.
# 4. Links them into a dylib with undefined symbols reported, so the missing pieces are listed.
# 5. Does NOT draw a film: that needs a runtime and a host app, and waits for Bhavya's OK.
set -u
DIR="${S_DIR:-$HOME/bloodshot-ipad-spike3}"
UP_REF="d4907bcc55dc0484dc63fcafeaeab30393fe9495"
BLOOD_URL="https://github.com/anomalyco/blood/releases/download/v0.0.30/blood-0.0.30-macos-arm64.tar.gz"
BLOOD_SHA="302e8fa1c7cdf15822870f8c4577eb7fd1f4796f06beedba6f545f2ac55007ed"
rm -rf "$DIR" && mkdir -p "$DIR/blood" "$DIR/out" "$DIR/obj" && cd "$DIR" || { echo "RESULT: FAIL at folder"; exit 1; }
echo "== 1. iOS simulator runtimes installed"
xcrun simctl list runtimes 2>/dev/null | grep -i "ios" || echo "  NONE found. A runtime is needed to draw a film. Not installed by this script."
echo "== 2. Source, Blood 0.0.28, and the Blood 0.0.26 toolchain that the upstream source pins"
git init -q up && git -C up fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$UP_REF" && git -C up checkout -q --detach FETCH_HEAD || { echo "RESULT: FAIL at fetch"; exit 1; }
git clone -q --branch ipad-spike-metal https://github.com/bhavyakamboj/bloodshot-mobile.git spike || { echo "RESULT: FAIL at spike clone"; exit 1; }
# The engine host module (bloodshot.android_host) is added by the Android branch's patch 0003.
curl -fsSL https://raw.githubusercontent.com/bhavyakamboj/bloodshot-mobile/e56939a4b9cfa084aba0dcada57ccdacbf841ce6/patches/0003-android-app-host.patch -o "$DIR/p3.patch" && git -C "$DIR/up" apply "$DIR/p3.patch" && echo "  applied patch 0003 (android_host)" || { echo "RESULT: FAIL at patch 0003"; exit 1; }
curl -fsSL -o blood.tgz "$BLOOD_URL" && echo "$BLOOD_SHA  blood.tgz" | shasum -a 256 -c - >/dev/null && tar -xzf blood.tgz -C blood && xattr -dr com.apple.quarantine "$DIR/blood" 2>/dev/null
BL="$DIR/blood/blood"; "$BL" --version | head -1
# Upstream's own script installs the pinned Blood 0.0.26 toolchain, the pkg/ui snapshot and the std store.
(cd "$DIR/up" && bash scripts/install-toolchain.sh) > "$DIR/toolchain-26.log" 2>&1; echo "  install-toolchain.sh: exit $? (log: $DIR/toolchain-26.log)"
TC26="$DIR/up/.toolchain/blood-0.0.26-5e39bf1df/bin"
[ -x "$TC26/blood" ] || { echo "RESULT: FAIL at toolchain 0.0.26 (see $DIR/toolchain-26.log)"; exit 1; }
python3 "$DIR/spike/feasibility/ios-spike/port/patch-draw-route.py" "$DIR/up/src/cli/android_host.blood" && echo "  applied the draw-route patch (in-process _project-render)" || { echo "RESULT: FAIL at draw-route patch"; exit 1; }
python3 "$DIR/spike/feasibility/ios-spike/port/patch-sim-capture.py" "$DIR/up/src/mac/avwriter_capture_mac.m" && echo "  applied the simulator-only capture patch" || { echo "RESULT: FAIL at capture patch"; exit 1; }
(cd "$DIR/up" && BLOOD_TOOLCHAIN=local "$BL" rewrite --to 0.0.30 --from 0.0.26 --apply --allow-dirty) > "$DIR/rewrite.log" 2>&1; echo "  rewrite to Blood 0.0.30: exit $? (log: $DIR/rewrite.log)"
export BLOOD_STD_STORE="$DIR/blood/std-store"; echo "  building with Blood $("$BL" --version | head -1 | cut -d" " -f2)"
echo "== 3. Blood: engine host for iOS (bloodshot.android_host)"
cd "$DIR/up" || exit 1
for t in ios-sim-arm64 ios-arm64; do
  "$BL" build --target "$t" --emit staticlib --emit-header "$DIR/out/bloodshot_ios.h" bloodshot.android_host -o "$DIR/out/libbloodshot_$t.a" > "$DIR/blood-$t.log" 2>&1
  rc=$?; echo "  $t: exit $rc (log: $DIR/blood-$t.log)"; head -12 "$DIR/blood-$t.log" | sed 's/^/      /'
done
cd "$DIR/up/src" || exit 1
echo "== 4. Apply the iPadOS port and the IOSurface include change, then compile mac/*.m for the simulator"
python3 "$DIR/spike/feasibility/ios-spike/port/make-port.py" "$DIR/up/src" "$DIR/port-out" && cp "$DIR"/port-out/*.m mac/
grep -l 'IOSurface/IOSurface.h' mac/*.m | xargs sed -i '' 's#IOSurface/IOSurface.h#IOSurface/IOSurfaceRef.h#g'
SIM_SDK="$(xcrun --sdk iphonesimulator --show-sdk-path)"; ok=0; bad=0
for f in mac/*.m; do
  o="$DIR/obj/$(basename "$f" .m).o"
  if xcrun clang -std=c23 -fobjc-arc -c -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -I. -Imac -o "$o" "$f" >> "$DIR/compile-sim.log" 2>&1; then ok=$((ok+1)); else bad=$((bad+1)); echo "  FAIL $f"; grep "error:" "$DIR/compile-sim.log" | grep "^$f:\|^mac/$(basename "$f"):" | head -2 | sed 's/^/      /'; fi
done
# Throwaway stubs for two UI functions that live in the AppKit-only window shell (shell_mac.m).
xcrun clang -std=c23 -c -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -o "$DIR/obj/stubs_ios.o" "$DIR/spike/feasibility/ios-spike/port/stubs_ios.c" >> "$DIR/compile-sim.log" 2>&1 && echo "  spike stubs: built" || echo "  spike stubs: FAILED"
xcrun clang -std=c23 -c -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -o "$DIR/obj/stubs_ui_ios.o" "$DIR/spike/feasibility/ios-spike/port/stubs_ui_ios.c" >> "$DIR/compile-sim.log" 2>&1 && echo "  spike window-host stubs: built" || echo "  spike window-host stubs: FAILED"
xcrun clang -std=c23 -c -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -I"$DIR/up/src/vendor/ui/mac" -I"$DIR/up/pkg/ui/mac" -o "$DIR/obj/ui_headless_ios.o" "$DIR/spike/feasibility/ios-spike/port/ui_headless_ios.c" >> "$DIR/compile-sim.log" 2>&1 && echo "  spike headless window layer: built" || { echo "  spike headless window layer: FAILED"; grep "error:" "$DIR/compile-sim.log" | tail -4 | sed "s/^/      /"; }
# The UI's Metal backend (pkg/ui) supplies ui_metal_*; it already has iOS guards upstream.
if xcrun clang -std=c23 -fobjc-arc -c -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -I"$DIR/up/src/vendor/ui/mac" -I"$DIR/up/pkg/ui/mac" -o "$DIR/obj/pkgui_metal_mac.o" "$DIR/up/pkg/ui/mac/metal_mac.m" >> "$DIR/compile-sim.log" 2>&1; then echo "  pkg/ui metal_mac.m: built"; else echo "  pkg/ui metal_mac.m: FAILED"; grep "error:" "$DIR/compile-sim.log" | tail -3 | sed 's/^/      /'; fi
echo "  objects: $ok built, $bad failed (log: $DIR/compile-sim.log)"
echo "== 5. Link check (lists undefined symbols; does not run anything)"
objs=("$DIR"/obj/*.o "$DIR/out/libbloodshot_ios-sim-arm64.a")
xcrun clang -dynamiclib -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -o "$DIR/out/libbloodshot_mac_port_sim.dylib" "${objs[@]}" \
  -framework Foundation -framework UIKit -framework QuartzCore -framework Metal -framework MetalKit -framework CoreText -framework CoreGraphics \
  -framework ImageIO -framework VideoToolbox -framework AVFoundation -framework CoreMedia -framework CoreVideo -framework IOSurface \
  -framework Accelerate -framework UniformTypeIdentifiers -lz > "$DIR/link.log" 2>&1
echo "  link exit $? (log: $DIR/link.log)"
echo "  undefined symbols (all, unique):"; grep -o '"_[^"]*"' "$DIR/link.log" 2>/dev/null | sort -u | sed 's/^/      /'
echo "== 6. Draw one sample film (one still frame) in the iPad simulator"
FILM="$DIR/film-01-type-shapes.json"
curl -fsSL https://raw.githubusercontent.com/bhavyakamboj/bloodshot-mobile/e56939a4b9cfa084aba0dcada57ccdacbf841ce6/engine/golden/01-type-shapes.json -o "$FILM" || echo "  could not fetch the sample film"
DRAW_OK=0
if xcrun clang -std=c23 -c -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -o "$DIR/obj-draw.o" "$DIR/spike/feasibility/ios-spike/port/draw_main.c" > "$DIR/draw-build.log" 2>&1 \
   && xcrun clang -target arm64-apple-ios18.0-simulator -isysroot "$SIM_SDK" -o "$DIR/draw-sim" "$DIR/obj-draw.o" "${objs[@]}" \
      -framework Foundation -framework UIKit -framework QuartzCore -framework Metal -framework MetalKit -framework CoreText -framework CoreGraphics \
      -framework ImageIO -framework VideoToolbox -framework AVFoundation -framework CoreMedia -framework CoreVideo -framework IOSurface \
      -framework Accelerate -framework UniformTypeIdentifiers -lz > "$DIR/draw-link.log" 2>&1; then
  echo "  draw binary: built"; DRAW_OK=1
else
  echo "  draw binary: FAILED (logs: $DIR/draw-build.log, $DIR/draw-link.log)"; echo "      every missing symbol (unique):"; grep -o '"_[^"]*"' "$DIR/draw-link.log" 2>/dev/null | sort -u | sed 's/^/        /'; echo "      last lines of the build log:"; tail -4 "$DIR/draw-build.log" 2>/dev/null | sed 's/^/        /'
fi
UDID="$(xcrun simctl list devices booted 2>/dev/null | grep -m1 -oE '[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}')"
if [ -z "$UDID" ]; then
  UDID="$(xcrun simctl list devices available 2>/dev/null | grep -i 'ipad' | grep -m1 -oE '[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}')"
  if [ -n "$UDID" ]; then xcrun simctl boot "$UDID" 2>/dev/null && echo "  booted an iPad simulator: $UDID" && sleep 20; fi
fi
echo "  simulator: ${UDID:-none}"
if [ "$DRAW_OK" = 1 ] && [ -n "$UDID" ] && [ -s "$FILM" ]; then
  mkdir -p "$DIR/out-film"; rm -f "$DIR/out-film/f48.png"
  xcrun simctl spawn "$UDID" "$DIR/draw-sim" still "$FILM" --engine metal --at f48 -o "$DIR/out-film/f48.png" > "$DIR/draw-run.log" 2>&1
  echo "  draw run: exit $? (log: $DIR/draw-run.log)"; head -5 "$DIR/draw-run.log" | sed 's/^/      /'
  if [ -s "$DIR/out-film/f48.png" ]; then echo "  RESULT: PASS, frame saved at $DIR/out-film/f48.png ($(wc -c < "$DIR/out-film/f48.png") bytes)"; else echo "  RESULT: FAIL, no frame written"; fi
else
  echo "  RESULT: draw not run (binary, film or simulator missing)"
fi
echo "Paste this whole output back."
echo "Paste this whole output back."
