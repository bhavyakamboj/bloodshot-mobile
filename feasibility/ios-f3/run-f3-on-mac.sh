#!/usr/bin/env bash
# F3 feasibility, run on a Mac. Part A checks Apple's H.264 hardware encoder with a small program.
# Everything is written under $F3_DIR (default: ~/bloodshot-ipad-f3). Installs nothing system-wide.
set -u
F3_DIR="${F3_DIR:-$HOME/bloodshot-ipad-f3}"
REPO_URL="https://github.com/bhavyakamboj/bloodshot-mobile.git"
BRANCH="ipad-f2-feasibility"
mkdir -p "$F3_DIR" && cd "$F3_DIR" || { echo "RESULT: FAIL at folder"; exit 1; }
echo "== A1. Source"
rm -rf src && git clone -q --depth 1 --branch "$BRANCH" "$REPO_URL" src || { echo "RESULT: FAIL at clone"; exit 1; }
echo "== A2. Build the VideoToolbox test (Mac CLI, Xcode SDK)"
xcrun --sdk macosx clang -O2 -framework CoreFoundation -framework CoreMedia -framework CoreVideo -framework VideoToolbox \
  src/feasibility/ios-f3/vt_encode_test.c -o "$F3_DIR/vt_encode_test" || { echo "RESULT: FAIL at build-vt"; exit 1; }
echo "== A3. Run the encode test"
"$F3_DIR/vt_encode_test"; rc=$?
echo "exit: $rc"
echo "Paste this whole output back. Part A's answer is the RESULT line and the hardware-encoder line."
exit $rc
