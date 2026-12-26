#!/usr/bin/env bash
# Test Reelmark on a real phone from Linux (written for Fedora) and pack the results into one
# archive to hand back. See docs/PHONE-TESTING.md.
#
#   bash tools/phone-test.sh [path/to/reelmark-*-debug-with-test-hooks.apk [path/to/reelmark-*-release.apk]]
#
# Without an APK argument the newest debug APK is downloaded from the GitHub Releases page.
# Needs: adb (dnf install android-tools), curl; optional: ffprobe (dnf install ffmpeg-free), jq.
# It only installs Reelmark, grants its permissions and drives its own test hooks; it changes no
# phone setting for good (Reelmark's own settings are put back as they were at the end; the screen
# rotation, forced only for the screenshot step, is given back to the system). Each run writes
# into phone-results/<time>/ and makes phone-results/<time>.tar.gz.
set -u -o pipefail
# a dry run (1.1.8, #465): the checks this run writes into checks.txt, then nothing else
if [ "${1:-}" = "--list-checks" ]; then
  grep -oE '(^|[^a-z_.])check "?[a-z0-9_$-]+' "$0" | sed 's/.*check //' | tr -d '"' | sort -u
  exit 0
fi

# ---- the 1.1.x checks (1.1.8, #465), each on its own step's lines of the log only (1.1.9, #474:
# they read the whole run's log, so an earlier slow take failed meter-poll and the screen tour's
# forced turns passed labels-turned without the hand-held step). Each takes the log and the number
# of lines it had before the step began.
log_lines() { [ -f "$1" ] && wc -l < "$1" | tr -d ' ' || echo 0; }
log_from() { tail -n +"$(( $2 + 1 ))" "$1" 2>/dev/null; }   # log, lines before the step
check_viewer_log() {   # log, lines before
  local vl
  vl=$(log_from "$1" "$2" | grep -cE "viewer: (clip|photo)" || true)
  check viewer "$([ "${vl:-0}" -ge 3 ] && echo 1 || echo 0)" "$vl viewer opens logged for clip, VP9, photo and RAW + JPEG (screens/viewer-*.png)"
}
check_meter_log() {   # log, lines before, what the VP9 take recorded, where to keep the step's meter lines
  local ml longest lag lagmax
  ml=$(log_from "$1" "$2" | grep -E "meter during the take|WebM sound read lag|take meter chain|meter during the MP4 take|\(#522\)" || true)
  [ -n "${4:-}" ] && printf '%s\n' "$ml" > "$4"
  longest=$(printf '%s\n' "$ml" | grep -oE "the longest [0-9.]+ ms \([0-9]+ polls" | grep -oE "[0-9.]+ ms" | tr -d ' ms' | sort -n | tail -1)
  if [ -n "$longest" ]; then
    check meter-poll "$(awk -v l="$longest" 'BEGIN { print (l <= 50) ? 1 : 0 }')" "the longest poll of the take meter ${longest} ms in the clap takes (want <= 50 ms; meter-log.txt)"
  else
    check meter-poll 0 "no 'meter during the take' poll line in the clap takes (a debug APK logs it every 5 s)"
  fi
  lag=$(printf '%s\n' "$ml" | grep -oE "WebM sound read lag: [0-9]+ ms on average, the longest [0-9]+ ms" | tail -1)
  if [ -n "$lag" ]; then
    lagmax=$(echo "$lag" | grep -oE "longest [0-9]+" | grep -oE "[0-9]+")
    check webm-read-lag "$([ "$lagmax" -le 100 ] && echo 1 || echo 0)" "$lag (want the longest <= 100 ms)"
  elif [ "${3:-}" = vp9 ]; then
    check webm-read-lag 0 "the VP9 take logged no sound read lag"
  else
    check webm-read-lag skip "no VP9 encoder: the take was recorded as ${3:-nothing}"
  fi
  # 1.3.5 (#522): a stretch where the VP9 take's sound went in as silence because its encoder fell behind (its start,
  # where it caught up and how long, or still behind at the end); none is wanted
  local st
  st=$(printf '%s\n' "$ml" | grep -F "(#522)" | sed 's/.*WebM sound: //' || true)
  if [ -n "$st" ]; then
    check webm-silence 0 "the VP9 encoder fell behind and sound went in as silence: $(printf '%s' "$st" | tr '\n' ';' | cut -c1-300)"
  elif [ "${3:-}" = vp9 ]; then
    check webm-silence 1 "no stretch of the VP9 take's sound went in as silence"
  else
    check webm-silence skip "no VP9 encoder: the take was recorded as ${3:-nothing}"
  fi
  # 1.3.0 (#499): the meter's whole chain, from the sound captured to the meter drawn, for each take
  local kind name ch avg src
  for kind in "MP4 take" "VP9 take"; do
    name="meter-chain-$(echo "$kind" | cut -c1-3 | tr 'A-Z' 'a-z')"
    ch=$(printf '%s\n' "$ml" | grep -F "take meter chain (#499, $kind" | tail -1)
    avg=$(printf '%s\n' "$ch" | grep -oE "sound to screen [0-9]+ ms on average" | grep -oE "[0-9]+")
    if [ -n "$avg" ]; then
      check "$name" "$([ "$avg" -le 100 ] && echo 1 || echo 0)" "$(printf '%s' "$ch" | sed 's/.*: //') (want <= 100 ms on average)"
    elif [ -n "$ch" ]; then
      check "$name" skip "$(printf '%s' "$ch" | sed 's/.*: //') (MediaRecorder's peak carries no capture time)"
    else
      check "$name" 0 "no 'take meter chain' line for the $kind (a debug APK logs it every 5 s)"
    fi
  done
  src=$(printf '%s\n' "$ml" | grep -oE "meter during the MP4 take: .*" | tail -1)
  [ -n "$src" ] && echo "   $src"
  return 0
}
check_zoom_log() {   # log, lines before (1.3.0, #498)
  local zl
  zl=$(log_from "$1" "$2" | grep -E "zoom test:|zoom [0-9.]+x in the request|Reelmark's crop|zoom on physical lens" || true)
  printf '%s\n' "$zl" | sed 's/^.*Reelmark[^:]*: /   /' | tail -6
  if printf '%s\n' "$zl" | grep -qE "zoom 2\.00x in the request|zoom 2\.0x: Reelmark's crop"; then
    check zoom 1 "the main lens zoomed to 2x ($(printf '%s\n' "$zl" | grep -oE "zoom 2\.0+x[^(]*" | tail -1); screens/zoom-2x.png)"
  else
    check zoom 0 "no 2x zoom logged for the main lens (screens/zoom-2x.png)"
  fi
}
check_labels_log() {   # log, lines before
  local tl
  tl=$(log_from "$1" "$2" | grep -c "labels turned -\?90\|controls turned -\?90" || true)   # 1.2.2 logs the whole controls' turn
  check labels-turned "$([ "${tl:-0}" -ge 1 ] && echo 1 || echo 0)" "${tl:-0} 'labels turned' lines for a quarter turn in the hand-held step (screens/turned-labels.png)"
}
# a dry run of the 1.1.x checks on a saved log, no phone needed (#474):
#   bash tools/phone-test.sh --checks-on-log <log> <lines before the viewer> <before the clap takes> <before the turned labels> [VP9 take's codec]
if [ "${1:-}" = "--checks-on-log" ]; then
  check() { case "$2" in 1) echo "PASS $1: $3";; skip) echo "SKIP $1: $3";; *) echo "FAIL $1: $3";; esac; }
  check_viewer_log "$2" "$3"
  check_meter_log "$2" "$4" "${6:-vp9}" ""
  check_labels_log "$2" "$5"
  check_zoom_log "$2" 0   # 1.3.0 (#498)
  exit 0
