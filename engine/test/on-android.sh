#!/system/bin/sh
# Runs inside android-root.sh's Android system. Every check is recorded; one failure doesn't stop the rest.
export PATH=/data/t:/system/bin TMPDIR=/data/t/tmp HOME=/data/t BLOODSHOT_PROJECT_RENDER=/data/t/project_render
export VK_ICD_FILENAMES="$(ls /data/data/com.termux/files/usr/share/vulkan/icd.d/lvp*.json 2>/dev/null)" XDG_CACHE_HOME=/data/t/tmp
cat > /data/t/fonts.conf <<'X'
<?xml version="1.0"?><!DOCTYPE fontconfig SYSTEM "fonts.dtd"><fontconfig><dir>/data/t/fonts</dir><cachedir>/data/t/tmp/fc</cachedir></fontconfig>
X
export VK_LOADER_DEBUG=error,warn FONTCONFIG_FILE=/data/t/fonts.conf
O=/data/t/out; mkdir -p $O/log; : > $O/summary.tsv; bad=0; cd /data/t/films
step() { # step NAME COMMAND...
  n="$1"; shift; t=$SECONDS
  if "$@" > $O/log/$n.log 2>&1; then r=PASS; else r="FAIL($?)"; bad=1; fi
  echo "$n	$r	$((SECONDS-t))s" | tee -a $O/summary.tsv
  [ "$r" = PASS ] || tail -n 8 $O/log/$n.log | cut -c1-2500
}
encoders() { ffmpeg -hide_banner -encoders | grep h264_mediacodec && ffmpeg -hide_banner -encoders | grep ' aac '; }
step android-version grep ro.build.version.release= /system/build.prop
step schema project schema --index
step ffmpeg-encoders encoders
for f in 0*.json; do b=${f%.json}
  step validate-$b project validate $f
  step library-validate-$b host-test $O/log/lib-validate-$b.txt 0 --times 3 validate $f
done
if [ -n "$GPU" ]; then
  for f in 0*.json; do b=${f%.json}
    step still-$b project still $f --engine vulkan --at f48 -o $O/$b-f48.png
    step library-still-$b host-test $O/log/lib-still-$b.txt 0 still $f --engine vulkan --at f48 -o $O/$b-f48-library.png
    # ProRes is FFmpeg's own encoder, so this needs neither GPL code nor a phone's hardware encoder.
    step render-$b project render $f --engine vulkan --codec prores --from f24 --to f48 -o $O/$b.mov
    step frames-$b sh -c "ffprobe -v error -select_streams v -count_frames -show_entries stream=nb_read_frames -of csv=p=0 $O/$b.mov | tee /dev/stderr | grep -qx 24"
  done
fi
exit $bad
