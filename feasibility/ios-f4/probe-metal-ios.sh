#!/usr/bin/env bash
# F4 probe, run on a Mac with Xcode. Compile-only (no link, no run): can Bloodshot's Metal backend
# (src/mac/*.m) compile for iPadOS? A macOS control with the same flags separates a porting problem
# from a flags or headers problem. Everything is written under $F4_DIR; each run starts clean.
set -u
F4_DIR="${F4_DIR:-$HOME/bloodshot-ipad-f4}"
UP_REF="d4907bcc55dc0484dc63fcafeaeab30393fe9495"
FLAGS=(-std=c23 -fobjc-arc -Wall -Wextra -Werror -fsyntax-only)
rm -rf "$F4_DIR" && mkdir -p "$F4_DIR" && cd "$F4_DIR" || { echo "RESULT: FAIL at folder"; exit 1; }
git init -q up && git -C up fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$UP_REF" && git -C up checkout -q --detach FETCH_HEAD || { echo "RESULT: FAIL at fetch upstream"; exit 1; }
IOS_SDK="$(xcrun --sdk iphoneos --show-sdk-path 2>/dev/null)" || { echo "RESULT: FAIL at iPhoneOS SDK (install Xcode's iOS platform)"; exit 1; }
MAC_SDK="$(xcrun --sdk macosx --show-sdk-path 2>/dev/null)" || { echo "RESULT: FAIL at macOS SDK"; exit 1; }
cd up/src || { echo "RESULT: FAIL at source"; exit 1; }
run_set() { # $1 label, $2 sdk path, $3 target triple
  local label="$1" sdk="$2" triple="$3" ok=0 bad=0 log="$F4_DIR/$1.log" list="$F4_DIR/$1-failures.txt"
  : > "$log"; : > "$list"
  for f in mac/*.m; do
    if xcrun clang "${FLAGS[@]}" -target "$triple" -isysroot "$sdk" -I. -Imac "$f" >> "$log" 2>&1; then
      ok=$((ok+1))
    else
      bad=$((bad+1)); echo "$f" >> "$list"
    fi
  done
  echo "== $label: $ok compiled, $bad failed"
  while read -r f; do
    echo "  $f"
    grep -m2 "error:" "$F4_DIR/$label.log" | head -0 >/dev/null
    awk -v f="$f" 'index($0, f":") == 1 && /error:/ {print "    " substr($0, length(f)+2); n++; if (n>=2) exit}' "$log"
  done < "$list"
  echo "  AppKit/NSFont/NSImage/NSView in failing files: $(xargs -a "$list" grep -l 'AppKit\|NSFont\|NSImage\|NSView' 2>/dev/null | wc -l | tr -d ' ')"
}
run_set control-macos "$MAC_SDK" "arm64-apple-macos14"
run_set ipados "$IOS_SDK" "arm64-apple-ios17.4"
echo "Paste this whole output back. Logs: $F4_DIR/*.log"