fi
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
# Git Bash on Windows rewrites arguments that look like paths (/sdcard/... becomes
# C:/Program Files/Git/sdcard/...), so every phone path would miss; turn that off (no effect on Linux)
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'
# a phone named in ANDROID_SERIAL is used even if adb also lists an emulator; otherwise exactly one
if [ -n "${ANDROID_SERIAL:-}" ]; then
  [ "$(adb -s "$ANDROID_SERIAL" get-state 2>/dev/null)" = device ] && n=1 || n=0
else
  n=$(adb devices | awk 'NR>1 && $2=="device"' | wc -l)
fi
if [ "$n" -ne 1 ]; then
  adb devices
  echo "Connect exactly one phone with USB debugging on and accept the 'Allow USB debugging' prompt,"
  echo "or name it: ANDROID_SERIAL=<serial from adb devices> bash tools/phone-test.sh (see docs/PHONE-TESTING.md)."
  exit 1
fi
# every adb call goes to that phone, even if adb also lists offline or unauthorised entries
export ANDROID_SERIAL="${ANDROID_SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"

# ---- 1. the APK -------------------------------------------------------------------------------
APK="${1:-}"
# the release APK of the same version, for the cold start of what people install (0.5.2: the
# debug build with its test hooks starts slower); optional second argument, else downloaded
RELEASE_APK="${2:-}"
if [ -z "$APK" ]; then
  say "Downloading the newest debug APK from github.com/$REPO"
  url=$(curl -fsSL "https://api.github.com/repos/$REPO/releases?per_page=1" |
        grep -o '"browser_download_url": *"[^"]*debug-with-test-hooks\.apk"' | head -1 | sed 's/.*"\(http[^"]*\)"/\1/')
  [ -n "$url" ] || { echo "No debug APK found on the Releases page; pass one as an argument."; exit 1; }
  APK="$OUT/$(basename "$url")"
  curl -fL -o "$APK" "$url" || exit 1
  # the release build is published as reelmark-<version>.apk (#341: the old pattern never matched)
  rurl=$(curl -fsSL "https://api.github.com/repos/$REPO/releases?per_page=1" |
         grep -o '"browser_download_url": *"[^"]*/reelmark-[0-9.]*\.apk"' | head -1 | sed 's/.*"\(http[^"]*\)"/\1/')
  if [ -n "$rurl" ]; then RELEASE_APK="$OUT/$(basename "$rurl")"; curl -fsL -o "$RELEASE_APK" "$rurl" || RELEASE_APK=""; fi
  [ -n "$RELEASE_APK" ] || echo "   (no release APK found on the Releases page: the release cold start is left out)" | tee -a "$LOG"
fi
say "Installing $APK"
# the install's own answer decides (#219): a failed install must never test an older Reelmark
inst=$(adb install -r -g "$APK" 2>&1); echo "$inst" >> "$LOG"
case "$inst" in
  *Success*) echo "   installed";;
  *) echo "$inst"
     echo "Install failed. If it says UPDATE_INCOMPATIBLE or signatures don't match, a Reelmark built"
     echo "elsewhere is installed: uninstall it first with  adb uninstall $PKG  and run this again."
     exit 1;;
esac
for p in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION READ_MEDIA_VIDEO READ_MEDIA_IMAGES; do
  adb shell pm grant $PKG android.permission.$p >/dev/null 2>&1
done
# your own Reelmark settings, kept in the archive and put back at the end (0.5.1); every take below
# starts from automatic exposure, white balance and focus with no lock (run 2: one long press's
# AE/AF lock stayed on and every later take was dark)
adb shell am force-stop $PKG
adb exec-out run-as $PKG cat shared_prefs/reelmark.xml > "$OUT/settings-before.xml" 2>>"$LOG" || true
[ -s "$OUT/settings-before.xml" ] || rm -f "$OUT/settings-before.xml"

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
# Reelmark's log for the whole run, written as it happens (the phone's log buffer is too small to
# hold 15 minutes); stopped at the end
# every Reelmark tag, plus the engine line that gives keys back (#165) and the camera service (#231)
adb logcat -v time -s Reelmark:V CameraController2:I ClipRecorder:V FramePipeline:V StillWriter:V SelfTest:V LensCatalog:V \
  JxlNative:V rmjxl:V MediaScreen:V MediaViewer:V AudioMeter:V WebmWriter:V \
  AndroidRuntime:E CameraService:W Camera2ClientBase:W > "$OUT/logcat-reelmark.txt" 2>&1 &
LOGCAT_PID=$!
# on any exit, Ctrl-C and a dropped USB link included: the phone's rotation and your Reelmark
# settings come back (#351)
rot_auto=""; rot_user=""; settings_back=0
restore_phone() {
  if [ -n "$rot_auto" ]; then
    # with the cable pulled these fail: then the commands to run once the phone is back (#365)
    if ! { timeout 10 adb shell settings put system user_rotation "${rot_user:-0}" >/dev/null 2>&1 &&
           timeout 10 adb shell settings put system accelerometer_rotation "${rot_auto:-1}" >/dev/null 2>&1; }; then
      {
        echo "   The phone didn't answer, so its screen rotation is still forced. Once it is connected again, run:"
        echo "     adb shell settings put system user_rotation ${rot_user:-0}"
        echo "     adb shell settings put system accelerometer_rotation ${rot_auto:-1}"
      } | tee -a "$LOG"
    fi
    rot_auto=""
  fi
  if [ "$settings_back" = 0 ] && [ -s "$OUT/settings-before.xml" ]; then
    settings_back=1
    timeout 20 adb shell am force-stop $PKG >/dev/null 2>&1
    if timeout 20 adb exec-in run-as $PKG sh -c 'cat > shared_prefs/reelmark.xml' < "$OUT/settings-before.xml" 2>>"$LOG"; then
      echo "   your Reelmark settings are back as they were before the run" | tee -a "$LOG"
    else
      {
        echo "   (couldn't put your Reelmark settings back; they stay at the test's: automatic exposure)"
        echo "   Once the phone is connected again, run:"
        echo "     adb exec-in run-as $PKG sh -c 'cat > shared_prefs/reelmark.xml' < \"$OUT/settings-before.xml\""
      } | tee -a "$LOG"
    fi
  fi
}
trap 'kill $LOGCAT_PID 2>/dev/null; restore_phone' EXIT
trap 'exit 130' INT TERM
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
# the self-test writes exactly the name it is given, so give it a new one ending in .json each run (#218)
st="selftest_$(date +%s)"
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --es self_test "$st.json" --ez exposure_auto true --es capture_mode video >/dev/null
run_wait "$st" 300 && mv "$OUT/$st.json" "$OUT/selftest.json"

