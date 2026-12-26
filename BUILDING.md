# Building Reelmark

Reelmark is a single-module Android app (Gradle; Reelmark's own code in Kotlin, Open Camera's
engine in Java). This `app` folder is both the Gradle root and the module: `settings.gradle`,
`build.gradle` and the Gradle wrapper are here, the sources are in `src/main/`.

| What | Where |
|---|---|
| Reelmark's own code, Kotlin (screen, panels, settings, media, slate, self-test; `rec/` recorder and GL pipeline; `ui/` drawn controls) | `src/main/kotlin/app/reelmark/camera/` |
| Unit tests, Kotlin | `src/test/kotlin/app/reelmark/camera/` |
| Open Camera's camera engine (Java, GPLv3, changed where marked "Reelmark"; untouched by the Kotlin move so it compares with `reference/opencamera`) | `src/main/java/net/sourceforge/opencamera/` |
| Desktop launcher (plain Java, no Android) | `launcher/` |
| Resources (theme, icon, the engine's strings) | `src/main/res/` |
| Emulator and screenshot helpers (Python 3 + Pillow, not part of the app) | `tools/` |

## Requirements

- JDK 17.
- Android SDK with platform `android-35` and build-tools 35 (here `F:\Android\Sdk`; `local.properties`
  points at it — set `sdk.dir` for your machine).
- The Android NDK 26.3.11579264 (SDK Manager > SDK Tools > NDK). It builds the JPEG XL library
  with ndk-build (no CMake needed). On this machine NDK 27.2 lacks its system headers, so the build
  names 26.3 (`ndkVersion` in build.gradle).
- Internet on the first build (Gradle 8.13, the Android Gradle Plugin 8.13.2, and the Kotlin
  Gradle plugin and compiler 2.0.21 are downloaded). After that, `gradlew --offline ...` works:
  the build needs nothing else from the network, and the app itself never goes online. libjxl's
  source is in the project (`third_party/libjxl/`, written by
  `tools/vendor_libjxl.py <libjxl v0.11.1 checkout>`), so the native build is offline too.

The native part (`src/main/cpp/`: `rmjxl.cc`, `Android.mk`, `sources.mk`) takes about five
minutes per ABI the first time (arm64-v8a for phones, armeabi-v7a for 32-bit phones, x86_64 for the
emulator). After that it is only rebuilt when it changes. Since 0.5.2 it also builds
`librmsurface.so` from `rmsurface.cc`: Reelmark's own few lines that tag an encoder's input surface
with its colour data space (BT.709 for 8-bit clips, #326) through the NDK's window API, which
Android's Java API doesn't offer; it is a separate small library so recording never loads libjxl,
and nothing else is in it.

**Phones:** Android 11 (API 30) or newer with a 64-bit ARM (arm64-v8a) or 32-bit ARM (armeabi-v7a,
e.g. many Android Go phones) processor, and x86_64 emulators. The APK carries `librmjxl.so` for all
three (#171); a phone where it still can't load only loses JPEG XL stills (greyed out). The 32-bit
build has been compiled and packaged but not run on a 32-bit device here (no such image on this
machine): a real 32-bit phone is needed to see it run.

Trial vendoring: `python tools/vendor_libjxl.py <checkout> <scratch folder>` writes its source list
beside that folder (`<folder>-sources.mk`), never over `src/main/cpp/sources.mk`; the version in
`version.h` comes from the checkout itself (#183).

## Build

```
gradlew assembleDebug        (Windows: gradlew.bat assembleDebug)
gradlew assembleRelease      (shrunk with R8, signed with the debug key for testing)
```

Outputs: `build/outputs/apk/debug/reelmark-debug.apk`, `build/outputs/apk/release/reelmark-release.apk`.
The app needs Android 11 (API 30) or newer.

Commits to this repository use the person's GitHub noreply address, not a personal email
(#352, set for future commits on 2026-12-23; the history already published is left as it is, the
person's decision as with #303). Don't change the repository's git config.

## Tests and checks

```
gradlew testDebugUnitTest   JVM unit tests (src/test/kotlin, 475): the 1.4.10 fix (Release1410Test: the meter's reader and both of the source check's readers opened and routed to the chosen microphone by one helper, AudioMeter.openRecord, a source check of AudioMeter and CineActivity); the 1.4.9 fixes (Release149Test: a stop between the press and takePicture survives (ReelmarkBurstStop) and the press clears it before the focus; a low-latency meter source only for the built-in microphone; one source rule for the meter and the check; the check waits for the meter's reader; the chip's short form reset and the burst count redrawn, source checks of the call sites); the 1.4.8 guard (Release147Test's wiring check also reads PhotoMode's freeShutter body: the state back to IDLE and presses.done(); RefuseOps.freeShutter is abstract); the 1.4.7 fixes (Release147Test: a refusal waits only for a busy camera; a cancelled refusal leaves the next press alone; the refusal, the two handlers and the engine's burst stop wired in, a source check of PhotoMode and CameraController2); the 1.4.6 fixes (Release146Test: a stop before the burst starts cancels it and a late picture is the refused burst's; the refused burst's completion is its own; the refusal's steps in order; the popover's alpha from its placement; the call sites use the tested rules (a source check of PhotoMode and CineActivity); the phone's meter row keeps its scale; the timecode after the chip; the turned room to the column's edge; a mirrored box back); the 1.4.5 fixes (Release145Test: a refused burst stops the camera's burst and waits longer for a long exposure; opaque over the readouts; the column room above the buttons; the turned picture in the person's frame; the burst clock's catch-up; the pill in dp and its room; the short column's histogram and meter strip; the short upright screen's rows; the top row's margin); the 1.4.4 fixes (Release144Test: a 16:9 and a 2.39 popover over the left readout column, off the picture; the sideways strip's pill inside it and clear of the picture, Photo's tabs hugging the shutter; the zoom pill's size and place and the person's frame back from the screen; no take level after the stop; the meter source's offset measured and applied; the narrow top bar and the storage chip's fit; the pill in a narrow picture; one caption scale per row; a refused burst start; the burst's clock after a wait); the 1.4.3 fixes (Release143Test: the meter's low-latency sources, smallest buffer and which reader it shows; the picture centred between the visible columns; popovers in the free band beside the picture, between the strips; Photo's tabs grouped around the shutter; the torch in every tool order and the AF / MF badge; a readout caption shrunk, given its short form, then shortened; a held burst's interval, reached rate, continuous burst and save queue guard); the 1.4.2 fix (Release142Test: the clock pill's words made smaller before they are cut); the 1.4.1 fixes (Release141Test: the clock and battery pill's width and lines; popovers clear of the pill and the frame-rate one compact; the white balance estimate started afresh, and its dash until the gains come; the popover's form before the layout; the upright rows from one source); the 1.4.0 layout and phone-test fixes (Release140Test: the auto white balance as kelvin and tint from a stand-in sensor's gains and colour matrices, its smoothing; the clock and battery pill; the even safe area clear of the cutout and rounded corners; the histogram's room; the level line's look; the themes' contrast; the busy shutter; popovers beside their control inside the safe area; the recording direction lock; the picture kept where it is while only the controls turn; the silence notes rate-limited; the end of stream's deadline); the 1.3.5 fixes (Release135Test: the WebM sound path against a fake encoder that turns input away until its output is taken, for sound, a long silence and the last settle; a slow encoder's silent stretch logged with its start, end and length; the stop's wait ended by 3 s without progress); the 1.3.4 fixes (Release134Test: the WebM sound path against a fake encoder that refuses input, with dropped blocks, a pause and stereo, every frame in its place and nothing ahead of the silence owed; the stop's wait for a full queue and not for a hung thread; the shutter redrawn whenever a burst is ended; a press's format and drive kept until its pictures are in); the 1.3.3 fixes (Release133Test: the WebM sound reader never waits for a slow encoder, a dropped block's time kept as silence, the final drain after the reader has stopped; a held burst cleared on an error or close; a press's zoom kept for its queued saves; tap or swipe on the screen when zoomed); the 1.3.2 fixes (Release132Test: the volume key's zoom, the fused HDR's crop and the DNG's whole frame, taps and faces through the zoom, slow motion uncropped, a released burst's last picture, the WebM sound drained before its end, one fallback for an unreadable ratio); the 1.3.1 requests (Release131Test: the preview kept running for a still without the flash; a held burst's next picture and its one tile in Media; a typed ratio's reading and range, the video frame's clip size and crop, the custom photo shape and presets); the 1.3.0 fixes (Release130Test: a physical lens's zoom by its crop region, 1.0x to 1.0x as no zoom, Reelmark's own zoom in the pipeline, on saving and without a direct take; the take meter's chain, the MP4 meter's own reader, a WebM block's capture time; the viewer and Media with auto-rotate off; messages beside the picture and in the strips; the monitoring tools' settings; the slimmer histogram); the 1.2.2 fixes (Release122Test: the rotate button kept upright acting as auto-rotate off and one change each way in a slow turn; a fixed orientation with auto-rotate off; the person's frame on the screen as View.rotation turns it; the sideways and upright screens laid out for the person; nothing on the upright picture; no empty band in upright Photo; messages inside the strip and clear of an open panel; Reset's re-check; the WebM meter after its sound stops; HLG's roll-off and gamut, on the GPU too); the 1.2.1 re-fixes (Release121Test: the level's line, bubble and tilt bar against a physical model in every quarter, turn, Flip and mirror; an open panel never on the picture; the short column; a chip's words fitted with room to spare; messages sideways off the picture); the 1.2.0 landscape screen and level (Release120Test: the column or strips by the bigger picture, the picture centred with gaps, fill's whole area, one slim control column, the left column's grid, the readouts' grid, the level's horizon through turns, Flip and the mirror, a line either way round, the gravity filter); the 1.1.9 re-fix (Release119Test: what the camera closing does to a long exposure, its AE lock and frames); the 1.1.8 fixes (Release118Test: the shutter after the camera closes, HLG to Rec.709 for the proxy and stills, the LUT in use during a take, the very short screen, the take meter's kind, full scale and empty polls, the camera screen's work off its tab); the 1.1.7 re-fix (Release117Test: the exposure tap's Flip and mirror from the picture box); the 1.1.6 fixes (Release116Test: the panel's room on a short screen, Peak held to each report, the tap in the picture box, the round buttons in a narrow window, each permission's block, the peak hold on any clock, the WebM level taken as one, the resume gate near the resume); the 1.1.5 re-fixes (Release115Test: the viewer's byte budget and draw check, the viewable-rect choice with lens correction off); the 1.1.4 fixes (Release114Test: the upright rows with a panel open and on a tablet, no label turn when the screen follows, the turned toast's clamp, the level and the upper half when sideways and locked, the idle meter's real time per read, a take's VU from the real rms, the stamps after a resume, the needle's fall, a take's track over its parts, the missing permission, the sound hold, the narrow round buttons, a failed muxer end, the viewer's decode size and redraw loop, the proxy's interleaving); the 1.1.3 re-fixes (Release113Test: the viewer's TalkBack controls, its clip reset and WebM frame step, one meter ballistics for idle and takes, the turned box); the 1.1.2 fixes (Release112Test: the held stamp rule, the WebM sound timeline and muxer start, the press share, photo grouping, track deletion, the photos permission, the analysis publish, the round buttons, the viewer's rules, the meter's backlog, the upright gaps, the label turn); the 1.1.1 fixes (Release111Test: the track mode's clock, lens geometry, turns, names and frame ring, the analysis copy's size and loop, the colour profile rules, WebM pauses, sound timeline, muxer start and size limit, the pacing after a stall, the photo permission); the 1.1.0 features (Release110Test: photo shots and the Media filter, noise-robust peaking, log strengths and profiles, fractional pacing, WebM timing, VP9 greying, preview layouts, track rows and lens intrinsics); clip notes (incl. the move out of the
                            settings file and one save per burst), presets and lens limits, frame
                            watch, audio meter (incl. who releases the microphone), orientation,
                            lens rules (frame rates, correction, listing, LEGACY stream cap),
                            proxy sizes, part names, stale temp files; RM Log, LUT interpolation
                            (tetrahedral, trilinear, tiled layout), the .cube reader (good and bad
                            files), the built-in looks, the colour plan, format availability and
                            the lens capability rules (ColourTest, FormatsCapsTest); the LUT loader
                            state and press refusal, the streaming .cube reader and import (BOM,
                            endless lines, failed writes), tetrahedral interpolation against a
                            barycentric reference, 10-bit tables (LoaderAndTableTest); codec rate
                            limits, the 8/10-bit rule, time left, frame-rate clamp and fallback,
                            multi-lens capabilities and the shipped licence texts (FormatsCapsTest);
                            review-cycle tests (Cycle6Test ... Cycle13Test: the HLG fallback, the
                            take's real proxy, taps during a set-up, face boxes, the codec wait), Look in proxy (ProxyLookTest);
                            0.4.0 (Release040Test): the clip shape and full-frame size, the HEVC
                            8-bit fallback, frame rate while reopening, the landscape record
                            slots, orientation lock, back steps, tap and long press, the level,
                            resolution names, the stills queue, the screen's look, looks, picture
                            styles and shipped presets; 0.5.0 (Release050Test): the Photo mode's
                            picture size and shape crops, brackets of 3-7 frames, HDR fusion (and
                            no halo), the DNG writer's tags, levels, matrices and orientation,
                            Photo and Video keeping their own settings, the tab bar and tools by
                            mode, the photo presets, direct (straight from the camera) takes,
                            slow motion and timelapse rates, A/P/M/C1/C2, volume keys, back
                            twice, the size line and the bits-per-pixel bitrate, the new tap and
                            long-press actions; 0.5.1 (Release051Test): locks cleared at start,
                            the clip's field of view held sideways, the rotate button, paused
                            time, the double tap, the Settings panels, the feedback's defaults
gradlew lintDebug           lint; fails the build on any new error, and a call newer than
                            Android 11 (NewApi) is always one. Release builds run it too.
```

Unit tests run with `returnDefaultValues = false`: a test that reaches an Android call fails
instead of quietly getting 0 or null, and the fake preferences throw on a type mismatch like the
real ones. Each test written for a fix was checked to fail with that fix reverted.

`lint-baseline.xml` lists the 32 lint warnings that came with the Open Camera engine and the build
setup; they are known and don't fail the build. It holds nothing of Reelmark's own code, manifest
or resources (`grep -cE 'app/reelmark|AndroidManifest|ic_flash|mipmap' lint-baseline.xml` is 0):
Reelmark's few deliberate exceptions are in `lint.xml`, each with its reason (one more sits in the manifest: `enableOnBackInvokedCallback`, read only from Android 13, with the reason beside it). Fix any other finding rather than adding it to either file.

## Install and run on the emulator

```
adb -s emulator-5554 install -r build/outputs/apk/debug/reelmark-debug.apk
adb -s emulator-5554 shell am start -W -n app.reelmark.camera/.CineActivity
```

`am start -W` prints the launch time (`TotalTime`). The app logs `camera ready N ms after
onCreate` and `recording started N ms after press` under the tag `Reelmark`.

## Screenshot and self-test modes

Android equivalents of the `--screenshot` / `--self-test` options of the Craft desktop apps,
passed as intent extras:

```
adb shell am start -n app.reelmark.camera/.CineActivity --es screenshot now.png
adb shell am start -n app.reelmark.camera/.CineActivity --es self_test selftest.json
adb pull /sdcard/Android/data/app.reelmark.camera/files/now.png
```

- `screenshot`: starts normally, waits about 120 frames after the camera is ready, saves the
  window as a PNG in the app's files folder and closes.
- `self_test`: drives the app like a person would and writes
  `{"version":1,"steps":[{"step","passed","detail"}]}`: `camera` (opened, and how fast), `move`
  (switches through every lens and checks each lens's ISO and shutter limits), `clamp` (an
  out-of-range ISO is limited to the lens; `move` also stores ISO 1600 before each switch and
  checks the stored value is within the new lens), `act` (records a short clip), `hud` (timecode,
  readouts and histogram are drawn), `media` (one thumbnail load per tile, none on redraws),
  `settings` (row labels worked out once, not per redraw). It closes the app when done.
  Since the LUT round it also runs `colour` and `stills`:
  - `colour`: the GPU's LUT, 17/33/65 points, tetrahedral and trilinear. An inverting table must
    invert the picture, and an identity table must leave it within a level. `--ez lut_tiled true`
    checks the tiled 2D texture path instead of the 3D one.
  - `stills`: every still format the phone offers is encoded at the full stream size (as the
    Still tool takes them, #154), decoded back (Android's decoders; libjxl for JPEG XL) and
    compared with the grab, so it must reach 28 dB PSNR.

Both need the camera and microphone permissions: the launcher installs with `adb install -g`, which
grants them; installed by hand, grant them once at the first start. These test hooks work only in debug builds,
only on a fresh start, and only with plain file names (no folders); a release build ignores them.
The self-test also has a `double-press` step (two presses 20 ms apart leave nothing recording).

From the desktop, `gradlew assemble` also builds `build/libs/reelmark-launcher.jar` (source in
`launcher/`), which runs the real app on an emulator through adb, with no window of its own. It
picks emulators only, `emulator-5554` first (`emulator-5562` is never used); a phone plugged in at
the same time is never touched, and runs only when named in `EMU_SERIAL`. It installs the debug APK
with `-g` (the permissions granted), starts it with `--ez skip_onboarding true` so a fresh install
goes straight to the camera, waits up to 4 minutes for a self-test result, and starts the test once
more if no self-test line has appeared after 40 s (a launch dropped by the theme restart just after
a boot). If no emulator is running it starts the project's 4K AVD itself (local name in
$REELMARK_AVD, set once as docs/EMULATOR.md says; without it the only AVD installed, and with several
it refuses with a message instead of guessing) (with
`-writable-system`, ANDROID_HOME set to the SDK for that process only, and `-qt-hide-window`, so
no window appears or takes focus while the GPU keeps drawing), waits until it has booted and its
cameras are up, and leaves it running for the next check (log: `%TEMP%/reelmark-emulator.log`):

```
java -jar build/libs/reelmark-launcher.jar                     install the debug APK and start Reelmark
java -jar build/libs/reelmark-launcher.jar --screenshot x.png  start it, wait ~120 frames, save the phone's screen
java -jar build/libs/reelmark-launcher.jar --self-test x.json  run the in-app self-test and save its result
                                                (about 35 s on a running emulator; with none running it starts
                                                one on software rendering (1.4.2), and a cold boot takes minutes)
```

## Driving the emulator

`tools/emu.py` (see its header): `shot`, `dump`, `find`, `tap`, `tapt`, `swipe`, `key`, `rot`
(force screen rotation), `turn` (physically turn the virtual phone, so its camera scene turns
too), `start`, `stop`, `top`, `sh`. `tools/step.py` does one tap + screenshot + UI dump;
`tools/options.py` opens each row of a settings list; `tools/crop.py` stacks the same region of
several screenshots for comparison. Screenshots are full device resolution (2160x3840).

- 0.5.3 test extras (debug builds): `--ez then_photo true` (a record test, then the Photo mode and
  one JPEG in the same process, #331; its summary is `<name>_photo.json`), `--ei turn_before_press
  <deg>` (a record test: the phone taken as turned to that side 1 s before the press, #334),
  `--ez no_raw true` (the lens counts as giving no RAW, #330), `--ez stack_fail true` (the long
  exposure's read-back fails, #344); 1.0.0: `--ez fail_encoder true` (every still format but JPEG
  fails to encode, #356); 1.0.1, record tests: `--ez direct_fail_once true` (the next direct prepare
  fails, #370), `--el build_delay_ms <ms>` (each direct build waits that long, #368), `--ez
  press_again true` (a refused press is made once more 1.5 s later). The record test's JSON also gives `codec_recorded`, `direct` and
  `capture_fps` (#349), and since 1.0.0 `lens_high_speed`, `lens_hlg10`, `lens_ten_bit` (#357); the screen tour has 18 screens (a take with the ISO panel open, #339).
- 1.1.3 (debug builds): `--es media_view clip,webm` opens the first, moves it to 70 %, then opens the
  second (#416: it must start at 0); every `media_view` launch logs the viewer's TalkBack nodes and
  whether the grid behind is hidden (#415, tag MediaScreen). During a take the log gives the meter's
  poll interval ('meter during the take', tag Reelmark) and a WebM take's sound read lag (tag
  WebmWriter), every 5 s (#417). Scripts: `build/r26_revert.py`.
- 1.1.2 test extras (debug builds, any launch): `--es media_view clip|webm|proxy|photo|pair` (Media's
  viewer on the newest one, #408), `--es open_tab camera|media|settings`, `--ez show_onboarding true`,
  `--ez skip_onboarding true` (the first-run screen counts as seen; the desktop launcher passes it),
  and for record tests `--ei webm_fail_write <n>` (the WebM take's nth write fails, #400). Scripts:
  `build/r25_viewer.py` (the viewer, three ways round), `build/r25_webm_runs.py` (a paused VP9 take's
  key frames, a failed write), `build/r25_tablet.py` (every screen at tablet sizes),
  `build/r23_layouts.py` (now any size, `TURN=1` turns the virtual phone), `build/r25_revert.py`.
- 1.1.4 (debug builds, record tests): `--ez webm_fail_stop true` (the WebM muxer's end reported as
  failed, as MediaMuxer.stop() throws: a take holding data must be kept, #428), `--ei pauses N` (with `pause_ms`: N pauses spread over the take, #440). `--es media_view tap_leave|tap_twice` (the newest clip tapped and Media left
  at once, or an older clip tapped and the newest at once: no viewer, or only the newest, #439). Scripts (1.4.10): `build/r53_revert.py` (output in `build/r53_revert.txt`). Test output: `build/r53_unit.txt`. Scripts (1.4.9): `build/r52_revert.py` (output in `build/r52_revert.txt`, the call sites and the engine included), `build/r52_dry.py` (phone-test's check_meter_log on a saved two-take log in both orders; output in `build/r52_dry.txt`), `build/r52_shots.py` (the chip after a narrow upright layout turned sideways), `build/r52_burst_shots.py` (the shutter's count through a held burst), `build/r52_source_check.py` (the source check three times; output in `build/r52_source_check.txt`). Test and build output: `build/r52_unit.txt`, `build/r52_asm.txt`. Scripts (1.4.8): `build/r51_revert.py` (output in `build/r51_revert.txt`). Test output: `build/r51_unit.txt`. Scripts (1.4.7): `build/r50_revert.py` (output in `build/r50_revert.txt`, the call sites and the engine wiring reverted too). Test and build output: `build/r50_unit.txt`, `build/r50_asm.txt`. Scripts (1.4.6): `build/r49_revert.py` (output in `build/r49_revert.txt`, the call sites reverted too), `build/r49_turned.py` (the turned popover tour both ways round, a 16:9 and a vertical clip, right- and left-handed; output in `build/r49_turned.txt`), `build/r49_turned_dbg.py` (one turned popover with its picture box and column room each way). Test and build output: `build/r49_unit.txt`, `build/r49_asm.txt` (gradle with --console=plain; the test count appended). Any launch (1.4.6, debug): `--ez left_handed true|false`. The debug popover log line now gives the picture box, the column room, the turn and the mirror. Scripts (1.4.5): `build/r48_revert.py` (output in `build/r48_revert.txt`), `build/r48_metercase.py` (phone-test's meter_source_verdict on sample lines; output in `build/r48_metercase.txt`), `build/r48_shots.py` (popovers with the controls turned by Reelmark, the zoom pill zoomed again in its fade, the upright landscape clip at 540x1200). Scripts (1.4.4): `build/r47_revert.py` (output in `build/r47_revert.txt`), `build/r46_bands.py [WxH] [dpi] [out]` (now with a 16:9 tour too; output in `build/r47_bands.txt`), `build/r47_narrow.py` (540x1200 with font scale 1.0 and 2.0, Video and Photo, upright and sideways), `build/r47_zoomup.py [mode]` (the zoom pill upright), `build/r47_meter_emu.py` (the meter source check and VP9 takes with and without the meter's reader; output in `build/r47_meter_emu.txt`). Any launch (1.4.4, debug): `--ez meter_source_check true` (the meter's source and the recording's read side by side for 3 s, their offset kept), record tests `--ez take_reader false` (no meter reader beside the recorder). Scripts (1.4.3): `build/r46_revert.py` (output in `build/r46_revert.txt`), `build/r46_shots.py` (the zoom pill, the torch tool tapped and the sideways frame-rate ruler in every pose), `build/r46_bands.py [WxH] [dpi]` (every popover with a vertical clip and a 2.39 frame; logs whether each lies beside the picture, moved into a free band or over it), `build/r46_narrow.py` (the upright readouts at 540x1200 with font scale 1.0, 1.3 and 2.0), `build/r46_burst_test.py` (a held burst at 10 and 15 a second and RAW + JPEG; output in `build/r46_burst.txt`). Any launch (1.4.3, debug): `--el zoom_show_ms N` (how long the zoom stays shown, for a screenshot with `--ef zoom_to`), `--es photo_aspect <shape>` (for any test, not only a photo test). Photo tests (1.4.3): the summary adds `burst_rate`, `burst_set_rate` and `burst_continuous`. Scripts (1.4.2): `build/r44_form.py` (popovers held open through turns and a column/strips switch, every '#543' line counted; output in `build/r44_form_after.txt`, and with the fix reverted by `build/r44_formrev.py` in `build/r44_form_revert.txt`), `build/r44_narrow.py` (the clock pill at 540x1200 with large system text), `build/r44_revert.py` (output in `build/r44_revert.txt`). Any launch (1.4.2, debug): `--ei open_cell N`, `--ei open_tool N` (a readout's or tool's popover opened once the camera is up). Scripts (1.4.1): `build/r43_lock.py` (the direction lock's arrow against locked and held takes, output in `build/r43_lock.txt`), `build/r43_revert.py` (output in `build/r43_revert.txt`); `build/r42_look2.py` and `build/r42_panels.py` again for the screens and popovers. Scripts (1.4.0): `build/r42_look2.py` (every pose, system-turned and turned by Reelmark, Video and Photo, any screen size), `build/r42_panels.py` (every popover upright and sideways), `build/r42_look3.py` (themes, level line, lock mark, busy shutter, rounded corners), `build/r42_revert.py` (output in `build/r42_revert.txt`). Any launch (1.4.0, debug): `--es theme graphite|purple|pink|contrast`, `--es level_colour <colour>`, `--es level_weight thin|normal|bold`, `--es level_style <style>`, `--ez level_on true`, `--ei rec_lock -1|0|1|3`, `--ez show_battery true`, `--es preview_layout fit|bars|fill`, `--ei test_corner_px N` (rounded corners of that radius laid out for). Scripts (1.3.5): `build/r41_emu.py` (VP9 takes' ends and the sound's log), `build/r41_revert.py` (output in `build/r41_revert.txt`), `build/r41_dry.txt` (the phone test's `webm-silence` check on two sample logs in `build/r41_dry/`). Scripts (1.3.4): `build/r40_emu.py` (VP9 takes' ends and the sound's log, a held burst and an HDR), `build/r40_revert.py` (output in `build/r40_revert.txt`). Scripts (1.3.3): `build/r39_emu.py` (a VP9 take's end, taps and swipes at 4x, a press's zoom kept), `build/r39_revert.py` (output in `build/r39_revert.txt`). Any launch (1.3.2): `--es volume_action zoom` (what the volume keys do, #505). Scripts: `build/r38_emu.py` (the volume key, a tap at 2x, an HDR at 2x, a held burst's formats, a VP9 take's end), `build/r38_revert.py` (output in `build/r38_revert.txt`). Photo tests (1.3.1): `--ei presses N` (each press as soon as the shutter takes the next; the summary gives press_to_ready_ms and shot_intervals_ms, #495), `--el hold_burst_ms N` with `--es shutter_hold burst|lock|nothing`, `--ei hold_rate`, `--ei hold_max`, `--es hold_format same|jpeg|heic` (the shutter held, #496). Any launch (1.3.1): `--es video_frame 16:9|2.39|1.85|4:3|1:1|custom`, `--es video_frame_custom 2.39:1`, `--es photo_custom_ratio 4:5` (#494), `--es open_tab media`. Scripts: `build/r37_photo.py` (photo timings), `build/r37_burst_test.py`, `build/r37_counter.py`, `build/r37_aspect_test.py`, `build/r37_revert.py` (output in `build/r37_revert.txt`). Any launch (1.3.0): `--ef zoom_to <ratio>` (with `--ei lens N`: that lens, then the zoom once it is set up, #498), `--es tools_taps 6,5,4` (the monitoring tools panel's chips tapped, a screenshot after each, #497), `--ez aeaf_lock_test true` (#500), `--es toast_test <text>` (a message with no panel open and a screenshot, #504; quote it for the phone's shell). Scripts: `build/r36_zoomtest.py`, `build/r36_metertest.py`, `build/r36_viewer.py`, `build/r36_ui.py`, `build/r36_black.py`, `build/r36_revert.py` (output in `build/r36_revert.txt`). Any launch (1.2.2): `--es panel_tour_toast <text>` (a message over each panel of the tour, #486, #487; quote it for the phone's shell, which splits an adb shell command's words again). `tools/emu.py turn <n> keep` turns the virtual phone without switching auto-rotate on (#488). Scripts: `build/r35_orient.py` (every orientation behaviour in Video and Photo, the level on and off), `build/r35_sweep.py` (slow 5-degree turns in each way of keeping the screen), `build/r35_toast.py`, `build/r35_hlgcheck.py`, `build/r35_perf.py` (upright speed), `build/r35_revert.py` (output in `build/r35_revert.txt`). Any launch (1.2.1): `--es panel_tour <tag>` (each readout's panel and each tool panel opened in turn, a
  screenshot of each, #481). Scripts: `build/r34_revert.py` (output in `build/r34_revert.txt`), `build/r34_levelsweep.py`
  (the level against a physical model), `build/r34_panels.py`. Any launch (1.2.0): `--el level_log N` (the level's drawing logged every N ms: the horizon on the
  screen, the line drawn, the turn and its target, #480), `--es level_style horizon|horizon_tilt|bubble|ticks|off`.
  Scripts: `build/r33_sheets.py` (landscape contact sheets, the phone turned with emu.py turn), `build/r33_perf.py`,
  `build/r33_levelsweep.py` (slow turns in 5-degree steps), `build/r33_revert.py` (output in `build/r33_revert.txt`).
  Photo tests (1.1.9): `--ez stack_ae_lock_test true` (a long exposure locks the exposure even on a lens that
  lists no AE lock, #473). `bash tools/phone-test.sh --checks-on-log <log> <n> <n> <n> [codec]` runs the 1.1.x
  checks on a saved log (#474). Scripts: `build/r32_revert.py` (output in `build/r32_revert.txt`),
  `build/r32_revert474.py`, `build/r32_runs.py`. Any launch (1.1.8): `--ez force_hlg_derived true` (an HLG take's proxy and stills converted to Rec.709
  even on this SDR session, #471), `--ez hlg_convert_check true` (one frame converted on the GPU and the CPU and
  compared, logged), `--es lut_import_file <name.cube>` (a .cube in the app's files imported and put in use, #470);
  record tests: `--ez lut_delete_mid_take true` (the LUT in use asked to be deleted half way, #470). Scripts:
  `build/r31_revert.py` (output in `build/r31_revert.txt`), `build/r31_revert466.py` with `build/r31_pickavd.jsh`,
  `build/r31_runs.py`. Any launch (1.1.7): `--ez flip true|false` (Flip, also outside record tests, #461). Scripts: `build/r30_revert.py`
  (output in `build/r30_revert.txt`), `build/r30_flip.py`. Any launch (1.1.6): `--es tap_action exposure|focus|...` (the tap action, #454),
  `--ez proxy_part_fail true` (record tests: the proxy file fails just after its sound is opened, #451).
  Any launch (1.1.5, #446): `--ez test_pictures true` (the files pushed into the app's
  `files/testpics/` published to Pictures/Reelmark as RMTEST_*), with `--ei test_avif10_px N` (also a
  10-bit AVIF N pixels wide written by the AV1 Main 10 encoder). `--es media_view photo:<text>` opens the newest photo whose
  name holds <text>. Any launch: `--ez show_battery true|false` (Settings' battery label), `--es test_toast <text>`
  (that message shown every 2 s from 3 s to 13 s, for screenshots of a turned toast, #434).
  `build/r23_layouts.py` now turns the virtual phone for the sideways sheets by default (#427;
  `ROT=1` forces the screen as before). Scripts: `build/r27_revert.py`; 1.1.6: `build/r29_revert.py` (output in `build/r29_revert.txt`), `build/r29_runs.py`, `build/r29_tabs.py`, `build/r29_return.py`, `build/r29_pickavd.jsh`; 1.1.5: `build/r28_revert.py`, `build/r28_png16.py` (a 16-bit PNG), `build/r28_view.py` (the #446 pictures in the viewer).
- 1.1.1 test extras (debug builds): `--ez vp9_fail_configure true` (the next VP9 encoder's set-up
  fails, #392), `--es layout_clip_shape auto|landscape|vertical` (any launch: the clip's shape for
  the layout sheets, #387). Scripts: `build/r23_masks.py` (focus assist and false colour three
  ways round, #382), `build/r23_track.py` (track mode straight from the camera and paused),
  `build/r23_webm_runs.py` (paused, quick, failed and size-limited VP9 takes, the WebM's block times
  read per track), `build/r23_layouts.py` (the layouts with 9:16 and 16:9 clips), `build/r23_revert.py`.
- 1.1.0 test extras (debug builds). Record tests: `--ez fractional true` (23.976 / 29.97 / 59.94
  with `--ei fps 24|30|60`, #299), `--es codec vp9` (VP9 in WebM), `--es colour_profile
  standard|flat|loglow|log|logstrong` (applied after `colour_mode` and `lut`, #301), `--ez track
  true` (track mode, #297); the JSON also gives `rate`, `colour_profile`, `log_strength`,
  `track_rows` and `track_name` (the track files are `Documents/Reelmark/<track_name>_track.csv` and
  `_lens.json`). Any launch: `--es media_filter all|clips|photos` (Media opens on that list after
  2.5 s), `--ez media_delete_photo true` / `--ez media_delete_clip true` (the newest photo, every file
  of it, or the newest clip with its proxy and track files, is deleted without the dialog after
  4 s), `--es tools peak|zebra|false|none` (the picture tools on, the rest off; with `--es peak_sens
  1..10`), `--ez engine_peaking true` (focus assist as the engine drew it before 1.1.0, for the
  comparison), `--es preview_layout fit|bars|fill`, `--es ui_style modern|retro` (#300). Scripts:
  `build/r22_takes.py` (the 1.1.0 takes, frame steps read from the MP4), `build/r22_peakperf.py`
  (gfxinfo with and without each focus assist), `build/r22_layouts.py` (the layouts and styles,
  three ways round, two screen sizes), `build/r22_372.sh` (phone-test's screen step with the cable
  pulled).
- `--es bench hdr|heic|avif` (0.5.2, any launch of a debug build): times work that was too slow on
  the test phone, at its picture sizes, and saves nothing: `hdr` fuses four 4624x3472 frames as the
  Photo mode's HDR does, `heic` and `avif` encode a 4032x2268 and a 1920x1080 picture; the times are
  logged ('bench ...', tag Reelmark; the HDR's phases in its 'HDR:' line, the encoder's name in
  StillWriter's line).
- `--ei surface_dataspace <n>` (0.5.2, any test): the encoder surfaces get this data space instead
  of BT.709, to show the encoder follows the surface's tag (281149440 = BT.601 625: the clip's colr
  box then reads primaries 5, matrix 6; `build/r18_colr.py <clip>` reads it).
- The start is traced in every build's log (0.5.2): 'start to first frame: process to onCreate N
  ms, super, theme N, settings read N, ... layout and first draw N; N ms after onCreate began'.
  `build/r18_coldstart.py <apk> <label>` installs an APK and gives five cold starts with it.
- `--es screen_tour <tag>` (0.5.1, any launch of a debug build): shows 18 screens in turn (Video,
  its frame-rate, exposure, monitoring and LUT panels, a short take and the same take with the ISO
  panel open (0.5.3), the slate, Media, Settings'
  three panels, Photo with its drive, format and timer panels, the controls hidden), saving
  `<tag>_NN_<screen>.png` for each in the app's files folder, then goes back to the mode it found.
  `build/r19_tour.py` runs it upright and both landscape ways and makes a contact sheet each
  (`build/r17_tour.py`, also at 1080x2340, waits for the 17th screen only); phone-test.sh pulls the
  phone's into its archive.
- `tools/phototest.py <name> [out] [am extras]` (0.5.0): starts Reelmark in the Photo mode with
  `--es photo_test <name>`, presses the shutter once the camera is ready (a long exposure that
  runs until pressed again, or an interval run, is stopped after `--el hold_ms`), waits for every
  picture to be saved, and fetches the summary (drive, format, shape, pictures saved, press to
  capture and to picture, the picture size, stacked frames). Its extras: `--es photo_format
  jpeg|raw|raw_jpeg|heic|avif|png|webp|jxl`, `--es photo_drive single|burst|bracket|hdr|interval|long`,
  `--es photo_aspect 4:3|16:9|1:1|3:2|2.39:1`, `--ei photo_timer S`, `--ei burst_n N`, `--ei bracket_n N`,
  `--ei hdr_n N`, `--ez hdr_keep true`, `--ei interval_s S`, `--ei interval_n N`, `--es long_kind
  light|water|bulb`, `--ei long_s S`, `--ei lens N` / `--ez main_lens true`. `build/r16_photo.py` runs
  the set used for 0.5.0.
- `tools/rectest.py <name> [lens] [out] [am extras]`: starts Reelmark with `--es record_test
  <name>` (optionally `--es clip_shape auto|landscape|vertical` (0.4.0: the clip's shape; `--ez
  vertical true` still means always vertical), `--es resolution 2160|1080|720` (0.4.0: the size by
  its short side, where the lens has it), `--ei lens N` or `--ez main_lens true` (the main back lens, role W or nearest
  26 mm, whatever its index on the phone, #240), `--ez vertical true`, `--ez proxy true`, `--ez look_in_proxy true|false` (#212), `--ez flip true`,
  `--ez mirror false`, `--ei fps N`, `--es audio_src auto|none|camcorder|mic|unprocessed|voice`,
  `--ez exposure_auto true` (0.5.1, any test: exposure, white balance and focus automatic, no
  lock), `--ei test_orientation 90` (0.5.1: the phone taken to be held sideways, so a phone on a
  table records a sideways take), `--ei rotate_to -1|0|1|3` (0.5.1: the rotate button's choice),
  `--el pause_ms N` (0.5.1: a pause that long a third of the way in),
  `--es capture_mode video` (0.5.0: any launch can start in `photo` or `video`), `--es lapse_s 0.5`
  (0.5.0: a timelapse, seconds between frames), `--ez direct true` (0.5.0: the take straight
  from the camera to the encoder whatever the codec, #261's path on the emulator),
  `--el hold_ms N` (take length, default 2500)), records,
  then fetches a still from the clip and a summary (size, press-to-start, press-to-first-frame,
  the state half way, at the end and after the stop, roll-over parts, frames). Each run has its
  own name on the phone, so nothing there needs deleting. Turn the phone first with
  `emu.py turn` to check other orientations.

  Failure hooks for checks (debug builds, reset at every fresh launch): `--el max_bytes N` (tiny
  parts: roll-over), `--el proxy_max_bytes N` (tiny proxy pieces: the proxy's own roll-over),
  `--ez fail_next_part true` (the first attempt at the next part fails and is retried),
  `--el free_bytes N` (fake free space), `--ez fail_start true`,
  `--ez fail_proxy_start true`, `--ez double_press true` (stop 20 ms after the start, then try a
  third press), `--ez fail_gl true`, `--ez bad_shader true`, `--el gl_delay_ms N` (the GPU
  pipeline comes up late), `--ez no_surface true` (camera sessions without the recording surface),
  `--el lut_delay_ms N` (every LUT load takes N ms longer: an early press with 'Look in clip' must
  be refused, #160; works with any launch, not only record tests), `--ez still_oom true` (every
  still's encode runs out of memory: the take must go on and be saved, #176), `--ez pbo_oom true`
  (the next still's read-back runs out of memory once with its pixel buffer mapped: the still
  after it must be saved, #190), `--ez force_hlg_profile true` (any launch: HLG10 asked for on any
  lens, to see which session path carries a dynamic range, #185), `--ez hlg_refused true` (the
  recorder takes HLG and the HLG-tagged target is refused: it must fall back and say so, #187; an
  H.264 recorder stands in for the emulator's missing HLG profile), `--ez error_drop true` (any
  launch: a camera error with an app key dropped in the same message; the app must survive and
  reopen the camera, #201), `--ez hlg_prepare_fail true` (the recorder takes HLG and its first
  prepare fails for another reason: HLG must be tried again, #206), `--ez error_loop true` (any
  launch: a camera error 1 s after every set-up: at most two reopens, #208), `--ez fail_reopen
  true` (any launch, with `error_drop`: every reopen fails to open the camera: a second try, then
  a message, #209), `--el encoder_delay_ms N` (any launch: the encoder list is built N ms later,
  so a 10-bit or HLG codec decision waits: nothing is prepared, a press is refused and a test
  starts only once it is decided, #226, #227), `--ez release_mid_copy true` (any launch: the
  next still's copy-out has the pipeline released between two slices: the copy must stop without
  reading the buffer, #229), `--ez proxy_on_at_press true` (record test: Proxy turned on and the
  press made at once, while the new take is being prepared, #230), `--ez proxy_race true` (record test: a take without a proxy is being
  prepared when Proxy is turned on, and the press comes while the newer take is built, #236),
  `--el proxy_delay_ms N` (record test: each proxy file waits N ms before it is published, so its
  clip can be deleted meanwhile: the proxy must go too, #244), `--ez reopen_once true` (any test:
  the first prepare reopens the camera as an HLG10 decision does: the test must wait for the
  reopened camera, #243), `--ez a11y_click_media true` (any launch: 2 s after camera-ready the
  Media tab's accessibility node is clicked, as TalkBack does, #242), `--ez a11y_ruler_step true`
  (any launch: the ISO readout's node is clicked and its ruler scrolled forward one tick, #242),
  `--ez a11y_slate_take true` (any launch: the slate is opened and its 'Take …, increase' node
  clicked, #250), `--ez test_faces true` (any
  launch, with Show detected faces on: two test faces drawn as detected ones, mapped by the
  engine's own matrix, #225). Every hook is reset at each fresh start (#193). A test running when Reelmark
  rebuilds its own screen for the other bit depth goes on in the rebuilt one (#204). Before cycle
  8's fixes, HLG tests on a front lens crashed this emulator: see docs/EMULATOR.md.

  Colour and formats for a run (they stay saved, like the other settings extras):
  - `--es colour_mode none|look|log`, `--es lut b:rm709|b:rmsoft|b:rmrich|b:rmmono|f:<file>.cube`,
    `--es lut_interp tetra|trilinear`, `--ez lut_tiled true`;
  - `--es codec h264|hevc|hevc10|hlg|av1`;
  - `--ez still true --es still_format jpeg|heic|avif|png|webp|jxl|dng` (a still half way through
    the take; DNG can't be taken while recording, so take it with the Still tool instead), or
    `--ei stills N` (N stills spread over the take, #178).

  The summary also says `colour`, `lut`, `colour_source` (CURVE, STANDARD or HLG),
  `lut_texture` (3d or tiled), `lut_uploaded`, `press_refused` (why the press was refused, if it
  was), the take's `colour_note` and `proxy_lut` as its notes keep them and `proxy_started`
  (whether its proxy really started, #214, #215), `stills_asked` / `stills_saved` / `stills_failed`, `still_format` and `fps`.
- `tools/startlag.py <name> <x> <y> [runs]`: measures, from outside and the same way for any
  app, the time from finger-down / finger-up on a record button to the first frame reaching the
  clip file (Android's MP4 writer log). Used to compare Reelmark with the original. **Turn sound
  off in the app first** (Reelmark: `rectest.py x 0 shots --es audio_src none` once): with sound
  on the writer times the first sound sample, not the first frame (#109). It warns when the clip
  had sound and prints Reelmark's in-app first-frame figure beside each run. A missing finger-up
  marker is reported as missing, not guessed; `startlag.py --check` tests the parser.

`tools/engine_res.py` regenerates `src/main/res/values/engine_strings.xml` (the Open Camera
strings the engine needs) from an Open Camera checkout.
