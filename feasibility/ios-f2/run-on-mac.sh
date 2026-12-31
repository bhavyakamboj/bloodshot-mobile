#!/usr/bin/env bash
# F2 feasibility, run on a Mac with Xcode. It builds the tiny Blood program for the
# iOS simulator and for iPadOS devices. Everything it writes goes under $F2_DIR
# (default: ~/bloodshot-ipad-f2). It downloads the pinned Blood 0.0.28 macOS arm64
# release and a copy of this branch. It installs nothing system-wide.
set -u

F2_DIR="${F2_DIR:-$HOME/bloodshot-ipad-f2}"
BLOOD_URL="https://github.com/anomalyco/blood/releases/download/v0.0.28/blood-0.0.28-macos-arm64.tar.gz"
BLOOD_SHA256="67037f4b13d6e8eacfd9f320dac2a02f9f6fe393263bed06d02ba281db2d9ee1"
REPO_URL="https://github.com/bhavyakamboj/bloodshot-mobile.git"
BRANCH="ipad-f2-feasibility"

fail() { echo "RESULT: FAIL at $1 - $2"; echo "Paste this whole output back."; exit 1; }

echo "== 1. Mac and Xcode checks"
[ "$(uname -s)" = "Darwin" ] || fail "platform" "not macOS"
[ "$(uname -m)" = "arm64" ] || echo "note: not arm64 ($(uname -m)); the Blood release is arm64 only"
xcode_path="$(xcode-select -p 2>/dev/null)" || xcode_path=""
echo "developer dir: ${xcode_path:-none}"
XCODE_APP=""
for app in /Applications/Xcode*.app; do [ -d "$app" ] && XCODE_APP="$app" && break; done
case "$xcode_path" in
  */Xcode*.app/Contents/Developer) ;;
  *)
    if [ -n "$XCODE_APP" ]; then
      fail "xcode" "Xcode is installed at $XCODE_APP but not selected. Run: sudo xcode-select -s \"$XCODE_APP/Contents/Developer\" then rerun this script"
    else
      fail "xcode" "full Xcode is not installed (only Command Line Tools are). Install Xcode from the App Store, open it once, then run: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"
    fi ;;
esac
xcodebuild -version 2>/dev/null || fail "xcode" "xcodebuild failed; open Xcode once and accept the license (sudo xcodebuild -license accept)"
SIM_SDK="$(xcrun --sdk iphonesimulator --show-sdk-path 2>/dev/null)" || fail "sdk" "iOS simulator SDK missing (install the iOS platform in Xcode Settings > Platforms)"
DEV_SDK="$(xcrun --sdk iphoneos --show-sdk-path 2>/dev/null)" || fail "sdk" "iPhoneOS SDK missing (install the iOS platform in Xcode Settings > Platforms)"
echo "simulator SDK: $SIM_SDK"
echo "device SDK:    $DEV_SDK"

echo "== 2. Working folder: $F2_DIR"
mkdir -p "$F2_DIR/blood" "$F2_DIR/out" || fail "folder" "cannot create $F2_DIR"
cd "$F2_DIR" || fail "folder" "cannot enter $F2_DIR"

echo "== 3. Download and check Blood 0.0.28 (macOS arm64)"
curl -fsSL -o blood.tar.gz "$BLOOD_URL" || fail "download" "could not download Blood"
echo "$BLOOD_SHA256  blood.tar.gz" | shasum -a 256 -c - >/dev/null || fail "checksum" "Blood archive SHA-256 does not match the pinned value"
tar -xzf blood.tar.gz -C blood || fail "extract" "could not extract Blood"
BLOOD="$F2_DIR/blood/blood"
[ -x "$BLOOD" ] || chmod +x "$BLOOD"
xattr -dr com.apple.quarantine "$F2_DIR/blood" 2>/dev/null
"$BLOOD" --version || fail "blood" "blood --version failed"

echo "== 4. Copy the F2 source from branch $BRANCH"
rm -rf "$F2_DIR/src"
git clone -q --depth 1 --branch "$BRANCH" "$REPO_URL" "$F2_DIR/src" || fail "source" "git clone of $BRANCH failed"
cd "$F2_DIR/src/feasibility/ios-f2" || fail "source" "feasibility/ios-f2 not on branch"

echo "== 5. Build for iOS simulator (arm64)"
"$BLOOD" build --target ios-sim-arm64 --emit staticlib -o "$F2_DIR/out/libios_f2_sim.a" || fail "build-sim" "Blood build for ios-sim-arm64 failed (copy the lines above)"

echo "== 6. Build for iPadOS device (arm64)"
"$BLOOD" build --target ios-arm64 --emit staticlib -o "$F2_DIR/out/libios_f2_device.a" || fail "build-device" "Blood build for ios-arm64 failed (copy the lines above)"

echo "== 7. Check the outputs"
for f in "$F2_DIR/out/libios_f2_sim.a" "$F2_DIR/out/libios_f2_device.a"; do
  [ -s "$f" ] || fail "output" "$f is missing or empty"
  lipo -info "$f" 2>/dev/null || file "$f"
  ls -l "$f"
done
echo "RESULT: PASS - Blood built a static library for the iOS simulator and for iPadOS devices."
echo "Outputs are in $F2_DIR/out. Paste this whole output back."
