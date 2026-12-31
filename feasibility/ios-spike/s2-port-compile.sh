#!/usr/bin/env bash
# Spike S2 (throwaway, compile-only), run on a Mac with Xcode. Applies the iPadOS port
# (port/make-port.py) and the IOSurface include change to a copy of upstream src/mac, then compiles
# every mac/*.m for iPadOS 18 and for macOS (control). Prints every error. Does not link or run.
set -u
DIR="${S_DIR:-$HOME/bloodshot-ipad-spike2}"
UP_REF="d4907bcc55dc0484dc63fcafeaeab30393fe9495"
FLAGS=(-std=c23 -fobjc-arc -Wall -Wextra -Werror -fsyntax-only)
rm -rf "$DIR" && mkdir -p "$DIR" && cd "$DIR" || { echo "RESULT: FAIL at folder"; exit 1; }
git init -q up && git -C up fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$UP_REF" && git -C up checkout -q --detach FETCH_HEAD || { echo "RESULT: FAIL at fetch"; exit 1; }
git clone -q --depth 1 --branch ipad-spike-metal https://github.com/bhavyakamboj/bloodshot-mobile.git spike || { echo "RESULT: FAIL at spike clone"; exit 1; }
cp -r up/src src && cd src || exit 1
python3 "$DIR/spike/feasibility/ios-spike/port/make-port.py" "$DIR/src" "$DIR/port-out" || { echo "RESULT: FAIL at port"; exit 1; }
cp "$DIR"/port-out/*.m mac/
grep -l 'IOSurface/IOSurface.h' mac/*.m | xargs sed -i '' 's#IOSurface/IOSurface.h#IOSurface/IOSurfaceRef.h#g'
IOS_SDK="$(xcrun --sdk iphoneos --show-sdk-path)"; MAC_SDK="$(xcrun --sdk macosx --show-sdk-path)"
run_set() {  # label sdk triple
  local label="$1" sdk="$2" triple="$3" ok=0 bad=0 log="$DIR/$1.log"; : > "$log"
  for f in mac/*.m; do
    if xcrun clang "${FLAGS[@]}" -target "$triple" -isysroot "$sdk" -I. -Imac "$f" >> "$log" 2>&1; then ok=$((ok+1)); else bad=$((bad+1)); fi
  done
  echo "== $label: $ok compiled, $bad failed (full log: $log)"
  grep "error:" "$log" | head -40
}
run_set control-macos "$MAC_SDK" "arm64-apple-macos14"
run_set ipados18 "$IOS_SDK" "arm64-apple-ios18.0"
echo "Paste this whole output back."
