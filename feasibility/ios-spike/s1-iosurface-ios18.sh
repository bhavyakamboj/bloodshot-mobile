#!/usr/bin/env bash
# Spike S1 (throwaway, compile-only), run on a Mac with Xcode. Checks two things:
# 1. Which IOSurface header the iPhoneOS SDK ships.
# 2. With an iOS 18 target and the IOSurface include changed (on a copy), how many of the 14 F4 failures remain.
set -u
DIR="${S_DIR:-$HOME/bloodshot-ipad-spike}"
UP_REF="d4907bcc55dc0484dc63fcafeaeab30393fe9495"
FLAGS=(-std=c23 -fobjc-arc -Wall -Wextra -Werror -fsyntax-only)
rm -rf "$DIR" && mkdir -p "$DIR" && cd "$DIR" || { echo "RESULT: FAIL at folder"; exit 1; }
git init -q up && git -C up fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$UP_REF" && git -C up checkout -q --detach FETCH_HEAD || { echo "RESULT: FAIL at fetch"; exit 1; }
IOS_SDK="$(xcrun --sdk iphoneos --show-sdk-path)" || { echo "RESULT: FAIL at SDK"; exit 1; }
echo "== 1. IOSurface headers in the iPhoneOS SDK"
find "$IOS_SDK" -name 'IOSurface*.h' 2>/dev/null | sed "s#$IOS_SDK##" | head -10
echo "== 2. Copy mac/ sources, change the IOSurface include, compile for iOS 18"
cp -r up/src "$DIR/src" && cd "$DIR/src" || exit 1
grep -l 'IOSurface/IOSurface.h' mac/*.m | xargs sed -i '' 's#IOSurface/IOSurface.h#IOSurface/IOSurfaceRef.h#g'
ok=0; bad=0
for f in mac/*.m; do
  if xcrun clang "${FLAGS[@]}" -target arm64-apple-ios18.0 -isysroot "$IOS_SDK" -I. -Imac "$f" > "$DIR/$(basename "$f").log" 2>&1; then ok=$((ok+1)); else bad=$((bad+1)); echo "  FAIL $f"; grep -m2 'error' "$DIR/$(basename "$f").log" | sed 's/^/      /'; fi
done
echo "== iOS 18 target: $ok compiled, $bad failed"
echo "Paste this whole output back. Per-file logs are in $DIR."