# ---- 5. record tests ----------------------------------------------------------------------------
# ffprobe describes the clips; said once when it is missing (1.4.3, #558: the clip checks were skipped silently)
command -v ffprobe >/dev/null || echo "   (ffprobe not found: the clips are not described and their checks are skipped; dnf install ffmpeg-free)" | tee -a "$LOG"

pull_clip() {  # name: copy the clip a record test made and describe it with ffprobe
  local name=$1 uri path
  uri=$(grep -o '"clip": *"[^"]*"' "$OUT/$name.json" 2>/dev/null | sed 's/.*"\(content[^"]*\)"/\1/; s#\\/#/#g')
  [ -n "$uri" ] || return 0
  path=$(adb shell content query --uri "$uri" --projection _data 2>/dev/null | sed -n 's/.*_data=\(.*\)$/\1/p' | tr -d '\r')
  [ -n "$path" ] || return 0
  local ext=mp4; case "$path" in *.webm) ext=webm;; esac   # 1.1.0: VP9 clips are WebM (#299)
  adb pull "$path" "$OUT/clips/$name.$ext" >/dev/null 2>&1 || return 0
  if command -v ffprobe >/dev/null; then
    ffprobe -v error -show_entries stream=codec_name,profile,width,height,pix_fmt,r_frame_rate,avg_frame_rate,nb_frames,color_transfer,color_primaries,color_space,bit_rate:format=duration,size \
      -of default=noprint_wrappers=1 "$OUT/clips/$name.$ext" > "$OUT/clips/$name.ffprobe.txt" 2>&1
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

# Every take starts from the same everyday settings, then adds its own (#220): record-test settings
# stay saved, so without this a 60 fps or vertical take would leak into the takes after it.
# (0.4.0: the clip's shape follows how the phone is held, and the size is 1080p; older APKs ignore
# clip_shape and resolution)
# (0.5.0: the Video mode, and no timelapse; older APKs ignore capture_mode and lapse_s)
BASE=(--es codec hevc --es colour_mode none --es lut b:rm709 --ez proxy false --ez look_in_proxy true
      --ez vertical false --es clip_shape auto --es resolution 1080 --ei fps 24 --es still_format jpeg
      --es capture_mode video --es lapse_s 0 --ez exposure_auto true
      --ez fractional false --ez track false   # 1.1.0 (#299, #297); older APKs ignore them
      --es video_frame 16:9 --es video_frame_custom 2.39:1 --es photo_aspect 4:3)   # 1.4.3 (#558): a frame or photo
      # shape a test set stayed for the takes after it

rec() {  # name lens hold_ms [extras...]: one take with the given settings
  local name=$1 lens=$2 hold=$3; shift 3
  local run="${name}_$(date +%s)"
  echo "   $name (lens $lens) $*" | tee -a "$LOG"
  adb shell am force-stop $PKG
  # takes on the main lens also pass main_lens (0.3.0 and later), so the app's own rule picks the
  # lens even if the lens list missed it (#248); older APKs go by the index
  local mx=(); [ -n "${ON_MAIN:-}" ] && [ "$lens" = "$MAIN" ] && mx=(--ez main_lens true)
  adb shell am start -n $PKG/.CineActivity --es record_test "$run" --ei lens "$lens" "${mx[@]}" --el hold_ms "$hold" "${BASE[@]}" "$@" >/dev/null
  if run_wait "$run" $(( 45 + hold / 1000 )); then
    mv "$OUT/$run.json" "$OUT/rec-$name.json"
    adb pull "$FILES/$run.png" "$OUT/rec-$name.png" >/dev/null 2>&1
    pull_clip "rec-$name"
  fi
}

say "Lens list (one short take per lens)"
# A lens that gives no result is noted and the list goes on (#232); the list ends at a lens name
# seen before (an index past the last lens records on the current one) or after two misses in a row.
seen=""; failed=""; misses=0; declare -a names
for i in 0 1 2 3 4 5 6 7; do
  rec "lens$i" "$i" 2500
  l=$(grep -o '"lens": *"[^"]*"' "$OUT/rec-lens$i.json" 2>/dev/null | cut -d'"' -f4)
  if [ -z "$l" ]; then
    failed="$failed $i"; misses=$((misses + 1))
    echo "   lens$i: no result" | tee -a "$LOG"
    [ "$misses" -ge 2 ] && break
    continue
  fi
  misses=0
  case "$seen" in *"|$l|"*) ;; *) names[$i]="$l";; esac
  case "$seen" in *"|$l|"*) rm -f "$OUT/rec-lens$i".*; rm -f "$OUT/clips/rec-lens$i".*; break;; esac
  seen="$seen|$l|"
done
LENSES=$(echo "$seen" | tr -s '|' '\n' | grep -c .)
# The main lens (#240): lenses are listed widest first, so index 0 is often the ultra-wide. Take
# the back lens named as the wide (W) one, otherwise the back lens nearest 26 mm, otherwise 0.
MAIN=0; best=999
for i in "${!names[@]}"; do
  n="${names[$i]}"
  case "$n" in Back*) ;; *) continue;; esac
  case "$n" in *" W "*) MAIN=$i; best=-1; break;; esac
  mm=$(echo "$n" | grep -o '[0-9]\+mm' | head -1 | tr -d m)
  [ -n "$mm" ] || continue
  d=$(( mm > 26 ? mm - 26 : 26 - mm ))
  if [ "$d" -lt "$best" ]; then best=$d; MAIN=$i; fi
done
echo "   main lens: index $MAIN (${names[$MAIN]:-unknown}); the app's own choice is logged as 'main lens for the test'" | tee -a "$LOG"
ON_MAIN=1
echo "   $LENSES lenses${failed:+ (no result for lens index$failed)}" | tee -a "$LOG"

