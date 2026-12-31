#!/usr/bin/env bash
# F4 probe, run on a Mac with Xcode. Compile-only check: can Bloodshot's Metal backend (src/mac/*.m)
# be compiled for iPadOS? It does NOT link or run anything. Everything goes under $F4_DIR.
set -u
F4_DIR="${F4_DIR:-$HOME/bloodshot-ipad-f4}"
UP_REF="d4907bcc55dc0484dc63fcafeaeab30393fe9495"
mkdir -p "$F4_DIR" && cd "$F4_DIR" || { echo "RESULT: FAIL at folder"; exit 1; }
rm -rf up && git init -q up && git -C up fetch -q --depth 1 https://github.com/anomalyco/bloodshot.git "$UP_REF" && git -C up checkout -q --detach FETCH_HEAD || { echo "RESULT: FAIL at fetch upstream"; exit 1; }
SDK="$(xcrun --sdk iphoneos --show-sdk-path 2>/dev/null)" || { echo "RESULT: FAIL at sdk (install Xcode iOS platform)"; exit 1; }
cd up/src || exit 1
ok=0; bad=0; : > "$F4_DIR/failures.txt"
for f in mac/*.m; do
  if xcrun --sdk iphoneos clang -target arm64-apple-ios17.4 -fobjc-arc -fsyntax-only -I. -Imac -I"$SDK/usr/include" "$f" >> "$F4_DIR/compile.log" 2>&1; then
    ok=$((ok+1))
  else
    bad=$((bad+1)); echo "$f" >> "$F4_DIR/failures.txt"
  fi
done
echo "files compiled for iPadOS (syntax only): $ok ok, $bad failed (list: $F4_DIR/failures.txt)"
echo "AppKit or Mac-only uses in failing files: $(grep -c 'AppKit\|NSFont\|NSImage\|NSView' "$F4_DIR/failures.txt" 2>/dev/null || echo 0) (see the log)"
[ "$bad" -eq 0 ] && echo "RESULT: PASS (compile only)" || echo "RESULT: PARTIAL (compile only; see failures.txt and compile.log)"
echo "Paste this whole output back. The compile log is in $F4_DIR/compile.log."
