# Testing Reelmark on a real phone (from Fedora)

The emulator can't show 4K, 10-bit, HLG, RAW (DNG), the torch, AE lock, lens correction or a
real phone's speed. This page runs Reelmark on your own phone from a Fedora machine and packs
every result into one file to hand back for the issue list.

What it does on the phone: it installs Reelmark, grants Reelmark's own permissions, and records
about 30 short test clips and stills with Reelmark's test hooks. It changes no phone setting and
uses no network on the phone; your own Reelmark settings, saved at the start, are put back at the end. The clips stay in the phone's Movies/Reelmark and Pictures folders;
delete them afterwards if you like.

## 1. Once: set up the phone

1. **Developer options:** Settings > About phone, tap **Build number** seven times.
2. **USB debugging:** Settings > System > Developer options, turn **USB debugging** on.
   (Samsung: Settings > Developer options. Xiaomi: also turn on **USB debugging (Security
   settings)** and **Install via USB**.)
3. Connect the phone with a USB cable that carries data (not a charge-only cable). When the phone
   asks **Allow USB debugging?**, tick **Always allow from this computer** and tap **Allow**.

## 2. Once: set up Fedora

```bash
sudo dnf install android-tools git curl ffmpeg-free
adb devices
```

`adb devices` should list one phone as `device`. If it says `unauthorized`, unlock the phone and
accept the prompt. If it says `no permissions`: unplug and plug in the phone again, set the
phone's USB mode (in its notification) to **File transfer**, and if it still says so, run
`sudo systemctl restart systemd-udevd` and `adb kill-server`, then plug in again.

`ffmpeg-free` gives `ffprobe`, which reads each test clip's codec, bit depth and colour tags (HLG
checks). It is optional; without it the clips are still recorded and reported. Fedora's
`ffmpeg-free` may not decode HEVC, which the frame grabs of the proxy-look take need: check with
`ffmpeg -decoders | grep hevc`. If nothing is listed, the full `ffmpeg` from RPM Fusion does it
(`sudo dnf swap ffmpeg-free ffmpeg --allowerasing` once RPM Fusion is enabled); the run works
without it, only those two frames are missing.

## 3. Get the test script

```bash
git clone https://github.com/zolikabakia/Reelmark.git
cd Reelmark
```

(Later runs: `git pull` in that folder.)

## 4. Run the tests

```bash
bash tools/phone-test.sh
```

- If adb also lists an emulator or a second phone, name the phone to test:
  `ANDROID_SERIAL=<serial from adb devices> bash tools/phone-test.sh`.
- It also runs from Git Bash on Windows (with adb on the PATH); the script turns off Git Bash's
  rewriting of `/sdcard/...` paths itself.

- It downloads the newest **debug-with-test-hooks** APK from the Releases page and installs it.
  To use an APK you already have: `bash tools/phone-test.sh ~/Downloads/reelmark-<version>-debug-with-test-hooks.apk`.
  A second argument, the release APK of the same version, is used for a cold start of the build
  people install (0.5.2); without APK arguments it is downloaded from the same release. It must be
  signed with the same key as the debug APK (the published ones are); the debug build is installed
  again after it.
- When Reelmark opens, tap the button at the bottom of the permission list if it shows, then press
  Enter on Fedora once the camera picture is on screen.