say "Codecs and colour on the main lens (each 4 s)"
rec h264        "$MAIN" 4000 --es codec h264 --es colour_mode none
rec hevc        "$MAIN" 4000 --es codec hevc --es colour_mode none
rec hevc10      "$MAIN" 4000 --es codec hevc10 --es colour_mode none
rec hlg         "$MAIN" 4000 --es codec hlg --es colour_mode none
rec av1         "$MAIN" 4000 --es codec av1 --es colour_mode none
rec log-look    "$MAIN" 4000 --es codec hevc --es colour_mode log --es lut b:rm709
rec look        "$MAIN" 4000 --es codec hevc --es colour_mode look --es lut b:rm709
rec look-hevc10 "$MAIN" 4000 --es codec hevc10 --es colour_mode look --es lut b:rm709
rec proxy       "$MAIN" 4000 --es codec hevc --es colour_mode none --ez proxy true
# the look in the proxy only (#212): the clip stays RM Log, the proxy carries RM Rich
rec proxy-look  "$MAIN" 6000 --es codec hevc --es colour_mode log --es lut b:rmrich --ez proxy true --ez look_in_proxy true
pull_proxy rec-proxy-look
rec fps60       "$MAIN" 4000 --es codec hevc --es colour_mode none --ei fps 60
rec vertical    "$MAIN" 4000 --es codec hevc --es colour_mode none --ez vertical true
# 0.4.0: 4K where the phone has it (by its short side), and a landscape clip while the phone is
# upright or flat: the 16:9 part of the upright picture, recorded at that size, never scaled up
rec 4k          "$MAIN" 4000 --es codec hevc --es colour_mode none --es resolution 2160
rec landscape-upright "$MAIN" 4000 --es codec hevc --es colour_mode none --es clip_shape landscape
# 0.5.1: a take as if the phone were held sideways (it lies on the table): a landscape clip of the
# whole picture; its JSON gives 'held' and the share of the width and height it shows (view_w, view_h)
rec landscape-sideways "$MAIN" 4000 --es codec hevc --es colour_mode none --ei test_orientation 90
rec landscape-sideways-4k "$MAIN" 4000 --es codec hevc --es colour_mode none --ei test_orientation 90 --es resolution 2160

# ---- 1.1.0: fractional rates, VP9, track mode, colour profiles ----------------------------------
say "1.1.0: 23.976, 29.97, VP9, track mode and the colour profiles (each 4-8 s)"
# fractional rates (#299): the camera runs at 24 / 30, the GPU pipeline keeps 1000 frames in 1001
# and stamps them 1001/24000 s (1001/30000 s) apart; the clip's rate should read 24000/1001 (30000/1001)
rec fps23976    "$MAIN" 8000 --ei fps 24 --ez fractional true
rec fps2997     "$MAIN" 8000 --ei fps 30 --ez fractional true
# VP9 in WebM (#299), Reelmark's own encoder and muxer with Opus sound; where the phone has no VP9
# encoder the take falls back to H.264 (codec_recorded says which; Settings greys VP9 with the reason)
rec vp9         "$MAIN" 6000 --es codec vp9
# track mode (#297): the clip, plus <clip>_track.csv (poses at up to 200 Hz, frame-matched) and
# <clip>_lens.json (intrinsics) in Documents/Reelmark, pulled beside the clip
rec track       "$MAIN" 8000 --ez track true
tn=$(grep -o '"track_name": *"[^"]*"' "$OUT/rec-track.json" 2>/dev/null | cut -d'"' -f4); tn=${tn%.*}
if [ -n "$tn" ]; then
  sleep 2   # the files are saved a moment after the clip
  adb pull "/sdcard/Documents/Reelmark/${tn}_track.csv" "$OUT/clips/rec-track_track.csv" >/dev/null 2>&1 || echo "   (no track CSV)" | tee -a "$LOG"
  adb pull "/sdcard/Documents/Reelmark/${tn}_lens.json" "$OUT/clips/rec-track_lens.json" >/dev/null 2>&1 || echo "   (no lens JSON)" | tee -a "$LOG"
fi
# colour profiles (#301): the camera's tone curve; the log ones are recorded as log with the view LUT
# on screen (the take's PNG shows the screen, a frame of each clip shows what was recorded). The last
# take puts Standard back for the takes after these.
for p in flat loglow logstrong log standard; do
  rec "profile-$p" "$MAIN" 4000 --es colour_profile "$p"
  if command -v ffmpeg >/dev/null && [ -f "$OUT/clips/rec-profile-$p.mp4" ]; then
    ffmpeg -v error -ss 2 -i "$OUT/clips/rec-profile-$p.mp4" -frames:v 1 -y "$OUT/clips/rec-profile-$p.frame.png" 2>>"$LOG"
  fi
done

# 0.5.0: on a GPU without 10-bit surfaces (the test phone) the hevc10 and hlg takes above now go
# straight from the camera to the encoder (#261): their JSON and the log say 'direct'; ffprobe
# should show hevc Main 10 (yuv420p10le) and, for hlg, arib-std-b67 / bt2020
say "Slow motion and timelapse (0.5.0)"
# 120 and 240 fps where the main lens lists them, through a high-speed session (#162); a rate the
# lens doesn't offer is brought down to one it does (the log says which)
rec slowmo120   "$MAIN" 4000 --es codec hevc --es colour_mode none --ei fps 120
rec slowmo240   "$MAIN" 4000 --es codec hevc --es colour_mode none --ei fps 240
# a frame every 0.5 s for 10 s: about a 0.8 s clip at 24 fps, no sound
rec timelapse   "$MAIN" 10000 --es codec hevc --es colour_mode none --es lapse_s 0.5

