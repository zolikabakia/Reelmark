#!/usr/bin/env bash
# Test Reelmark on a real phone from Linux (written for Fedora) and pack the results into one
# archive to hand back. See docs/PHONE-TESTING.md.
#
#   bash tools/phone-test.sh [path/to/reelmark-*-debug-with-test-hooks.apk]
#
# Without an APK argument the newest debug APK is downloaded from the GitHub Releases page.
# Needs: adb (dnf install android-tools), curl; optional: ffprobe (dnf install ffmpeg-free), jq.
# It only installs Reelmark, grants its permissions and drives its own test hooks; it changes no
# phone setting. Each run writes into phone-results/<time>/ and makes phone-results/<time>.tar.gz.
set -u
REPO="${REELMARK_REPO:-zolikabakia/Reelmark}"
PKG=app.reelmark.camera
FILES=/sdcard/Android/data/$PKG/files
STAMP=$(date +%Y%m%d-%H%M%S)
OUT="phone-results/$STAMP"
mkdir -p "$OUT/clips"
LOG="$OUT/run.log"

say() { echo "== $*" | tee -a "$LOG"; }
adbq() { adb "$@" 2>>"$LOG"; }

command -v adb >/dev/null || { echo "adb is missing: sudo dnf install android-tools"; exit 1; }
n=$(adb devices | awk 'NR>1 && $2=="device"' | wc -l)
if [ "$n" -ne 1 ]; then
  adb devices
  echo "Connect exactly one phone with USB debugging on and accept the 'Allow USB debugging' prompt (see docs/PHONE-TESTING.md)."
  exit 1
fi

# ---- 1. the APK -------------------------------------------------------------------------------
APK="${1:-}"
if [ -z "$APK" ]; then
  say "Downloading the newest debug APK from github.com/$REPO"
  url=$(curl -fsSL "https://api.github.com/repos/$REPO/releases?per_page=1" |
        grep -o '"browser_download_url": *"[^"]*debug-with-test-hooks\.apk"' | head -1 | sed 's/.*"\(http[^"]*\)"/\1/')
  [ -n "$url" ] || { echo "No debug APK found on the Releases page; pass one as an argument."; exit 1; }
  APK="$OUT/$(basename "$url")"
  curl -fL -o "$APK" "$url" || exit 1
fi
say "Installing $APK"
adbq install -r -g "$APK" | tee -a "$LOG" || {
  echo "Install failed. If it says the signatures don't match, uninstall the old Reelmark first: adb uninstall $PKG"; exit 1; }
for p in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION READ_MEDIA_VIDEO READ_MEDIA_IMAGES; do
  adb shell pm grant $PKG android.permission.$p >/dev/null 2>&1
done

# ---- 2. what the phone is -----------------------------------------------------------------------
say "Phone details"
{
  echo "model: $(adb shell getprop ro.product.manufacturer | tr -d '\r') $(adb shell getprop ro.product.model | tr -d '\r')"
  echo "android: $(adb shell getprop ro.build.version.release | tr -d '\r') (sdk $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
  echo "abi: $(adb shell getprop ro.product.cpu.abilist | tr -d '\r')"
  echo "soc: $(adb shell getprop ro.soc.model | tr -d '\r')"
  echo "reelmark: $(adb shell dumpsys package $PKG | grep -m1 versionName | tr -d '\r ')"
} | tee "$OUT/phone.txt"
adb shell dumpsys media.camera > "$OUT/camera-dump.txt" 2>&1
adb shell dumpsys media.codec_list > "$OUT/codecs.txt" 2>&1 || true

# ---- 3. first start ---------------------------------------------------------------------------
adb shell am force-stop $PKG
adb logcat -c
adb shell am start -n $PKG/.CineActivity >/dev/null
echo
echo ">>> Reelmark is open on the phone. If it shows the permission list, tap the button at the"
echo ">>> bottom to go on to the camera. Leave the phone unlocked, screen on, pointed at something"
echo ">>> with detail and some light. Press Enter here when the camera picture shows."
read -r _