- Then leave the phone **unlocked, screen on, still** (on a table or tripod), pointed at something
  with detail and normal light. The run takes about 25-30 minutes (run 3 took over 20 before the screen step, the longer HDR wait
  and the release cold starts were added, #353): the self-test, one take per lens,
  every codec, the LUT modes, a take with the look in the proxy only (the clip stays RM Log, the
  proxy carries RM Rich; both files are pulled), stills in every format during takes, a 4K take,
  a take kept landscape while the phone is upright (`clip_shape landscape`), a 60 s take, and
  five cold starts. Since 0.5.0 also: slow motion at 120 and 240 fps where the main lens lists
  them, a timelapse (a frame every 0.5 s), and the Photo mode: JPEG, RAW (DNG), RAW + JPEG, a
  burst of 5, a bracket of 3, an HDR of 4, the 2 s self-timer, a 5 s long exposure and a 16:9
  HEIC (`photo-*.json`; the newest DNG, HDR and long exposure are copied into `photos/`). On a
  phone whose GPU has no 10-bit surfaces the `hevc10` and `hlg` takes now go straight from the
  camera to the encoder (#261). Since 0.5.1: your own Reelmark settings are kept in the archive
  (`settings-before.xml`) and put back at the end; every take starts with automatic exposure, white
  balance and focus and no lock; two takes are recorded as if the phone were held sideways
  (`landscape-sideways`, `-4k`: their JSON gives `held`, `view_w`, `view_h`); and a screen step
  forces the screen upright and both landscape ways (given back after) and saves Reelmark's screens
  with the main panels open into `screens/` in the archive. Since 0.5.2: with ffprobe installed,
  `checks.txt` says PASS or FAIL for what run 3 found: the `hevc10` clip really 10-bit
  (yuv420p10le), the `hlg` clip 10-bit with arib-std-b67 / bt2020, the slow-motion clips with about
  as many frames as their rate captured in 4 s, the timelapse about 20 frames in about 0.8 s, and
  every 8-bit clip not tagged BT.2020; an HDR photo may take up to 200 s; the cold starts are of the
  debug build and then the release build (`reelmark-<version>.apk` from the same release), each
  with Reelmark's own start trace. Since 0.5.3: a take the lens or encoder can't make as asked (no
  240 fps, no 10-bit route) shows as SKIP with what it recorded, from the take's JSON
  (`codec_recorded`, `capture_fps`); since 1.0.0 only when the lens doesn't list what was asked
  (`lens_high_speed`, `lens_hlg10`, `lens_ten_bit` in the same JSON), else it is a FAIL. Since
  1.1.0 there are more takes, each with a check: `fps23976` and `fps2997` (the clip's rate
  24000/1001 and 30000/1001), `vp9` (VP9 in a .webm where the phone has a VP9 encoder, else SKIP
  with what it recorded), `track` (track mode: the clip's `_track.csv` and `_lens.json` are pulled
  from Documents/Reelmark into `clips/`, with 400 or more poses for 8 s and the last pose's frame
  matching the clip's length), and the colour profiles `profile-flat`, `-loglow`, `-logstrong`,
  `-log` and `-standard` (one frame of each clip is saved beside it for a look). The
  phone's whole log is kept before the cold starts (`logcat-full.txt`; `logcat-coldstart.txt`
  after them). If the run is stopped early with Ctrl-C, the phone's auto-rotate and your Reelmark
  settings are put back; if the cable is pulled the phone can't be reached, so the script prints
  the exact `adb` commands to run once it is connected again (also in `run.log`). Since 0.4.0 the takes follow how the phone is held: on a table (flat) they
  use the screen's orientation, and every take's JSON carries `clip_shape`, `level_roll` and
  `level_tilt`.
- Near the end it asks you to work three controls by hand, because no script can judge them:
  the torch (on, then off: does the light go out?), AE lock (on, move from a bright to a dark area,
  off: does the brightness follow again?) and Settings > Correct lens distortion (off and on).
  Type what you saw, for example `torch ok, ae ok`, and press Enter.
- Since 1.1.8 a 1.1.x step (about 3 minutes) also asks for you: it opens Media's viewer on a
  clip, a VP9 clip, a photo and a RAW + JPEG shot by itself (screenshots in `screens/viewer-*.png`);
  then two 12 s takes, MP4 and VP9: **clap twice** near the phone during each and say whether the
  level meter jumped at once (the meter's own timing goes into `meter-log.txt` and `checks.txt`;
  since 1.3.5 `webm-silence` fails if the VP9 take's encoder fell so far behind that some of its
  sound went in as silence, with where that began, where it caught up and how long it lasted);
  then hold the phone **sideways** when asked, with Reelmark's rotate button keeping its screen
  upright, and say whether the labels turned to read level (`screens/turned-labels.png`).
  `bash tools/phone-test.sh --list-checks` lists every check a run writes, without a phone.
- If Android asks for anything on the phone during the run, allow it.

At the end it prints something like:

```
== Done: phone-results/20261224-101500.tar.gz (2.1M)
```

## 5. Send the results back

Send that `.tar.gz` file (or paste where it is if this chat can read it). It holds:

| File | What it is |
|---|---|
| `phone.txt` | Phone model, Android version, chip, Reelmark version |
| `camera-dump.txt`, `codecs.txt` | What the phone's cameras and encoders report |
| `selftest.json` | The self-test's ten steps |
| `rec-*.json`, `rec-*.png` | Each take's summary (start time, frames, codec, LUT, stills) and a still from it |
| `photo-*.json`, `photos/` | Each Photo-mode press's summary (drive, format, pictures saved, shutter lag, picture size) and the newest DNG, HDR and long exposure (0.5.0) |
| `clips/*.ffprobe.txt` | Codec, profile, bit depth, frame rate and colour tags of each clip |
| `clips/rec-proxy-look.proxy.ffprobe.txt`, `clips/rec-proxy-look*.frame.png` | The look-in-proxy take: the proxy's tags, and one frame of the clip (flat log) and of its proxy (with the look), with ffmpeg installed |
| `checks.txt` | PASS / FAIL / SKIP for the 10-bit, HLG, slow-motion, timelapse and 8-bit colour-tag checks (0.5.2, with ffprobe; SKIP since 0.5.3) |
| `coldstart.txt`, `gfxinfo.txt` | Start-up times (debug, then release; each start with Reelmark's own trace) and frame timing |
| `logcat-reelmark.txt`, `logcat-full.txt` | The phone's log of the run |
| `by-hand.txt`, `controls-log.txt` | What you saw with the torch, AE lock and lens correction, and the matching log lines |
| `run.log` | What the script did |

The log can contain the phone's model and app names, but no photos or files of yours; the test
clips themselves are left out of the archive (set `REELMARK_KEEP_CLIPS=1` to include them).

## Things that help

- **A different phone, or after an update:** just run the script again; each run gets its own
  folder.
- **"Signatures don't match" on install:** a Reelmark built elsewhere (for example on the
  development PC) is installed. `adb uninstall app.reelmark.camera`, then run again.
- **The script stops at "no result for ...":** Reelmark may have crashed or been killed. The run
  goes on with the next test; the log in the archive shows what happened.
- **Only the app, no testing:** take `reelmark-<version>.apk` from the Releases page and install
  it with `adb install -r reelmark-<version>.apk`, or open it on the phone.
