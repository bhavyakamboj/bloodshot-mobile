#!/usr/bin/env bash
# Tests the studio app in a running emulator: the device tests, then its screens the way a person uses them.
# usage: emulator-test.sh <folder with the two APKs> <output-dir>
# An emulator has no phone GPU, so this says nothing about speed or about how a phone's graphics driver behaves.
set -uo pipefail
APKS="$1"; OUT="$2"; PKG=studio.bloodshot; mkdir -p "$OUT"; fail=0
bad() { echo "[$(date -u +%T)] FAIL: $*"; fail=1; }
good() { echo "[$(date -u +%T)] ok: $*"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml > "$OUT/ui.xml"; }
# Prints the middle of the first thing on screen whose text or label starts with $1, or is exactly $1 if it ends in '$'.
find_() { python3 -I - "$OUT/ui.xml" "$1" <<'PY'
import os,re,sys,xml.etree.ElementTree as E
try: r=E.parse(sys.argv[1]).getroot()
except Exception: sys.exit()
if os.environ.get('ANY_CASE'): sys.argv[2]=sys.argv[2].lower()
for n in r.iter('node'):
    if os.environ.get('ANY_CASE'): [n.set(k,n.get(k,'').lower()) for k in ('text','content-desc')]
    w=sys.argv[2]
    if any(x==w[:-1] if w.endswith('$') else x.startswith(w) for x in (n.get('text',''),n.get('content-desc',''))):
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds'))); print((a+c)//2,(b+d)//2); break
PY
}
see() { local end=$((SECONDS+$2)); while :; do dump; [ -n "$(find_ "$1")" ] && { good "see '$1'"; return 0; }; [ $SECONDS -lt $end ] || break; sleep 2; done; bad "see '$1' within $2 s"; return 1; }
tap() { see "$1" 40 || return 1; adb shell input tap $(find_ "$1"); sleep 2; }

# Shares a reply to the studio, as an assistant app would. It has no message ID, so it answers the last message sent.
reply() { adb shell "am start -n $PKG/.handoff.ReplyActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '$1'" >/dev/null; sleep 2; }
hide_keyboard() { adb shell dumpsys input_method | grep -q 'mInputShown=true' && adb shell input keyevent KEYCODE_BACK; sleep 1; }

command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg; } >/dev/null 2>&1
adb shell settings put global hide_error_dialogs 1; adb logcat -c
adb install -r -g "$APKS/bloodshot-studio.apk" >/dev/null && adb install -r -g "$APKS/studio-device-tests.apk" >/dev/null && good install || { bad install; exit 1; }
timeout 1500 adb shell am instrument -w -r $PKG.test/androidx.test.runner.AndroidJUnitRunner > "$OUT/device-tests.txt" 2>&1
grep -E "^OK \(6 tests\)" "$OUT/device-tests.txt" && good "device tests" || { bad "device tests"; grep -v "^INSTRUMENTATION_STATUS: \(class\|current\|id\|numtests\)" "$OUT/device-tests.txt" | head -80; }