# ---- 4. the self-test -------------------------------------------------------------------------
run_wait() {  # name, seconds: wait for $FILES/<name>.json, then pull it
  local name=$1 secs=$2
  for _ in $(seq "$secs"); do
    sleep 1
    adb shell ls "$FILES/$name.json" >/dev/null 2>&1 && break
  done
  sleep 1
  adb pull "$FILES/$name.json" "$OUT/$name.json" >/dev/null 2>&1 && return 0
  echo "   (no result for $name)" | tee -a "$LOG"; return 1
}

say "Self-test (about 2 minutes: it switches lenses and records)"
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --es self_test selftest >/dev/null
run_wait selftest 240

# ---- 5. record tests ----------------------------------------------------------------------------
pull_clip() {  # name: copy the clip a record test made and describe it with ffprobe
  local name=$1 uri path
  uri=$(grep -o '"clip": *"[^"]*"' "$OUT/$name.json" 2>/dev/null | sed 's/.*"\(content[^"]*\)"/\1/; s#\\/#/#g')
  [ -n "$uri" ] || return 0
  path=$(adb shell content query --uri "$uri" --projection _data 2>/dev/null | sed -n 's/.*_data=\(.*\)$/\1/p' | tr -d '\r')
  [ -n "$path" ] || return 0
  adb pull "$path" "$OUT/clips/$name.mp4" >/dev/null 2>&1 || return 0
  if command -v ffprobe >/dev/null; then
    ffprobe -v error -show_entries stream=codec_name,profile,width,height,pix_fmt,r_frame_rate,avg_frame_rate,nb_frames,color_transfer,color_primaries,color_space,bit_rate:format=duration,size \
      -of default=noprint_wrappers=1 "$OUT/clips/$name.mp4" > "$OUT/clips/$name.ffprobe.txt" 2>&1
  fi
}

pull_proxy() {  # name: copy the proxy of the take rec-<name> made (Movies/Reelmark/Proxy/<clip>_proxy.mp4)
  local name=$1 uri path proxy
  uri=$(grep -o '"clip": *"[^"]*"' "$OUT/$name.json" 2>/dev/null | sed 's/.*"\(content[^"]*\)"/\1/; s#\\/#/#g')
  [ -n "$uri" ] || return 0
  path=$(adb shell content query --uri "$uri" --projection _data 2>/dev/null | sed -n 's/.*_data=\(.*\)$/\1/p' | tr -d '\r')
  [ -n "$path" ] || return 0
  proxy="$(dirname "$path")/Proxy/$(basename "$path" .mp4)_proxy.mp4"
  for _ in 1 2 3 4 5 6 7 8 9 10; do   # the proxy is finished a moment after the clip
    adb shell ls "$proxy" >/dev/null 2>&1 && break
    sleep 1
  done
  adb pull "$proxy" "$OUT/clips/$name.proxy.mp4" >/dev/null 2>&1 || { echo "   (no proxy file for $name)" | tee -a "$LOG"; return 0; }
  if command -v ffprobe >/dev/null; then
    ffprobe -v error -show_entries stream=codec_name,profile,width,height,pix_fmt,color_transfer,color_primaries:format=duration \
      -of default=noprint_wrappers=1 "$OUT/clips/$name.proxy.mp4" > "$OUT/clips/$name.proxy.ffprobe.txt" 2>&1
  fi
  if command -v ffmpeg >/dev/null; then   # one frame of each, to compare the clip (log) with the proxy (look)
    ffmpeg -v error -ss 2 -i "$OUT/clips/$name.mp4" -frames:v 1 -y "$OUT/clips/$name.frame.png" 2>>"$LOG"
    ffmpeg -v error -ss 2 -i "$OUT/clips/$name.proxy.mp4" -frames:v 1 -y "$OUT/clips/$name.proxy.frame.png" 2>>"$LOG"
  fi
}

rec() {  # name lens hold_ms [extras...]: one take with the given settings
  local name=$1 lens=$2 hold=$3; shift 3
  local run="${name}_$(date +%s)"
  echo "   $name (lens $lens) $*" | tee -a "$LOG"
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.CineActivity --es record_test "$run" --ei lens "$lens" --el hold_ms "$hold" "$@" >/dev/null
  if run_wait "$run" $(( 45 + hold / 1000 )); then
    mv "$OUT/$run.json" "$OUT/rec-$name.json"
    adb pull "$FILES/$run.png" "$OUT/rec-$name.png" >/dev/null 2>&1
    pull_clip "rec-$name"
  fi
}

