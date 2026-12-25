# Reelmark

**A cinema-style video camera for Android, built on Open Camera.**

Reelmark puts the controls a camera operator expects on one screen: a running timecode, a live
histogram and audio meters, and readouts for lens, frame rate, shutter, iris, ISO, white balance
and tint that open a precise tick ruler when tapped. It treats every lens separately: on phones
with several lenses behind one camera, each lens is listed on its own, and every range (ISO,
shutter, focus, zoom) is limited to what that lens can do.

Reelmark is a fork of [Open Camera](https://opencamera.org.uk/) (GPLv3): it keeps Open Camera's
camera engine and replaces its interface. It is a clean-room rebuild of the feature set and layout
logic of a well-known cinema camera app, with its own name, icon, look and wording.

![Reelmark in portrait, with the ISO ruler open](docs/images/camera-portrait-iso.png)

> **Status: 1.0.** The current version is on the [Releases page](https://github.com/zolikabakia/Reelmark/releases);
> what changed is in [CHANGELOG.md](CHANGELOG.md). Needs Android 11 or newer. Tested on the Android
> emulator (Android 15, 4K and 1080p screens, a back camera and a three-lens front camera) and on a
> real phone through `tools/phone-test.sh` (see [docs/PHONE-TESTING.md](docs/PHONE-TESTING.md); each
> run's files are kept locally, and its results are summarised in the issue list and CHANGELOG.md).
> What is still open, and what only a phone can show, is in [ISSUES(76).md](ISSUES(76).md).

## Download

APKs are on the [Releases page](https://github.com/zolikabakia/Reelmark/releases), built by
GitHub Actions from this repository (`.github/workflows/build.yml`) after the unit tests and lint
pass: `reelmark-<version>.apk` is the app; `...-debug-with-test-hooks.apk` adds the test hooks
used for phone testing. Both carry the same signature, so updates install over each other.

To test on your own phone from Linux, see [docs/PHONE-TESTING.md](docs/PHONE-TESTING.md).

## Features

- **Layout (1.4.0)**: the picture first, thin edges, popovers beside the control that opened them, the
  phone's bars hidden with Reelmark's own clock and battery, even margins clear of the cutout and the
  rounded corners, and themes (amber on graphite, purple, pink, high contrast). See
  [docs/LAYOUT.md](docs/LAYOUT.md).
- **Camera screen** in portrait and both landscape directions, the picture always upright and the
  camera kept running through a turn of the phone. Held sideways (1.2.0) it is laid out like a
  monitor: the picture as large as it fits and centred, nothing over it but the guides; one control
  column at the right with the record button under the thumb, the tools above and below it and the
  mode tabs as a slim icon strip at the edge; the timecode, readouts, histogram, meters and a
  storage chip in a column at the left (on a phone) or in strips above and below the picture (on a
  tablet). Held upright (1.2.2) nothing lies on the picture either: a top bar with the storage chip,
  the timecode and the round buttons, the readouts in a row, the tools and the record row below. With
  the screen kept still (auto-rotate off, or the rotate button) the screen is laid out for the way the
  phone is held, as if it had turned, and the clip follows the phone. Three preview layouts: full screen (the whole frame), between the bars (readouts above
  it, tools below), or filling the screen with what lies outside the recorded frame dimmed and the
  controls on dark backings over it; and a compact **retro** style of the same controls in
  monospaced lettering (1.1.0).
- **Readouts and rulers:** lens, frame rate, shutter (speed or angle), iris (on lenses with an
  adjustable aperture), ISO (presets and third stops), white balance (presets and Kelvin), tint.
  Locks for shutter, ISO and white balance; AUTO keys for white balance, exposure and focus.
- **Lenses:** every camera and every physical lens of a multi-lens camera, with its 35 mm
  equivalent focal length; ranges clamped to the lens (and the shutter to the frame rate).
- **Tools:** slate (reel, scene, take, interior/exterior, day/night, good take; take counts up
  after each clip), zoom (pinch, the panel or a volume key, on every lens: the lens's own zoom,
  or Reelmark's own crop up to 4x where the lens has none, 1.3.0; taps and face boxes follow it,
  DNGs keep the sensor's whole frame, none in slow motion, 1.3.2), stabilisation, exposure
  compensation, manual focus.
- **Monitoring:** false colour, safe area, frame guides (2.39:1, 1.85:1, 4:3, 1:1, 9:16), grids,
  focus assist (focus peaking in a chosen colour that ignores sensor noise, with an adjustable
  sensitivity, worked out off the screen's thread), zebra (75-100 %), histogram, two-channel audio
  meters (VU or peak, -18 or -20 dBFS reference) that move before you record and keep up during a
  take (the chain from the sound to the screen measured, a few tens of milliseconds, 1.3.0).
- **Recording:** HEVC or H.264, any resolution the camera offers, 23.976, 29.97 and 59.94 fps as well
  as whole rates, colour profiles (Standard, Flat, Log low, Log, Log strong),
  anti-flicker, lens-distortion correction, mono or stereo sound from a chosen built-in
  microphone, 44.1 or 48 kHz, a dropped-frame warning (or stop), and an optional half-size proxy
  of every clip. Clips come out as the preview shows them, upright, mirrored or flipped exactly
  when the preview is: through the GPU pipeline the largest 16:9 or 9:16 part of the picture as the
  phone is held (Settings > Clip shape), cropped to 2.39:1, 1.85:1, 4:3, 1:1 or a ratio you type
  (Settings > Video frame, 1.3.1); straight from the camera (10-bit, HLG and slow motion
  where the GPU can't record them) the camera's full frame at the chosen resolution, turned by its
  orientation tag. A long take is never cut: near
  the 4 GB file limit recording carries on into the next file (name, name_p2, ...) without a
  gap. With "Save location" on, each clip carries the phone's current GPS position.
- **LUTs and RM Log:** record with a look, or record Reelmark's own log curve (RM Log, at three
  strengths: the Log low, Log and Log strong profiles) with the look shown on screen only, so log
  looks normal while monitoring. A 3D LUT is applied on the GPU (tetrahedral or trilinear). 18
  built-in looks and picture styles are generated by Reelmark, and .cube files (up to 65 points; 1D and 3D) can be
  imported, previewed and deleted. A take with the look in the clip starts only once the look is
  ready. With the log in the clip, the small proxy copy can carry the look on its own ("Look in
  proxy"), so editors see the look while the clip keeps the log. The monitoring tools measure the
  look or the log signal. Each
  clip's notes say which LUT it had. See [docs/COLOUR.md](docs/COLOUR.md).
- **Formats:** only what the phone can really produce:
  - video: H.264, HEVC, HEVC 10-bit, HEVC HDR (HLG, from the camera's HLG10 output, without a
    look or log) and AV1, in MP4, and VP9 in WebM with Opus sound (1.1.0), at a chosen bitrate,
    each only where the phone's encoder takes the clip's size and frame rate (else HEVC, then
    H.264, and the app says so);
  - stills (the Still tool, also while recording): JPEG, HEIF/HEIC, AVIF, PNG, WebP, JPEG XL
    (libjxl), and DNG from lenses with RAW;
  - formats Android can't write here (MOV, uncompressed sound, a chosen key-frame interval) are
    shown greyed out with the reason.
- **The whole camera:**
  - per lens: optical and video (or preview) stabilisation, noise reduction, sharpening,
    colour-fringe correction, tone-curve quality, exposure lock, torch and face boxes, where
    listed; slow motion at the lens's high-speed rates (120, 240 fps), recorded straight from
    the camera through a high-speed session and played slowed down or at its own rate; timelapse
    video; HEVC 10-bit and HLG straight from the camera on phones whose GPU can't record them;
  - Settings > Camera info lists what every lens offers.
- **Licences:** Settings > About > Open-source licences shows the licence of every part the app
  carries (Open Camera's GPLv3, libjxl and its parts, the Kotlin standard library), offline.
- **Instant record:** the next clip is prepared in advance; on the emulator the first picture
  frame reaches the clip about 0.06-0.2 s after the press ([docs/PERFORMANCE.md](docs/PERFORMANCE.md));
  measured the same way from outside, the original took about 0.43 s.
- **Offline only:** no account, no network, no cloud; nothing in the app goes online.
- **Photo mode:** a Photo / Video switch, each mode with its own settings; full-size pictures
  from the camera's still stream in JPEG, RAW (DNG, written by Reelmark with the camera's levels,
  colour matrices and orientation), RAW + JPEG, HEIC, AVIF, PNG, WebP or JPEG XL; manual ISO,
  shutter up to 30 s, white balance and focus; shapes 4:3, 16:9, 1:1, 3:2, 2.39:1 and any ratio you
  type (1.3.1); single, burst, exposure bracketing, HDR (exposures fused), interval and long exposure
  (light trails, smooth water, bulb); hold the shutter for a burst until released, with its rate,
  length and format, a counter and one tile in Media (1.3.1); a self-timer; A / P / M exposure modes
  with two custom slots; photo presets.
- **Shooting comforts (0.5.x):** pause and resume within one clip, a rotate button for phones
  kept with auto-rotate off, a button that hides the controls (and auto-hide while recording), a
  level (horizon, tilt, bubble or edge marks, with a quick toggle), volume keys for record, zoom,
  exposure, ISO or focus, tap and long-press actions (focus, expose, AE/AF lock, shutter, hide the
  controls) and a double tap back to autofocus, 24 accent colours or the phone's own, and frame
  guides for 16:9 and 3:2 besides 2.39:1, 1.85:1, 4:3, 1:1 and 9:16.
- **Media tab:** your clips and photos with thumbnails, length, size and slate notes; a RAW + JPEG
  pair is one tile, shared and deleted together; sort, select, share, delete, import, and lists of
  all, clips, photos or good takes.
- **Viewer (1.1.2):** a tap opens the take in Reelmark itself, offline, upright or sideways: clips
  play with sound, a scrub bar, frame steps, the timecode and the take's slate data (MP4 and WebM,
  and the proxy where there is one); photos zoom, and a RAW + JPEG shot shows either picture;
  "Open in…" hands a file to another app.
- **Track mode for VFX (1.1.0):** with each clip, the phone's orientation up to 200 times a second
  (CSV, each row matched to its video frame) and the lens's intrinsics (JSON: focal length, sensor
  size, principal point, distortion), for matchmoving.
- **Settings tab:** recording, camera, audio, monitoring and file options; presets; reset.
- **Fast:** on the emulator the release build draws its first frame about 0.35-0.4 s after the
  tap and shows the camera's picture about 0.45-0.65 s after it starts (the debug build with test
  hooks takes about 0.6-0.7 s); see [docs/PERFORMANCE.md](docs/PERFORMANCE.md). No AppCompat or
  other runtime libraries (the Kotlin standard library, and libjxl for JPEG XL stills).

![Landscape (1.2.0): the readouts in a column at the left, one control column at the right](docs/images/camera-landscape.png)

| Monitoring tools | Slate | Media | Settings |
|---|---|---|---|
| ![Guides, grid, safe area and zebra](docs/images/monitoring-tools.png) | ![Slate](docs/images/slate.png) | ![Media](docs/images/media.png) | ![Settings](docs/images/settings.png) |

## Not included

Everything that needs a network or an account is left out and not shown: the original's chat,
cloud upload and sync, sign-in, upload status and remote control over the internet (the person's
decision, 2026-12-22).

## Building and testing

Reelmark's own code is Kotlin (`src/main/kotlin/app/reelmark/camera/`, tests in
`src/test/kotlin/`); Open Camera's engine stays Java (`src/main/java/net/sourceforge/opencamera/`),
unchanged by the move, so it can still be compared with upstream. The desktop launcher
(`launcher/`) is plain Java.

See [BUILDING.md](BUILDING.md). In short: `gradlew assembleDebug` in this folder, then
`adb install -r build/outputs/apk/debug/reelmark-debug.apk`. `tools/emu.py` drives the emulator
(screenshots, UI dump, taps, rotation), and the app has a built-in self-test and screenshot mode
(see BUILDING.md).

## Documentation

- [docs/ORIGINAL-NOTES.md](docs/ORIGINAL-NOTES.md): how the original behaves, screen by screen.
- [docs/DESIGN.md](docs/DESIGN.md): how Reelmark is put together and where Open Camera ends.
- [docs/LAYOUT.md](docs/LAYOUT.md): the camera screen's layout rules (1.4.0).
- [docs/PERFORMANCE.md](docs/PERFORMANCE.md): start-up, smoothness and record-start measurements.
- [docs/COLOUR.md](docs/COLOUR.md): RM Log, the LUT modes, the built-in looks and the GPU pipeline.
- [docs/EMULATOR.md](docs/EMULATOR.md): the test phone, its cameras and how to drive it.
- [docs/PHONE-TESTING.md](docs/PHONE-TESTING.md): testing on a real phone from Fedora, and what to send back.
- [CHANGELOG.md](CHANGELOG.md): what each version changed, and 1.0's known limits.
- [MECHANICS.md](MECHANICS.md): every number that shapes how the camera behaves, with its source.

## Licence and credits

GNU General Public License version 3 ([LICENSE](LICENSE)). Reelmark contains Open Camera by Mark
Harman and contributors; see [ATTRIBUTION.md](ATTRIBUTION.md).