# ---- what the clips must be (0.5.2, real-phone run 3) --------------------------------------------
# one line each, PASS or FAIL, into checks.txt (needs ffprobe)
probe() { grep -m1 "^$2=" "$OUT/clips/rec-$1.ffprobe.txt" 2>/dev/null | cut -d= -f2 | tr -d '\r'; }
# 1.3.1 (#494): the 2.39:1 take's frame, from the clip itself where ffprobe is here, else what the app recorded
ratio_check() {
  local w h
  w=$(probe ratio-239 width); h=$(probe ratio-239 height)
  [ -z "$w" ] && w=$(took ratio-239 size | cut -dx -f1) && h=$(took ratio-239 size | cut -dx -f2)
  if [ -n "$w" ] && [ "${h:-0}" -gt 0 ] 2>/dev/null; then
    check ratio-video "$(awk -v w="$w" -v h="$h" 'BEGIN { r = w / h; if (r < 1) r = 1 / r; print (r > 2.36 && r < 2.42) ? 1 : 0 }')" "the 2.39:1 take is ${w}x${h}"
  else
    check ratio-video 0 "no size for the 2.39:1 take"
  fi
}
# >>> meter_source_verdict (1.4.5, #574): the source check's line ends in a fixed token: result=kept passes, result=none
# fails (the person talked, so the two sources should have been compared), no line or no token is a skip
meter_source_verdict() {
  case "$1" in
    *"; result=kept") echo 1;;
    *"; result=none") echo 0;;
    *) echo skip;;
  esac
}
# <<< meter_source_verdict
check() {  # name, ok (0/1/skip), what
  case "$2" in
    1) echo "PASS $1: $3";;
    skip) echo "SKIP $1: $3";;
    *) echo "FAIL $1: $3";;
  esac | tee -a "$OUT/checks.txt" "$LOG"
}
# what a take really recorded, from its JSON (0.5.3, #349): codec_recorded, capture_fps
took() { grep -o "\"$2\": *[^,}]*" "$OUT/rec-$1.json" 2>/dev/null | head -1 | sed 's/.*: *//; s/"//g' | tr -d '\r'; }
# what the lens lists (1.0.0, #357): lens_high_speed (a list), lens_hlg10, lens_ten_bit; SKIP only
# when the lens doesn't list what was asked, else a lower rate or another codec is a FAIL
lists() { grep -o "\"lens_high_speed\": *\[[^]]*\]" "$OUT/rec-$1.json" 2>/dev/null | grep -qw "$2"; }
if command -v ffprobe >/dev/null; then
  say "Checks of the clips"
  # 10-bit straight from the camera: really 10 bits (run 3: Main 10 holding 8-bit pictures)
  # (a take the lens or encoder can't make as asked is lowered by design: SKIP with what it recorded)
  pf=$(probe hevc10 pix_fmt); cr=$(took hevc10 codec_recorded)
  if [ -n "$cr" ] && [ "$cr" != hevc10 ]; then
    if [ "$(took hevc10 lens_ten_bit)" = true ]; then check hevc10 0 "recorded as $cr, though the lens lists a 10-bit output"
    else check hevc10 skip "recorded as $cr: this lens lists no 10-bit output"; fi
  else check hevc10 "$([[ "$pf" == *10le ]] && echo 1 || echo 0)" "pix_fmt $pf (want yuv420p10le)"; fi
  # HLG straight from the camera: 10 bits, HLG and BT.2020 tags
  pf=$(probe hlg pix_fmt); tr=$(probe hlg color_transfer); pr=$(probe hlg color_primaries); cr=$(took hlg codec_recorded)
  if [ -n "$cr" ] && [ "$cr" != hlg ]; then
    if [ "$(took hlg lens_hlg10)" = true ]; then check hlg 0 "recorded as $cr, though the lens lists HLG10"
    else check hlg skip "recorded as $cr: this lens lists no HLG10"; fi
  else check hlg "$([[ "$pf" == *10le && "$tr" == arib-std-b67 && "$pr" == bt2020 ]] && echo 1 || echo 0)" "pix_fmt $pf, transfer $tr, primaries $pr (want 10le, arib-std-b67, bt2020)"; fi
  # slow motion: as many frames as the rate captured in 4 s (written to play at 30 fps, slowed)
  for r in 120 240; do
    nf=$(probe slowmo$r nb_frames); fr=$(probe slowmo$r avg_frame_rate); cf=$(took slowmo$r capture_fps); cf=${cf%%.*}
    if [ -n "$cf" ] && [ "${cf:-0}" -lt "$r" ]; then
      if lists slowmo$r "$r"; then check slowmo$r 0 "recorded at ${cf} fps, though the lens lists $r fps"
      else check slowmo$r skip "the lens lists no $r fps: recorded at ${cf} fps"; fi
    else check slowmo$r "$([ "${nf:-0}" -ge $(( r * 4 * 7 / 10 )) ] && echo 1 || echo 0)" "$nf frames for 4 s at $r fps (want about $(( r * 4 ))), plays at $fr"; fi
  done
  # timelapse: one frame every 0.5 s for 10 s, at 24 fps (run 3: 235 frames in 0.82 s); and short:
  # 20 frames spread over 10 s would be a clip in real time (#348)
  nf=$(probe timelapse nb_frames); du=$(probe timelapse duration)
  short=$(awk -v d="${du:-99}" 'BEGIN { print (d <= 1.2) ? 1 : 0 }')
  check timelapse "$([ "${nf:-0}" -ge 15 ] && [ "${nf:-0}" -le 26 ] && [ "$short" = 1 ] && echo 1 || echo 0)" "$nf frames, ${du:-?} s (want about 20 frames, 0.8 s)"
  # 1.1.0 (#299): fractional rates as recorded (a take straight from the camera keeps the whole rate: SKIP)
  for t in "fps23976 23.976" "fps2997 29.97"; do
    read -r tk want <<<"$t"
    rt=$(took "$tk" rate); fr=$(probe "$tk" avg_frame_rate)
    v=$(awk -v f="${fr:-0/1}" 'BEGIN { split(f, a, "/"); if (a[2] + 0 == 0) print 0; else printf "%.3f", a[1] / a[2] }')
    if [ "$(took "$tk" direct)" = true ]; then check "$tk" skip "a take straight from the camera keeps the whole rate (rate $rt)"
    else check "$tk" "$(awk -v v="$v" -v w="$want" -v r="$rt" 'BEGIN { print (r == w && v > w - 0.03 && v < w + 0.03) ? 1 : 0 }')" "rate $rt, clip ${v} fps ($fr) (want $want)"; fi
  done
  # VP9 in WebM where the phone has a VP9 encoder
  cr=$(took vp9 codec_recorded); cn=$(probe vp9 codec_name)
  if [ "$cr" = vp9 ]; then check vp9 "$([ "$cn" = vp9 ] && echo 1 || echo 0)" "codec $cn in $(ls "$OUT"/clips/rec-vp9.* 2>/dev/null | grep -o 'webm\|mp4' | head -1) (want vp9 in webm)"
  else check vp9 skip "recorded as ${cr:-?}: this phone has no VP9 encoder for this size and rate (see codecs.txt)"; fi
  # track mode: poses for the whole take, frame numbers up to the clip's length, and the lens file
  rows=$(took track track_rows); csv="$OUT/clips/rec-track_track.csv"; js="$OUT/clips/rec-track_lens.json"
  lastf=$(tail -1 "$csv" 2>/dev/null | cut -d, -f2); nf=$(probe track nb_frames)
  check track "$([ "${rows:-0}" -ge 400 ] && [ -s "$js" ] && grep -q fx_px "$js" && [ -n "$lastf" ] && [ $(( ${nf:-0} - ${lastf:-0} )) -ge -2 ] && [ $(( ${nf:-0} - ${lastf:-0} )) -le 3 ] && echo 1 || echo 0)" \
    "${rows:-0} poses (want 400+ for 8 s), last frame ${lastf:-?} of ${nf:-?}, lens JSON $([ -s "$js" ] && echo pulled || echo missing)"
  # colour profiles: the take recorded with the strength asked
  for t in "loglow low" "log normal" "logstrong strong"; do
    read -r pk want <<<"$t"
    check "profile-$pk" "$([ "$(took "profile-$pk" colour)" = log ] && [ "$(took "profile-$pk" log_strength)" = "$want" ] && echo 1 || echo 0)" \
      "colour $(took "profile-$pk" colour), strength $(took "profile-$pk" log_strength) (want log, $want)"
  done
  check profile-flat "$([ "$(took profile-flat colour)" = none ] && [ "$(took profile-flat colour_profile)" = flat ] && echo 1 || echo 0)" \
    "profile $(took profile-flat colour_profile), colour $(took profile-flat colour) (want flat, none: the camera's own flat curve)"
  # 8-bit clips tagged BT.709 throughout (run 3: the 4K clip said bt2020 primaries with bt709 transfer)
  for f in "$OUT"/clips/*.ffprobe.txt; do
    n=$(basename "$f" .ffprobe.txt); n=${n#rec-}
    case "$n" in *.proxy|stills-*) continue;; esac
    pf=$(probe "$n" pix_fmt); pr=$(probe "$n" color_primaries)
    case "$pf" in *10le|"") continue;; esac
    check "$n" "$([[ "$pr" != bt2020 ]] && echo 1 || echo 0)" "8-bit ($pf), primaries ${pr:-unknown} (want bt709 or unknown)"
  done
fi

# ---- the Photo mode (0.5.0, #273) ---------------------------------------------------------------
# Every picture starts from the same settings, then adds its own; the summary names the drive, the
# format, the pictures saved and the shutter lag. The newest DNG is pulled for a look in a RAW tool.
PBASE=(--es photo_format jpeg --es photo_drive single --es photo_aspect 4:3 --ei photo_timer 0 --ez exposure_auto true)
photo() {  # name [extras...]: one press of the shutter in the Photo mode, on the main lens
  local name=$1; shift
  local run="${name}_$(date +%s)"
  echo "   $name $*" | tee -a "$LOG"
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.CineActivity --es photo_test "$run.json" --ei lens "$MAIN" --ez main_lens true "${PBASE[@]}" "$@" >/dev/null
  # an HDR of a large sensor's frames takes a while (run 3: no result after 60 s): up to 200 s
  run_wait "$run" 200 && mv "$OUT/$run.json" "$OUT/photo-$name.json"
}
pull_newest() {  # ext name: copy the newest Pictures/Reelmark/*.<ext> as photos/<name>.<ext>
  local f
  f=$(adb shell "ls -t /sdcard/Pictures/Reelmark/*.$1 2>/dev/null | head -1" | tr -d '\r')
  [ -n "$f" ] && adb pull "$f" "$OUT/photos/$2.$1" >/dev/null 2>&1
}
mkdir -p "$OUT/photos"
say "Photo mode (JPEG, RAW, RAW+JPEG, burst, bracket, HDR, timer, long exposure, 16:9 HEIC)"
photo jpeg
pull_newest jpg photo-jpeg
photo raw --es photo_format raw
pull_newest dng photo-raw
photo raw-jpeg --es photo_format raw_jpeg
pull_newest dng photo-raw-jpeg
photo burst --es photo_drive burst --ei burst_n 5
photo bracket --es photo_drive bracket --ei bracket_n 3
photo hdr --es photo_drive hdr --ei hdr_n 4 --ez hdr_keep true
pull_newest jpg photo-hdr
photo timer --ei photo_timer 2
photo long --es photo_drive long --es long_kind light --ei long_s 5
pull_newest jpg photo-long
photo heic-169 --es photo_format heic --es photo_aspect 16:9

# ---- 1.3.1: photo timing (#495), a held burst (#496), custom ratios (#494) ------------------------
say "1.3.1: photo timing, a held burst and custom ratios (about 2 minutes)"
mkdir -p "$OUT/screens"
jv() { grep -o "\"$2\": *[^,}]*" "$OUT/photo-$1.json" 2>/dev/null | head -1 | sed 's/.*: *//; s/"//g' | tr -d '\r'; }
ja() { tr -d '\r\n ' < "$OUT/photo-$1.json" 2>/dev/null | grep -o "\"$2\":\[[^]]*\]" | head -1 | sed 's/.*://'; }   # arrays span lines
# five presses, each as soon as the shutter takes the next: how long each part takes
photo timing --ei presses 5
pic=$(jv timing press_to_picture_ms)
check photo-timing "$([ -n "$pic" ] && [ "$pic" -ge 0 ] 2>/dev/null && echo 1 || echo 0)" \
  "press to capture $(jv timing press_to_capture_ms) ms, to the picture ${pic:-?} ms, ready again $(ja timing press_to_ready_ms) ms, press to next press $(ja timing shot_intervals_ms) ms"
