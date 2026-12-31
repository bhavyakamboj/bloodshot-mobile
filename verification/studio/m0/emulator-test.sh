#!/usr/bin/env bash
# Drives the M0 test app in a running emulator the way a person would, and collects the evidence.
# usage: [RENDER=no] [FILM=<name>] emulator-test.sh <apk> <output-dir> [quick|long]
# RENDER=no: this emulator's graphics driver can't run the engine, so only judge the app around it.
# FILM: test only this film, so that several emulators can share the work. Default: all three.
# An emulator proves the app installs, runs and behaves. It says nothing about phone GPUs, hardware
# encoders, heat or speed.
set -uo pipefail
APK="$1"; OUT="$2"; MODE="${3:-quick}"; PKG=studio.bloodshot.m0; mkdir -p "$OUT"
fail=0; say() { echo "[$(date -u +%T)] $*"; }
bad() { say "FAIL: $*"; echo "FAIL $*" >> "$OUT/checks.txt"; fail=1; }
good() { say "ok: $*"; echo "ok $*" >> "$OUT/checks.txt"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
report() { adb exec-out run-as $PKG cat files/report.json 2>/dev/null; }
busy() { adb shell dumpsys activity services $PKG | grep -q 'ServiceRecord.*TestService'; }

tap() { # tap the button whose text starts with $1
  local xy i
  for i in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml > "$OUT/ui.xml"
    xy="$(python3 -I - "$OUT/ui.xml" "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
try: r=E.parse(sys.argv[1]).getroot()
except Exception: sys.exit()
for n in r.iter('node'):
    if n.get('text','').startswith(sys.argv[2]) and n.get('enabled')=='true':
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds'))); print((a+c)//2,(b+d)//2); break
PY
)"
    [ -n "$xy" ] && { adb shell input tap $xy; return 0; }
    sleep 3
  done
  return 1
}
wait_done() { # wait up to $1 seconds for the test service to finish
  local end=$((SECONDS+$1)); sleep 5
  while busy; do [ $SECONDS -lt $end ] || return 1; sleep 5; done
}

adb shell getprop ro.build.version.release > "$OUT/device.txt"
adb shell getprop | grep -E 'abilist|native.bridge|hardware.vulkan|hardware.egl|ro.product.model' >> "$OUT/device.txt"; cat "$OUT/device.txt"
adb logcat -c
# On a slow emulator the home screen can stall, and its "not responding" message would cover the app.
adb shell settings put global hide_error_dialogs 1
adb install -r -g "$APK" > "$OUT/install.txt" 2>&1 && good install || { cat "$OUT/install.txt"; bad install; exit 1; }
adb shell am start -W -n $PKG/.MainActivity > "$OUT/start.txt"; sleep 5; shot 1-opened
adb shell pidof $PKG >/dev/null && good "app opens" || bad "app opens"

if [ -n "${FILM:-}" ]; then
  adb shell "run-as $PKG sh -c 'mkdir -p files && echo $FILM > files/only-film'"
  [ "$(adb shell run-as $PKG cat files/only-film | tr -d '\r')" = "$FILM" ] && good "film chosen: $FILM" || bad "film chosen: $FILM"
fi
if [ "$MODE" = long ]; then
  tap "2. 20-minute" && good "long test button" || bad "long test button"
  sleep 3; busy && good "long test starts" || bad "long test starts"
  adb shell input keyevent KEYCODE_SLEEP
  wait_done 1800 && good "long test finishes" || bad "long test finishes within 30 minutes"
  adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard; sleep 2; SECTION=long