screens() { # stops at the first thing that is missing, since the rest depends on it
adb shell pm clear $PKG >/dev/null; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell am start -W -n $PKG/.MainActivity > "$OUT/start.txt"; see "No films yet" 60 || return 1; shot 1-empty
tap "Settings"; sleep 5; see "This phone, last minute" 10 || return 1; shot 1b-settings; tap "Films" || return 1
tap "New film" || return 1; tap "Title" || return 1; adb shell input text "Night%strain"; sleep 1; hide_keyboard
shot 2-new; tap "Make film" || return 1; see "Frame 48" 400 || return 1; shot 3-film
tap "What should change?" || return 1; adb shell input text "Make%sthe%stitle%sred"; sleep 1; hide_keyboard; tap "Send to Claude" || return 1; see "Send to Claude?" 10 || return 1; shot 4-first-send
tap "Continue" || return 1; see "Claude isn't installed" 400 || return 1; shot 5-copied  # so the message is on the clipboard instead
reply 'Done! {"summary":"Make the title red","ops":[{"op":"patch","media":"title","props":{"color":"#FF4D4D"}}]}'; see "Check the edit" 30 || return 1; see "After the edit" 400 || return 1; shot 6-reply
tap "Apply" || return 1; see "By an assistant" 30 || return 1; see "Frame 48" 400 || return 1; shot 7-applied
reply 'Sorry: {"ops":[{"op":"remove","id":"nobody"}]}'; see "This reply can" 30 || return 1; shot 8-problem; adb shell input keyevent KEYCODE_BACK; sleep 2
tap "Undo" || return 1; see "Undo: Make the title red" 30 || return 1
reply 'Here: {"summary":"Add wind","ops":[{"op":"sound","id":"air","sound":{"type":"wind","seconds":4}},{"op":"add","clip":{"id":"air-1","src":"air","track":60,"at":0,"in":0,"duration":96,"gain_db":-6}}]}'; see "Check the edit" 30 || return 1; see "After the edit" 400 || return 1; see "Play sound" 30; shot 20-sound-reply
tap "Apply" || return 1; see "By an assistant" 30 || return 1; tap "Play sound" || return 1; see "Stop sound" 30; shot 21-playing
tap "Make video" || return 1; see "Rendering" 60; shot 9-rendering; see "Saved to your gallery" 600 || return 1; shot 10-saved
[ "$(adb shell "ls '/sdcard/Movies/Bloodshot Studio'" | grep -c 'Night train')" = 1 ] && good "video in the gallery" || bad "video in the gallery"
adb pull "/sdcard/Movies/Bloodshot Studio" "$OUT/video" >/dev/null; for v in "$OUT"/video/*.m*; do ffmpeg -hide_banner -i "$v" -af volumedetect -f null - 2>&1 | grep -E "Duration|Stream.*(Video|Audio)|mean_volume" | tee "$OUT/video.txt"; done
grep -q mean_volume "$OUT/video.txt" && good "the video has sound" || bad "the video has sound"
copies() { adb shell "ls '/sdcard/Download/Bloodshot Studio'" 2>/dev/null | grep -c 'Night train'; }
sleep 6; [ "$(copies)" = 1 ] && good "copy of the film in Download" || bad "copy of the film in Download"
adb shell wm size 2960x1848; adb shell wm density 320; sleep 6; see "Frame 48" 400 || return 1; shot 11-tablet
adb shell cmd uimode night yes; sleep 4; shot 12-tablet-dark; tap "Settings"; see "This phone, last minute" 30; see "Memory" 10; sleep 12; tap "Heavy mode"; shot 13-settings; see "Last video: 96 frames" 5
adb shell input swipe 1400 1500 1400 300; sleep 2; see "Working" 60
adb shell wm size reset; adb shell wm density reset; adb shell settings put system font_scale 2.0; sleep 5; shot 14-large-text; tap "Films"; sleep 3; shot 15-films-large-text
adb shell am force-stop $PKG; adb shell settings put system font_scale 1.0; adb shell am start -W -n $PKG/.MainActivity >/dev/null; see "Night train" 60  # films survive a restart
# A new install has no films and isn't allowed to read the old one's files until the director picks the folder.
adb uninstall $PKG >/dev/null; adb install -g "$APKS/bloodshot-studio.apk" >/dev/null; adb shell am start -W -n $PKG/.MainActivity >/dev/null; see "No films yet" 60 || return 1; shot 16-new-install
tap "Restore films" || return 1; sleep 3; shot 17-picker; ANY_CASE=1 tap "use this folder" || return 1; ANY_CASE=1 tap 'allow$' || return 1
see "Night train" 60 || return 1; tap "Night train"; see "Add wind" 60; see "Play sound" 30; see "Frame 48" 400; shot 18-restored
}
screens || shot 19-stopped-here
adb logcat -d -b crash > "$OUT/crash.txt"; adb logcat -d > "$OUT/logcat.txt"
grep -q "Process: $PKG" "$OUT/crash.txt" && { bad "no crashes"; head -60 "$OUT/crash.txt"; } || good "no crashes"
for f in "$OUT"/*-*.png; do  # small copies in the log, as text; base64 -d turns them back into pictures
  ffmpeg -v error -y -i "$f" -vf "scale='min(900,iw/2)':-2" -q:v 6 "${f%.png}.jpg" && { echo "== picture $(basename "${f%.png}.jpg")"; base64 "${f%.png}.jpg"; echo "== end"; }
done
exit $fail
