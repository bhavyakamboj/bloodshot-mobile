#!/usr/bin/env bash
# Compares rendered stills with engine/golden. usage: compare.sh OUT
# Different GPUs and compilers round differently, so this asks for at least 40 dB PSNR, not equal bytes.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"; bad=0
for g in "$ROOT"/engine/golden/*-f48.png; do n="$(basename "$g" .png)"; for s in "" -library; do
  p="$(ffmpeg -hide_banner -i "$1/$n$s.png" -i "$g" -lavfi '[0]format=rgb24[a];[1]format=rgb24[b];[a][b]psnr' -f null - 2>&1 | grep -o 'average:[^ ]*' | cut -d: -f2)" || p=missing
  ok=FAIL; [ "$p" = inf ] && ok=PASS || { [[ "$p" =~ ^[0-9.]+$ ]] && [ "$(printf '%.0f' "$p")" -ge 40 ] && ok=PASS; } || bad=1
  printf 'compare-%s\t%s\tpsnr %s\n' "$n$s" "$ok" "$p" | tee -a "$1/summary.tsv"
done; done
exit $bad