else
  tap "1. Quick" && good "quick test button" || bad "quick test button"
  wait_done 3600 && good "quick test finishes" || bad "quick test finishes within 60 minutes"
  sleep 2; shot 2-after-quick
  tap "Save test videos" && sleep 6
  [ "${RENDER:-yes}" = no ] || { n="$(adb shell ls /sdcard/Movies/BloodshotTest 2>/dev/null | grep -cE "mp4|mov")"; [ "$n" -ge "$([ -n "${FILM:-}" ] && echo 1 || echo 3)" ] && good "$n videos saved to gallery" || bad "videos saved to gallery ($n)"; }
  tap "Share report" && sleep 3 && shot 3-share
  adb shell dumpsys activity activities | grep -qiE 'chooser|resolver' && good "share menu opens" || bad "share menu opens"
  adb shell input keyevent KEYCODE_BACK; sleep 2
  tap "3. Send film" && sleep 6 && shot 4-send
  adb shell dumpsys activity activities | grep -qiE 'chooser|resolver' && good "send film opens share menu" || bad "send film opens share menu"
  adb shell input keyevent KEYCODE_BACK; sleep 2; SECTION=quick
fi
shot 5-end; report > "$OUT/report.json"
adb pull /sdcard/Movies/BloodshotTest "$OUT/videos" >/dev/null 2>&1
adb logcat -d -b crash > "$OUT/crash.txt"; adb logcat -d > "$OUT/logcat.txt"
{ [ "${RENDER:-yes}" = yes ] && grep -q "$PKG" "$OUT/crash.txt" || grep -q "Process: $PKG" "$OUT/crash.txt"; } && bad "no crashes" || good "no crashes"
echo "== report"
python3 -I - "$OUT/report.json" "$SECTION" "${RENDER:-yes}" "${FILM:-}" <<'PY' || fail=1
import json,sys
try: r=json.load(open(sys.argv[1]))
except Exception as x: print('FAIL no readable report:',x); sys.exit(1)
print({k:r.get(k) for k in('device','soc','android','api','cpus','app')})
rows=r.get(sys.argv[2],[]); bad=0
for o in rows:
    # The emulator has no hardware encoder, so those results are shown but don't decide the outcome.
    info='hardware encoder' in o['name'] or o['name'].startswith('S4') or (sys.argv[3]=='no' and o['name']!='S1 timeline tool starts'); bad+=not o['ok'] and not info
    print('PASS' if o['ok'] else 'info' if info else 'FAIL',o['name'],{k:v for k,v in o.items() if k not in('name','ok') and v not in('',None)})
# A film that never ran must not count as a pass.
if sys.argv[2]=='quick':
    for f in [sys.argv[4]] if sys.argv[4] else ['01-type-shapes','02-video-caption','03-particles-music']:
        for want in ('S1 still '+f,'S2 film '+f+', ProRes'):
            if not any(o['name'].startswith(want) for o in rows): print('FAIL missing:',want); bad+=1
        if not any(o['name'].startswith('S3 film '+f) for o in rows): print('FAIL missing: S3 film',f); bad+=1
print(len(rows),'checks,',bad,'failed'); sys.exit(1 if bad or not rows else 0)
PY
# A still that misses its reference is worth seeing: put reference, result and difference side by side
# in the log, as text (base64 -d turns it back into a picture).
for f in $(python3 -I -c 'import json,sys;[print(o["name"].split()[2]) for o in json.load(open(sys.argv[1])).get("quick",[]) if o["name"].startswith("S1 still") and not o["ok"]]' "$OUT/report.json" 2>/dev/null); do
  adb exec-out run-as $PKG cat "files/m0/out/$f.png" > "$OUT/$f-got.png"; ref="$(dirname "$0")/../../../engine/golden/$f-f48.png"
  command -v ffmpeg >/dev/null || sudo apt-get install -y -qq ffmpeg >/dev/null 2>&1
  ffmpeg -v error -y -i "$ref" -i "$OUT/$f-got.png" -lavfi '[0]format=gbrp,split[a][x];[1]format=gbrp,split[b][y];[x][y]blend=all_mode=difference,lutrgb=r=val*8:g=val*8:b=val*8[d];[a][b][d]hstack=3,scale=1920:-2' -q:v 5 "$OUT/$f-compare.jpg" &&
    { echo "== picture $f-compare.jpg"; base64 "$OUT/$f-compare.jpg"; echo "== end"; }
  ffmpeg -v info -i "$ref" -i "$OUT/$f-got.png" -lavfi 'ssim;[0][1]psnr' -f null - 2>&1 | grep -E 'SSIM|PSNR'
done
exit $fail