say "Lens list (one short take per lens)"
seen=""
for i in 0 1 2 3 4 5 6 7; do
  rec "lens$i" "$i" 2500
  l=$(grep -o '"lens": *"[^"]*"' "$OUT/rec-lens$i.json" 2>/dev/null | cut -d'"' -f4)
  [ -z "$l" ] && break
  case "$seen" in *"|$l|"*) rm -f "$OUT/rec-lens$i".*; rm -f "$OUT/clips/rec-lens$i".*; break;; esac
  seen="$seen|$l|"
done
LENSES=$(echo "$seen" | tr -s '|' '\n' | grep -c .)
echo "   $LENSES lenses" | tee -a "$LOG"

say "Codecs and colour on lens 0 (each 4 s)"
rec h264        0 4000 --es codec h264 --es colour_mode none
rec hevc        0 4000 --es codec hevc --es colour_mode none
rec hevc10      0 4000 --es codec hevc10 --es colour_mode none
rec hlg         0 4000 --es codec hlg --es colour_mode none
rec av1         0 4000 --es codec av1 --es colour_mode none
rec log-look    0 4000 --es codec hevc --es colour_mode log --es lut b:rm709
rec look        0 4000 --es codec hevc --es colour_mode look --es lut b:rm709
rec look-hevc10 0 4000 --es codec hevc10 --es colour_mode look --es lut b:rm709
rec proxy       0 4000 --es codec hevc --es colour_mode none --ez proxy true
# the look in the proxy only (#212): the clip stays RM Log, the proxy carries RM Rich
rec proxy-look  0 6000 --es codec hevc --es colour_mode log --es lut b:rmrich --ez proxy true --ez look_in_proxy true
pull_proxy rec-proxy-look
rec fps60       0 4000 --es codec hevc --es colour_mode none --ei fps 60
rec vertical    0 4000 --es codec hevc --es colour_mode none --ez vertical true

say "Stills during a take (10 s, 3 stills each)"
for f in jpeg heic avif png webp jxl dng; do
  rec "stills-$f" 0 10000 --es codec hevc --es colour_mode none --es still_format "$f" --ei stills 3
done

say "Long take (60 s, checks dropped frames and file splitting)"
rec long60 0 60000 --es codec hevc --es colour_mode none --ez proxy false

# put the settings back to everyday ones
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --es record_test "reset_$(date +%s)" --el hold_ms 500 --es codec hevc --es colour_mode none --ez proxy false --ez vertical false --ei fps 24 --es still_format jpeg >/dev/null
sleep 15

# ---- 6. speed -----------------------------------------------------------------------------------
say "Cold start, 5 times"
for i in 1 2 3 4 5; do
  adb shell am force-stop $PKG; sleep 1
  adb shell am start -W -n $PKG/.CineActivity 2>&1 | grep -E "TotalTime|WaitTime" | tr -d '\r' | tee -a "$OUT/coldstart.txt"
  sleep 3
done
adb shell dumpsys gfxinfo $PKG > "$OUT/gfxinfo.txt" 2>&1

# ---- 7. logs and the archive ----------------------------------------------------------------------
adb logcat -d -s Reelmark:V AndroidRuntime:E CameraService:W Camera2ClientBase:W > "$OUT/logcat-reelmark.txt" 2>&1
adb logcat -d > "$OUT/logcat-full.txt" 2>&1
adb shell am force-stop $PKG
# the clips can be big: keep their ffprobe text and drop the video unless REELMARK_KEEP_CLIPS=1
if [ "${REELMARK_KEEP_CLIPS:-0}" != "1" ]; then rm -f "$OUT"/clips/*.mp4; fi
tar -czf "phone-results/$STAMP.tar.gz" -C phone-results "$STAMP"
echo
say "Done: phone-results/$STAMP.tar.gz ($(du -h "phone-results/$STAMP.tar.gz" | cut -f1))"
echo "Send that file back (or the folder phone-results/$STAMP). The test clips also stay on the phone in Movies/."