# the shutter held 2 s: a burst at up to 10 a second, one tile in Media
photo hold --el hold_burst_ms 2000 --ei hold_rate 10 --ei hold_max 50 --es hold_format jpeg --es shutter_hold burst
bt=$(jv hold burst_taken)
br=$(jv hold burst_rate); bc=$(jv hold burst_continuous)   # 1.4.3 (#557): the rate reached and whether the camera's burst ran
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --es open_tab media >/dev/null
sleep 6
adb exec-out screencap -p > "$OUT/screens/media-burst.png" 2>>"$LOG"
check burst-hold "$([ "${bt:-0}" -ge 3 ] 2>/dev/null && echo 1 || echo 0)" "${bt:-0} pictures in a 2 s hold, up to 10 a second (one 'Burst of' tile: screens/media-burst.png)"
# 1.4.4 (#573): the camera's continuous burst ran and reached at least 7 a second of the 10 set
check burst-rate "$(awk -v r="${br:-0}" -v c="${bc:-}" 'BEGIN { print (c == "true" && r + 0 >= 7) ? 1 : 0 }')" \
  "the held burst reached ${br:-?} a second (set 10, want >= 7), the camera's continuous burst: ${bc:-?}"
echo ">>> Hold the shutter in the Photo mode for about two seconds: did a burst run with a counter, and is it one tile in Media? Type what you saw:"
read -r burst_seen
echo "burst by hand: $burst_seen" | tee -a "$OUT/by-hand.txt"
# a custom photo shape (4:5) and a custom video frame (2.39:1)
photo ratio-45 --es photo_aspect custom --es photo_custom_ratio 4:5
pull_newest jpg photo-ratio-45
dims=$(file "$OUT/photos/photo-ratio-45.jpg" 2>/dev/null | grep -oE '[0-9]+ ?x ?[0-9]+' | tail -1 | tr -d ' ')
pw=${dims%x*}; ph=${dims#*x}
if [ -n "$dims" ] && [ "${ph:-0}" -gt 0 ] 2>/dev/null; then
  check ratio-photo "$(awk -v w="$pw" -v h="$ph" 'BEGIN { r = w / h; if (r > 1) r = 1 / r; print (r > 0.79 && r < 0.81) ? 1 : 0 }')" "the 4:5 photo is ${dims} (photos/photo-ratio-45.jpg)"
else
  check ratio-photo skip "no size read for the 4:5 photo (photos/photo-ratio-45.jpg)"
fi
rec ratio-239 "$MAIN" 4000 --es codec h264 --es video_frame custom --es video_frame_custom 2.39:1 --es layout_clip_shape landscape

# ---- Reelmark's own screens (0.5.1): upright and both landscape ways, the main panels open ----
# The screen tour hook shows each screen and panel in turn and saves a screenshot of each; they
# go into this run's archive only (screens/), never into the repository. The phone's rotation is
# forced for the step and given back after it.
say "Screens, upright and both landscape ways (about 2 minutes; the tour records one short take each way)"
mkdir -p "$OUT/screens"
rot_auto=$(adb shell settings get system accelerometer_rotation | tr -d '\r')
rot_user=$(adb shell settings get system user_rotation | tr -d '\r')
[ -n "$rot_auto" ] || rot_auto=1   # given back on any exit from here on (#351)
adb shell settings put system accelerometer_rotation 0
for r in 0 1 3; do
  adb shell settings put system user_rotation "$r"
  tag="tour${r}_$(date +%s)"
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.CineActivity --es screen_tour "$tag" --ei rotate_to -1 --ez exposure_auto true >/dev/null
  sleep 50
  for f in $(adb shell "ls $FILES/${tag}_*.png 2>/dev/null" | tr -d '\r'); do
    adb pull "$f" "$OUT/screens/rot${r}_$(basename "$f")" >/dev/null 2>&1
  done
  echo "   rotation $r: $(ls "$OUT/screens" | grep -c "^rot${r}_") screens" | tee -a "$LOG"
done
# given back only if the phone answered (#372: with the cable pulled during this step the commands
# failed unnoticed, the rotation counted as given back, and the end of the run printed nothing);
# otherwise rot_auto stays set, so the end of the run tries again and prints the commands
if timeout 10 adb shell settings put system user_rotation "${rot_user:-0}" >/dev/null 2>&1 &&
   timeout 10 adb shell settings put system accelerometer_rotation "${rot_auto:-1}" >/dev/null 2>&1; then
  rot_auto=""   # given back
else
  echo "   (the phone didn't answer at the end of the screen step: its rotation is given back at the end of the run, or the commands to do it are printed then)" | tee -a "$LOG"
fi

# ---- 1.1.x: the viewer, the meter during a take, the turning labels (1.1.8, #465) -------------
say "1.1.x: Media's viewer, the meter during a take (you clap), the labels turned (about 3 minutes)"
# the viewer on the newest clip, VP9 clip, photo and RAW + JPEG shot (the media_view hook, #408);
# each opens Media and its viewer; a screenshot of each goes into screens/
n_viewer=$(log_lines "$OUT/logcat-reelmark.txt")   # the step's lines start after these (#474)
for k in clip webm photo pair; do
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.CineActivity --es media_view "$k" >/dev/null
  sleep 9
  adb exec-out screencap -p > "$OUT/screens/viewer-$k.png" 2>>"$LOG"
done
sleep 1
check_viewer_log "$OUT/logcat-reelmark.txt" "$n_viewer"
# the meter during a take (#410, #417, #431): an MP4 and a VP9 take of 12 s each; clap when asked,
# and say whether the meter jumped with each clap. The log gives the meter's poll interval and the
# VP9 take's sound read lag every 5 s
echo
echo ">>> Two takes of 12 s follow (MP4, then VP9). During each, CLAP TWICE near the phone, a few"
echo ">>> seconds apart, and watch the level meter. Press Enter to start the first one."
read -r _
n_meter=$(log_lines "$OUT/logcat-reelmark.txt")
rec meter-mp4 "$MAIN" 12000 --es codec h264
echo ">>> Now the VP9 take: clap twice again. Press Enter to start it."
read -r _
rec meter-vp9 "$MAIN" 12000 --es codec vp9
echo ">>> Did the meter jump at once with each clap, in both takes? Type what you saw (e.g. mp4 ok, vp9 late):"
read -r meter_seen
echo "meter by hand: $meter_seen" | tee -a "$OUT/by-hand.txt"
sleep 2
check_meter_log "$OUT/logcat-reelmark.txt" "$n_meter" "$(took meter-vp9 codec_recorded)" "$OUT/meter-log.txt"
# 1.4.4 (#565): the same VP9 take with no meter reader beside the recorder, so its sound can be compared with the one
# above (the meter's own reader must neither silence nor degrade the clip's sound). 1.4.9 (#602): after the meter's checks,
# which take the last VP9 lines of their window: before them, they graded this reader-off take
echo ">>> One more VP9 take of 12 s, with the meter's reader off: clap twice again, as loud as before. Press Enter to start it."
read -r _
rec meter-vp9-off "$MAIN" 12000 --es codec vp9 --ez take_reader false
# 1.4.4 (#565): the VP9 clip's sound with the meter's reader running against the one without it (ffmpeg volumedetect):
# neither silent, their loudest moments (the claps) within 6 dB of each other
vol() { ffmpeg -hide_banner -nostats -i "$1" -vn -af volumedetect -f null - 2>&1 | grep -oE "$2_volume: -?[0-9.]+" | grep -oE -- "-?[0-9.]+$" | head -1; }
von="$OUT/clips/rec-meter-vp9.webm"; voff="$OUT/clips/rec-meter-vp9-off.webm"
if ! command -v ffmpeg >/dev/null; then
  check vp9-sound-meter skip "no ffmpeg: the VP9 clips' sound isn't compared (dnf install ffmpeg-free)"
elif [ -f "$von" ] && [ -f "$voff" ]; then
  mon=$(vol "$von" mean); xon=$(vol "$von" max); moff=$(vol "$voff" mean); xoff=$(vol "$voff" max)
  check vp9-sound-meter "$(awk -v a="${mon:--99}" -v b="${moff:--99}" -v c="${xon:--99}" -v d="${xoff:--99}" \
    'BEGIN { x = c - d; if (x < 0) x = -x; print (a > -70 && b > -70 && x <= 6) ? 1 : 0 }')" \
    "VP9 sound with the meter's reader: mean ${mon:-?} dB, loudest ${xon:-?} dB; without it: mean ${moff:-?} dB, loudest ${xoff:-?} dB (want neither below -70 dB, the loudest within 6 dB)"
else
  check vp9-sound-meter skip "no VP9 clips to compare (the encoder may be missing: $(took meter-vp9 codec_recorded))"
fi
# 1.4.4 (#565): the meter's low-latency source read side by side with the recording's for 3 s; the app keeps their offset,
# so the meter shows the level the clip records
echo ">>> The meter's source is compared with the recording's for 3 seconds: press Enter, then TALK near the phone until told to stop."
read -r _
n_src=$(log_lines "$OUT/logcat-reelmark.txt")
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --ez meter_source_check true --es capture_mode video --ez exposure_auto true >/dev/null
sleep 10
echo ">>> You can stop talking."
srcl=$(log_from "$OUT/logcat-reelmark.txt" "$n_src" | grep -F "meter source check (#565)" | tail -1 | sed 's/.*: meter source/meter source/')
check meter-source "$(meter_source_verdict "$srcl")" "${srcl:-no source check line (an older APK, or the meter is off)}"
# the labels turned (#413, #433): Reelmark's rotate button keeps its screen upright (no phone
# setting changes), and you hold the phone sideways by hand
adb shell am force-stop $PKG
n_labels=$(log_lines "$OUT/logcat-reelmark.txt")
adb shell am start -n $PKG/.CineActivity --ei rotate_to 0 --ez exposure_auto true >/dev/null
sleep 6
echo ">>> Hold the phone SIDEWAYS (its left side up) and keep it there, then press Enter."
read -r _
sleep 2
adb exec-out screencap -p > "$OUT/screens/turned-labels.png" 2>>"$LOG"
echo ">>> You can hold it normally again. Did the labels and readouts turn to read level? Type what you saw:"
read -r turned_seen
echo "labels by hand: $turned_seen" | tee -a "$OUT/by-hand.txt"
check_labels_log "$OUT/logcat-reelmark.txt" "$n_labels"
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --ei rotate_to -1 >/dev/null   # the rotate button back to following the phone
sleep 4

# ---- 1.3.0: zoom (#498) --------------------------------------------------------------------------
say "1.3.0: zoom on the main lens (about 1 minute)"
n_zoom=$(log_lines "$OUT/logcat-reelmark.txt")
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --ez exposure_auto true --ei rotate_to -1 --es capture_mode video --ei lens "$MAIN" --ef zoom_to 2 >/dev/null
sleep 10
adb exec-out screencap -p > "$OUT/screens/zoom-2x.png" 2>>"$LOG"
check_zoom_log "$OUT/logcat-reelmark.txt" "$n_zoom"
ratio_check   # 1.3.1 (#494): the 2.39:1 take from the custom-ratio step
echo ">>> Pinch the picture to zoom in and out, then try the zoom panel (the magnifier tool). Type what you saw:"
read -r zoom_seen
echo "zoom by hand: $zoom_seen" | tee -a "$OUT/by-hand.txt"
adb shell am force-stop $PKG

say "Stills during a take (10 s, 3 stills each)"
for f in jpeg heic avif png webp jxl dng; do
  rec "stills-$f" "$MAIN" 10000 --es codec hevc --es colour_mode none --es still_format "$f" --ei stills 3
done

say "Long take (60 s, checks dropped frames and file splitting)"
rec long60 "$MAIN" 60000 --es codec hevc --es colour_mode none --ez proxy false

# ---- 6. controls only a person can work (#221) -------------------------------------------------
say "Torch, AE lock and lens correction (by hand, about 1 minute)"
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --es record_test "manual_$(date +%s)" --ei lens "$MAIN" --ez main_lens true --el hold_ms 500 "${BASE[@]}" >/dev/null
sleep 12
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity >/dev/null
echo
echo ">>> On the phone, in Reelmark, tap the exposure (EV) readout to show its chips (skip any your phone lacks):"
echo ">>>   1. Turn the TORCH on, wait 2 s, turn it off. Does the light go out?"
echo ">>>   2. Turn AE LOCK on, point at a bright then a dark area, turn AE LOCK off."
echo ">>>      Does the brightness follow the scene again after unlocking?"
echo ">>>   3. Switch to the widest lens, point at straight lines (a door frame, shelves), then in"
echo ">>>      Settings turn 'Correct lens distortion' off and on: do the lines bend when it is off?"
echo ">>> Type what you saw (for example: torch ok, ae ok) and press Enter:"
read -r seen_by_hand
echo "by hand: $seen_by_hand" | tee "$OUT/by-hand.txt"

# put Reelmark's settings back to its defaults
adb shell am force-stop $PKG
adb shell am start -n $PKG/.CineActivity --es record_test "reset_$(date +%s)" --ei lens "$MAIN" --ez main_lens true --el hold_ms 500 "${BASE[@]}" >/dev/null
sleep 15

# ---- 7. speed -----------------------------------------------------------------------------------
# the phone's whole log so far, before the cold starts clear it for their own lines (#350)
timeout 60 adb logcat -d > "$OUT/logcat-full.txt" 2>&1
coldstart() {  # label: 5 cold starts, each with Reelmark's own start phases (0.5.2)
  echo "-- $1" | tee -a "$OUT/coldstart.txt"
  for i in 1 2 3 4 5; do
    adb shell am force-stop $PKG; sleep 1
    adb logcat -c
    adb shell am start -W -n $PKG/.CineActivity 2>&1 | grep -E "TotalTime|WaitTime" | tr -d '\r' | tee -a "$OUT/coldstart.txt"
    sleep 3
    adb logcat -d -s Reelmark:I | grep -E "start to first frame|camera ready" | tr -d '\r' >> "$OUT/coldstart.txt"
  done
}
say "Cold start, 5 times (the debug build)"
coldstart debug
adb shell dumpsys gfxinfo $PKG > "$OUT/gfxinfo.txt" 2>&1
# what people install: the release build, then the debug build back (its settings are kept)
if [ -n "$RELEASE_APK" ] && [ -s "$RELEASE_APK" ]; then
  say "Cold start, 5 times (the release build)"
  if adb install -r -g "$RELEASE_APK" 2>&1 | grep -q Success; then
    adb shell am start -W -n $PKG/.CineActivity >/dev/null 2>&1; sleep 4   # its first start compiles
    coldstart release
    adb install -r -g "$APK" >/dev/null 2>&1 && echo "   the debug build is installed again" | tee -a "$LOG"
  else
    echo "   (the release APK didn't install: it may be signed with another key)" | tee -a "$LOG"
  fi
fi

# ---- 8. logs and the archive ----------------------------------------------------------------------
kill $LOGCAT_PID 2>/dev/null; wait $LOGCAT_PID 2>/dev/null
# time limits here: a phone that stopped answering must not keep the archive from being made
timeout 60 adb logcat -d > "$OUT/logcat-coldstart.txt" 2>&1
# the lines the real-phone checks look for (#165 keys given back, #3 lens correction)
grep -E "given back|request keys|distortion|aeLock|flash" "$OUT/logcat-reelmark.txt" > "$OUT/controls-log.txt" 2>/dev/null || true
timeout 20 adb shell am force-stop $PKG
# your own Reelmark settings back (the AE/AF lock and the torch never survive a restart anyway);
# the same step runs on any early exit (#351)
restore_phone
# the clips can be big: keep their ffprobe text and drop the video unless REELMARK_KEEP_CLIPS=1
if [ "${REELMARK_KEEP_CLIPS:-0}" != "1" ]; then rm -f "$OUT"/clips/*.mp4; fi
tar -czf "phone-results/$STAMP.tar.gz" -C phone-results "$STAMP"
echo
say "Done: phone-results/$STAMP.tar.gz ($(du -h "phone-results/$STAMP.tar.gz" | cut -f1))"
echo "Send that file back (or the folder phone-results/$STAMP). The test clips also stay on the phone in Movies/."
