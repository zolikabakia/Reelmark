# Performance

Measured on the project's 4K AVD (local name in $REELMARK_AVD; Android 15, x86_64, 2160x3840 at 640 dpi, 2 GB
RAM), debug build, back camera unless noted.

## 1.4.0 (2026-12-25): the layout overhaul (#526-#537)

At 1080x2400 / 420 dpi, upright, preview layout fit (`build/r35_perf.py`), the emulator on software
rendering (`-gpu swiftshader_indirect`; its host GPU path hung in 1.3.0), so the times are slower than the
host-GPU figures below. Before: the committed 1.3.5 built in a scratch worktree; after: 1.4.0; the same
emulator session, one after the other (outputs in `build/r42_perf_before.txt` and `build/r42_perf_after.txt`):

| | 1.3.5 | 1.4.0 |
|---|---|---|
| cold start (am start -W TotalTime), median of 5 | 1291 ms | 1299 ms |
| camera ready after onCreate, median of 5 | 1215 ms | 1224 ms |
| idle camera screen, 10 s: janky frames / 90th percentile | 14.9 % / 17 ms | 20.5 % / 17 ms |

No change beyond the emulator's own spread (its idle janky share has been 13-27 % since 1.2.0, the 90th
percentile the same). The new per-frame work is small: the auto readouts are read five times a second
and redrawn only when one changes, the white balance estimate is a few dozen arithmetic steps, and the
popovers, safe area and turned picture are worked out at layout time only. The take's figures weren't
measured: the script's UI dump found no Record node on either build in this session.

## 1.3.1 (2026-12-25): stills (#495)

Single pictures, five presses each as soon as the shutter takes the next, three runs, the emulator's back
lens, 4:3 (`build/r37_photo.py`; before: 1.3.0 with only the measuring added, after: 1.3.1; outputs in
`build/r37_photo_before.txt` and `build/r37_photo_after.txt`), medians:

| | JPEG before | JPEG after | HEIF before | HEIF after |
|---|---|---|---|---|
| press to capture | 437 ms | 465 ms | 405 ms | 479 ms |
| press to the picture | 633 ms | 663 ms | 602 ms | 677 ms |
| the shutter ready again | 616 ms | 662 ms | 630 ms | 653 ms |
| press to the next press | 633 ms | 666 ms | 644 ms | 667 ms |
| five pictures saved | 3266 ms | 3554 ms | 3867 ms | 3867 ms |

No change the emulator can show: its camera takes ~420 ms to start any capture. On the test phone (the
1.2.1 run, phone-results/20261224-205122, local) the capture started 3-6 ms after the press and the
picture came 262-355 ms after it (the camera's own processing), saved 59-312 ms later on the photo
thread. What 1.3.1 changes is the preview, which the engine stopped before every still and restarted
after: it now keeps running with the flash off. There was no pre-capture autofocus (focus is
optimised for latency) and the encoding and saving were already off the capture path; the shutter
takes the next press within ~10 ms of the picture. phone-test.sh's photo-timing step measures the phone.

A held burst (#496) takes its pictures as fast as the camera delivers them, up to the rate chosen:
2.0 a second on the emulator (`build/r37_burst.txt`).

## 1.3.0 (2026-12-25): the take meter's chain (#499)

From the sound captured (the microphone's own clock) to the meter drawn on the screen, 8 s takes on the
emulator (`build/r36_metertest.py`, output in `build/r36_meter.txt`; the app logs it every 5 s in debug builds):

| | MP4 take | VP9 take |
|---|---|---|
| sound to screen, average / longest | 19-22 ms / 35 ms | 33-36 ms / 55 ms |
| the microphone to the read | (the meter's own reader) | 6 ms |
| the read to the meter | 6-8 ms | 13-15 ms |
| the meter to the screen (the next frame) | 13-14 ms | 14 ms |
| WebM sound read lag, average / longest | | 9 ms / 23 ms (162-169 ms on the test phone in 1.2.1) |

The MP4 take's meter listens to the microphone alongside the recorder (MediaRecorder's own peak, which
lagged about half a second on the test phone, is used only where the phone silences a second reader).

## 1.2.2 (2026-12-24): the upright camera screen cleared (#492, #493) and the person's frame (#488)

At 1080x2400 / 420 dpi, upright, preview layout fit, a 9:16 clip (`build/r35_perf.py`, after a cold boot;
output in `build/r35_perf_after.txt`; no before run: the 1.2.0 figures below were taken sideways):

| | after |
|---|---|
| cold start (am start -W TotalTime), median of 5 | 515 ms |
| camera ready after onCreate, median of 5 | 498 ms |
| idle camera screen, 10 s: janky frames / 90th percentile | 26.9 % / 18 ms |
| a take, 10 s: janky frames / 90th percentile | 3.6 % / 18 ms |

The upright screen now places two backing views and the same controls; the person's frame places each
control with View.rotation, which costs nothing per frame. The idle screen's janky share is the
emulator's (20-27 % in every run since 1.2.0, with the 90th percentile at 18 ms).

## 1.2.0 (2026-12-24): the camera screen held sideways redesigned (#479)

At 1080x2400 / 420 dpi, the phone turned with tools/emu.py turn, preview layout fit (`build/r33_perf.py`,
before: 1.1.9's layout, after: 1.2.0's, each after a cold boot; outputs in `build/r33_perf_before.txt`
and `build/r33_perf_after.txt`):

| | before | after |
|---|---|---|
| cold start (am start -W TotalTime), median of 5 | 776 ms | 724 ms |
| camera ready after onCreate, median of 5 | 830 ms | 861 ms |
| idle camera screen, 10 s: janky frames / 90th percentile | 20.4 % / 18 ms | 21.6 % / 19 ms |
| a take, 10 s: janky frames / 90th percentile | 4.9 % / 18 ms | 2.6 % / 19 ms |

Within the emulator's spread (the after run's first cold start, 1687 ms, came right after a batch of
screen tours): the new layout adds three plain backing views and draws the same controls, so it costs
nothing measurable. The idle screen's janky share is the emulator's (it was the same before).

## 1.1.6 (2026-12-24): nothing redraws behind Media and Settings (#445)

Frames drawn in 5 idle seconds (`dumpsys gfxinfo`, `build/r29_tabs.py`, twice each): the camera 226
and 240, Media 0 and 0, Settings 0 and 0 (both ~237 before: the camera's picture, the histogram and
the meters kept redrawing under them). The camera stays open behind the other tabs, so the way back
costs nothing: the picture is live in the first screenshot after the tap (`build/r29_return.py`).

## 1.1.4 (2026-12-24): review cycle 17's fixes

The self-test after a cold boot and one warm-up take (`build/r10_selftest.py`): the camera opened
579 / 596 ms from the start (3D / tiled LUT path), the take started 38 / 39 ms and its first frame
came 76 / 64 ms after the press, in line with 1.1.0. One change lightens the idle screen: the
camera screen no longer lays itself out again once a second (the resolution badge's unchanged text
asked for it, and the timecode and battery were placed twice in each pass, #275). The camera still
draws ~47 frames a second behind the Media and Settings tabs, as before (#445, open).

## 1.1.0 (2026-12-24): the feature requests #297-#302

Same emulator, debug build, a fresh cold boot and one warm-up take (`build/r18_coldstart.py`, the
self-test on both LUT paths, `tools/phototest.py` twice):

| | 1.0.0 | 1.1.0 |
|---|---|---|
| Launch, debug build (5 cold starts) | 861, 776, 694, 692, 650 ms (median 694) | 543, 591, 548, 577, 619 ms (median 577) |
| Camera ready, the same starts | 611-877 ms (median 691) | 538-632 ms (median 544) |
| Record start, press to first frame (self-test, 3D and tiled LUT paths) | 196, 99 ms (recording started 125, 81) | 76, 151 ms (recording started 39, 116); an earlier run of the same build 93, 76 |
| Photo, press to capture / to the picture (2 presses, JPEG) | 405, 419 / 608, 609 ms (0.5.3) | 406, 426 / 600, 614 ms |

What 1.1.0 adds to these paths: nothing at start beyond reading three more settings. The engine's
preview copy (`getBitmap` on the UI thread) now runs only for the histogram and zebra; focus assist
and false colour have their own copy on a background thread (below). A take with a fractional rate,
a VP9 take or track mode adds work only while recording. The launch and camera-ready numbers are
better than 1.0.0's, but within this emulator's spread; record start and shutter lag are unchanged.

**Focus assist and false colour (#298, #65)**, `build/r22_peakperf.py`: gfxinfo over 10 s of
preview, twice each, the same launch with only the tool changed:

| Tool on | Frames | Janky | Frame time p50 / p90 / p95 | Copy + analysis (background thread) |
|---|---|---|---|---|
| None | 490, 473 | 22.9, 27.3 % | 19 / 31 / 32, 18 / 30 / 32 ms | - |
| Focus assist, Reelmark's (1.1.0) | 493, 466 | 22.3, 29.6 % | 17 / 27 / 32, 17 / 19 / 21 ms | 7.5, 4.5 ms per copy (480x270, every 120 ms) |
| Focus assist, the engine's (before 1.1.0) | 429, 507 | 34.3, 16.8 % | 26 / 34 / 38, 25 / 34 / 38 ms | (on the engine's preview path) |
| False colour (its copy now off the UI thread) | 477, 489 | 26.2, 23.5 % | 17 / 21 / 23, 24 / 32 / 34 ms | 5.2, 24.9 ms per copy (192x108, every 150 ms) |

The emulator's janky share moves by 10 points between identical runs, so the frame times are the
better guide: with Reelmark's focus assist the median frame stays at the no-tool level (17-19 ms),
while the engine's took 25-26 ms. The analysis copy is timed in debug builds ('analysis (focus
assist): N ms average over 50 copies, off the UI thread', tag Reelmark). The test phone's numbers
come from its own run.

**Fractional rates (#299)**, `build/r22_takes.py`: the emulator's camera gives 30 fps at 30, so
the 29.97 clip had 238 frames, every one 33.367 ms apart (1001/30000 s). At 24 it gives only 16 fps
(a whole-rate 24 clip had 62.5 ms steps). There the 23.976 clip keeps its frames on the
1001/24000 s grid, 41.7 or 83.4 ms apart, and its length matches real time (7.908 s for a 7.9 s
take). A phone that gives 24 fps steps by 41.708 ms throughout.

## 1.0.0 (2026-12-23): the fix round after review cycle 15

Same emulator, debug build, a fresh cold boot (`build/r18_coldstart.py`, then the self-test):

| | 0.5.3 | 1.0.0 |
|---|---|---|
| Launch, debug build (5 cold starts) | 601, 742, 1128, 700, 639 ms (median 700) | 861, 776, 694, 692, 650 ms (median 694) |
| Camera ready, the same starts | 590-1062 ms (median 714) | 611-877 ms (median 691) |
| Record start, press to first frame (self-test, both LUT paths) | 115, 73 ms | 196, 99 ms (recording started 125, 81 ms) |

What 1.0.0 adds to these paths: nothing at start or at a Video press except one check that a
direct take's surface is in the session (direct takes only); a RAW frame is now copied out when it
arrives (about 10-20 ms a 16 MP frame on the camera thread, in the Photo mode with RAW only). The
numbers are within this emulator's spread (record start ranged 56-196 ms over the last rounds,
measured the same way).

## 0.5.3 (2026-12-23): the fix round after review cycle 14

Same emulator, debug build, after a cold boot (`build/r18_coldstart.py`: install, a warm-up start,
5 cold starts; the set right after the boot is given too, as it still carries the boot's warm-up):

| | 0.5.2 | 0.5.3 |
|---|---|---|
| Launch, debug build (5 cold starts) | 612, 702, 641, 604, 662 ms (median 641) | 601, 742, 1128, 700, 639 ms (median 700); right after the boot 2243, 988, 1061, 698, 844 |
| Camera ready, the same starts | 552-724 ms | 590-1062 ms (median 714) |
| Record start, press to first frame (self-test, both LUT paths) | 146, 56 ms | 115, 73 ms (recording started 98, 65 ms) |
| Photo, press to capture / to the picture (2 presses, JPEG) | 385 / 582 ms (0.5.1) | 405, 419 / 608, 609 ms |

What 0.5.3 adds to these paths: nothing at start in Video (the RAW rules run only when a Photo
session with RAW is built, the direct-route clean-up only when leaving it), one comparison per
orientation change while takes go straight from the camera, and the round buttons drawn after the
panel. The launch and camera-ready medians are within this emulator's spread (0.5.0 measured 653-903
ms the same way); the one start of 1128 ms is the kind of outlier it shows every few starts. Record
start and shutter lag are unchanged.

## 0.5.2 (2026-12-23): real-phone run 3

Run 3 measured a cold start of 1209-1326 ms (TotalTime) on the test phone, with the **debug**
build (test hooks, not optimised), an HDR of four 4624x3472 frames that hadn't finished after 60 s,
and HEIC stills of 12-14 s. Same emulator; cold starts by `build/r18_coldstart.py` (install, one
warm-up start, then 5 cold starts), release and debug back to back on a freshly booted emulator for
the release pair (it slows down after about 25 camera opens):

| | 0.5.1 | 0.5.2 |
|---|---|---|
| Launch, release build (5 cold starts) | 350, 353, 432, 350, 331 ms (median 350) | 357, 386, 356, 569, 411 ms (median 386) |
| Camera ready, release build | 390-519 ms | 433-635 ms |
| Launch, debug build (5 cold starts) | 950, 805, 669, 652, 701 ms (median 701) | 612, 702, 641, 604, 662 ms (median 641); an earlier run 712, 676, 604, 617, 589 (median 617) |
| Record start, press to first frame (self-test, both LUT paths, after a cold boot) | 121, 125 ms | 146, 56 ms (recording started 93, 42 ms); an earlier run 179, 182 ms |
| HDR of 4 exposures at 4624x3472, debug build (`--es bench hdr`) | not measured (over 60 s on the phone) | 3.6 s (small copies 37 ms, grid 220, band decode 409, fusion 2966 on 3 threads) |
| HEIC 4032x2268 / 1920x1080 (`--es bench heic`, the emulator's software encoder) | not measured here | 1.9 s / 0.36 s (211 ms per MP) |
| AVIF 4032x2268 / 1920x1080 (`--es bench avif`) | not measured here | 2.5 s / 0.32 s |

Where the start goes (the new trace, 'start to first frame: ...'), debug build on the emulator:
the process before onCreate about 100-140 ms, reading the settings 60-70 ms of which about 50 ms
was bringing them up to date at every start (now once per version: 17-22 ms left), the test-hook
reset and its class loading 36-47 ms, the lens list 60-110 ms (now read on its own thread from
the first moment of onCreate: 1-7 ms waited, 30-60 ms when the emulator is slower), views 30-40
ms, the engine's preview 25-38 ms, layout and first draw 35-60 ms. In the release build all of
Reelmark's own work up to the first frame is about 100 ms (the lens list wait the largest part,
20-40 ms); the rest of its 350-390 ms is Android starting the process and showing the window, so
the release launch didn't change beyond this emulator's spread. The test phone's 1.2 s was the
debug build: phone-test now measures the release build as well, each start with its trace.

The record start was 179 and 182 ms in a first self-test and 146 and 56 ms in the last one (after a
cold boot, both LUT paths): the emulator's usual spread (0.5.0: 120-161 ms the same way).

## 0.5.1 (2026-12-23): the person's feedback and real-phone run 2

Same emulator, debug build, after about 15 camera opens since its boot (`build/r16_perf.py`,
`tools/phototest.py`):

| | 0.5.1 |
|---|---|
| Launch, Video (3 cold starts) | 712, 1046, 940 ms (median 940) |
| Camera ready, Video | 692, 1152, 876 ms (median 876) |
| Launch, Photo (3 cold starts) | 790, 675, 662 ms (median 675) |
| Camera ready, Photo | 745, 678, 643 ms (median 678) |
| Photo, press to capture / to the picture | 385 / 582 ms |
| Record start, press to first frame (self-test, both LUT paths, after a cold boot) | 121, 125 ms (recording started 84, 120 ms) |

What 0.5.1 adds to a start: clearing the locks (one preference write), three small round buttons,
and the Settings panel chosen when Settings opens; nothing on the camera's path. The numbers sit
between the two 0.5.0 sets below, in this emulator's usual spread; the navigation bar now showing
moves the upright layout up by its height but draws nothing more.

## 0.5.0 (2026-12-23): the Photo mode, direct takes, slow motion and timelapse

Same emulator, back camera, upright, debug build (`build/r16_perf.py`; Photo and Video each set
once, then 3 cold starts each). No side-by-side run against 0.4.0 was made this round, and the
emulator's own state moved the numbers more than any change could: the same build measured
after about 40 camera opens and again right after a cold boot:

| | Video | Photo |
|---|---|---|
| Launch, after ~40 camera opens (4 starts) | 903, 679, 653, 790 ms (median 734) | 637, 607, 673, 1271 ms (median 655) |
| Camera ready, the same starts | 907, 697, 677, 810 ms (median 753) | 626, 614, 671, 1330 ms (median 648) |
| Launch, right after a cold boot (3 starts) | 1324, 1027, 963 ms (median 1027) | 1015, 1054, 1123 ms (median 1054) |
| Camera ready, the same starts | 1377, 1144, 1078 ms (median 1144) | 1091, 1110, 1118 ms (median 1110) |

0.4.0 measured 607 / 619 ms upright on a warm emulator; right after a boot this emulator has
started in about 1.0-1.2 s before ('Launch, right after boot' further down). What 0.5.0 adds to the start is small (a
preference type check, the phone's accent colour, the high-speed rates read from the lens list
already read); a real A/B against 0.4.0 is owed (next round or the phone run's cold starts).

| | 0.5.0 |
|---|---|
| Record start, press to first frame (self-test, both runs after the cold-boot run) | 120, 161 ms (recording started 76, 142 ms) |
| Direct take, press to recording (one repeating-request change, #261) | 55, 68 ms |
| Photo, press to capture start (continuous autofocus, emulator camera) | 397-460 ms (12 presses) |
| Photo, press to the first picture | 585-743 ms |
| HDR of 4 exposures, 1280x960, fused (two bands) | 341 ms (single band: about the same) |
| DNG, 1280x960, written by Reelmark's writer | 57 ms |
| Long exposure, frames stacked | 48 in 3 s (the emulator camera's 16 fps), half float |

The first self-test after the cold boot and a fresh install ran with everything slow (2.7 s from
press to recording, the system still compiling the new APK) and its stills step didn't finish
within the script's 7 minutes; the next two runs passed 10/10 at the numbers above.

## 0.4.0 (2026-12-23): the real-phone run's fixes, the vertical picture, looks and presets

Same emulator (2160x3840, 640 dpi), back camera, upright, debug builds.

**0.3.1 against 0.4.0 side by side** (`build/r15_ab.py`, `build/r15_ab2.py`; 0.3.1 built from the
last commit in a temporary worktree), installed in turn, an uncounted start after each install:

| | 0.3.1 | 0.4.0 (first build) |
|---|---|---|
| Launch, 8 cold starts | 567, 535, 547, 551, 518, 535, 527, 682 ms (median 547) | 859, 592, 960, 675, 773, 665, 582, 590 ms (median 675) |
| Camera ready | 577, 548, 551, 564, 531, 583, 539, 747 ms (median 564) | 807, 569, 897, 656, 775, 640, 630, 576 ms (median 656) |
| Record start, press to first frame | 46, 45 ms | 67, 47 ms |
| Still tool shutter lag (press to frame grabbed, JPEG) | 40, 29, 19, 21 ms (median 29) | 23, 43, 20, 23 ms (median 23) |

The first 0.4.0 build was slower to start. Two changes followed: the level's sensor now starts
600 ms after the screen resumes (it was registered during the start), and the cost of the upright
picture was measured on its own (`build/r15_shapestart.py`, the same 0.4.0 build, 4 starts each,
alternating):

| | Upright, vertical picture (the new default) | 'Always landscape' (0.3.x's box) |
|---|---|---|
| Launch | 599, 690, 607, 597 ms (median 607) | 541, 531, 534, 516 ms (median 534) |
| Camera ready | 603, 710, 619, 596 ms (median 619) | 590, 567, 532, 516 ms (median 567) |

With the old box 0.4.0 starts as 0.3.1 did (534 / 567 against 547 / 564 ms): the rest of 0.4.0 costs
nothing at start. The vertical picture costs about 70 ms to the first frame and 50 ms to
camera-ready on this emulator: the preview fills 2160x3840 pixels instead of a 2160x1215 box, a
larger surface for the first frame. That is the bigger picture the person asked for; a phone's
screen (1080x2400) has a quarter of the pixels, so the cost should be smaller there (to measure on
the test phone with tools/phone-test.sh's cold starts).

- **Stills (#263):** the Still tool is held only for the grab (20-43 ms here); encoding waits in a
  queue on its own thread, so a slow HEIC or AVIF never holds the next still.
- **Tap marker, level, accessibility:** drawn with the overlay at no measurable cost; the level's
  sensor reports at the UI rate.
- The emulator froze and lost its camera twice this round after many camera opens (docs/EMULATOR.md);
  one run's lost settings were a test script's fault (it broke the settings file), not the app's.

## Fix round after review cycle 13 (2026-12-23, version 0.3.1)

Same emulator, back camera, portrait, debug builds. The emulator froze twice this round (its
known freeze after many camera opens) and was cold-booted; after a cold boot it stays busy for a
long time (load about 2), so plain cold-start runs were noisy (launch medians 610-751 ms). The
fair comparison is **0.3.0 against 0.3.1 side by side** (`build/r14_ab.py`; 0.3.0 built from the
last commit in a temporary worktree), installed in turn, an uncounted start after each install,
then three cold starts, two rounds:

| | 0.3.0 | 0.3.1 |
|---|---|---|
| Launch, round 1 | 523, 516, 484 ms | 729, 527, 530 ms |
| Launch, round 2 | 1194, 775, 787 ms | 621, 547, 540 ms |
| Camera ready, round 1 | 560, 518, 473 ms | 722, 551, 561 ms |
| Camera ready, round 2 | 1219, 788, 886 ms | 603, 580, 556 ms |

Within a round the builds trade places by more than any difference between them: no change
beyond the emulator's drift. Nothing new runs at start: the lens to open is the same few
comparisons (#251, #254), and the accessibility descriptions are a few short strings set when a
readout changes.

**Record start** (codec HEVC, recorded as H.264 here, proxy on, sound off), press to first
recorded frame: 68, 55, 37, 51 ms (median 55); a second set 33, 54, 77, 78 ms. As before.

- **Storage (#252, #256):** the time-left readout and the press check add one subtraction and
  one atomic read per tick or press.
- **TalkBack (#250, #253):** nodes are built only when an accessibility service asks; the tiles'
  and rows' descriptions are set only when they change.

## Fix round after review cycle 12 (2026-12-23, version 0.3.0)

Same emulator, back camera, portrait, debug build (`build/r10_perf.py`), measured three times
after a restart:

| | HEVC 10-bit saved | H.264 saved |
|---|---|---|
| Launch, right after boot | 1170, 995, 1077, 560 ms | 1028, 1217, 548, 549 ms |
| Launch, a minute later (load 1.8) | 720, 534, 529, 533 ms (median 534) | 607, 570, 492, 701 ms (median 607) |
| Launch, quiet (load 0.9) | 540, 504, 508, 544 ms (median 540) | 523, 509, 544, 493 ms (median 523) |
| Camera ready, quiet | 534, 499, 485, 548 ms (median 534) | 533, 540, 542, 506 ms (median 540) |

The first set ran while the freshly booted emulator was still busy (its last starts were back at
550 ms); the quiet set is within the emulator's usual spread of last round's 491 / 480 ms and
511 / 485 ms. Nothing new runs at start beyond the main-lens choice (#240, a few comparisons) and
each drawn bar's accessibility helper, which does nothing unless an accessibility service is on.

**Record start** (codec HEVC, recorded as H.264 here, proxy on, sound off), press to first
recorded frame, quiet: 60, 85, 58, 39 ms (median 60); before that 37, 88, 69, 53 ms. The same
as before (41-70 ms medians): where the press falls between the emulator camera's frames.

- **Storage guard (#241)** adds the sizes of the take's proxy pieces (one or two files) to its
  check, once per tick.
- **TalkBack (#242):** the bars build their accessibility nodes only when a service asks for them;
  with TalkBack off nothing changes.
- **ProxyFlag (#246):** one uncontended lock per prepare and per press.

## Fix round after review cycle 11 (2026-12-23)

Same emulator, back camera, portrait, debug build (`build/r10_perf.py`).

| | HEVC 10-bit saved | H.264 saved |
|---|---|---|
| Launch (`am start -W`) | 477, 536, 462, 491 ms (median 491) | 470, 480, 479, 485 ms (median 480) |
| Camera ready | 511, 563, 460, 507 ms (median 511) | 485, 474, 470, 510 ms (median 485) |

The same as last round (494 / 499 and 521 / 517 ms). Every start logged the encoder list
built on 'rm-codecs' and none rebuilt the screen.

**Record start** (codec HEVC, recorded as H.264 here, proxy on, sound off), press to first
recorded frame: 80, 69, 24, 70 ms (median 70), press to start 7-18 ms. Last rounds' medians
were 41 and 69 ms: the spread is where the press falls between the emulator camera's frames
(about 16 fps).

Nothing this round runs on a frame or start path: a test waiting for the pipeline (#235) only
changes when a test starts, the proxy flag (#236) is one comparison per prepare, the onboarding
relayout (#237) runs once per turn, and the proxy delete (#239) is one query per deleted clip on
Media's own thread.

## Fix round after review cycle 10 (2026-12-23)

Same emulator (restarted before these runs), back camera, portrait, debug build.

**Cold start** (`build/r10_perf.py`): 4 cold starts each, alternating, codec setting HEVC 10-bit
and H.264.

| | HEVC 10-bit saved | H.264 saved |
|---|---|---|
| Launch (`am start -W`) | 542, 494, 482, 484 ms (median 494) | 499, 537, 481, 477 ms (median 499) |
| Camera ready | 527, 491, 497, 521 ms (median 521) | 490, 517, 520, 463 ms (median 517) |

The same as last round (median 552 / 545 and 564 / 552 ms then, a busier emulator). The
encoder list now logs where it is built: 'rm-codecs' at every start, in about 100 ms, before
camera-ready, so no start waited for the codec decision (#226). With #217 reverted the same log
says 'main' (#228, `build/r11_revert228.py`).

**Record start** (codec HEVC, which this emulator records as H.264, "Log in clip" with a LUT,
proxy on, sound off), press to first recorded frame: 41, 51, 39, 27 ms (median 41), press to
start 10-18 ms. Last round's median was 69 ms; the difference is where the press falls between
the emulator camera's frames (about 16 fps).

**The codec wait (#226)** costs nothing when the encoder list is ready by camera-ready, as above.
Where it isn't (the `encoder_delay_ms` hook), the take is prepared about 130 ms after the list
arrives, and a press before that is refused with "The camera is still starting".

**Face boxes (#225)** reuse their arrays: nothing is allocated per frame (#65).

## Fix round after review cycle 9 (2026-12-23)

Same emulator, back camera, portrait, debug build.

**Cold start with a 10-bit codec saved (#217)** (`build/r10_perf.py`): 4 cold starts each,
alternating, with the codec setting HEVC 10-bit and H.264 (the bit depth found for HEVC 10-bit
saved, as after any first run).

| | HEVC 10-bit saved | H.264 saved |
|---|---|---|
| Launch (`am start -W`) | 515, 582, 499, 552 ms (median 552) | 545, 485, 524, 933 ms (median 545) |
| Camera ready | 574, 564, 490, 559 ms (median 564) | 552, 521, 528, 887 ms (median 552) |

No difference beyond the emulator's noise (the 933 / 887 ms start was a one-off). Every start
logged "codec list built on thread 'rm-codecs'" (never 'main'), and none rebuilt the screen.

**Record start** (`build/r10_rec.py 5`; codec HEVC, which this emulator records as H.264, "Log in
clip" with RM Mono, proxy on with the look, sound off), press to first recorded frame: 55, 37,
69, 70, 86 ms (median 69), press to start 9-22 ms. As before (57-60 ms last round): the spread is
where the press falls between the emulator camera's frames (about 16 fps). The proxy-look checks
at the press (#214, #215) are a few comparisons on the UI thread.

**Two engine crashes fixed (#223, #224)** cost nothing measurable: one is a catch in
`onDestroy`, the other makes a cancelled preview analysis wait for its worker threads (a few
milliseconds at most, on the analysis thread, never the UI thread).

## Look in proxy (#212, 2026-12-23)

Same emulator, back camera, debug build, sound off; codec HEVC, "Log in clip" with RM Mono, the
proxy on, "Look in proxy" on and off alternating (`build/r9_perf.py`, `build/r9_start.py`).

| | Look in proxy on | Look in proxy off |
|---|---|---|
| GL frame time, 22 s takes (300-frame average) | 7.40, 7.54 ms | 7.39, 6.74 ms |
| Draws a frame | 2.8 | 2.8 |
| Frames in a 22 s take | 351, 351 | 352, 352 |
| Record start, press to first recorded frame, 5 takes each | 57, 45, 84, 38, 59 ms (median 57) | 44, 78, 60, 63, 60 ms (median 60) |

No change: the proxy draws with the LUT program instead of the plain colour one, at the same
cost (each target's first draw logs 0.1 ms on the emulator). The two 22 s takes with the
switch on first showed a later first frame (98 and 90 ms against 39 and 38 ms); five short takes
each showed it was where the press fell between the emulator camera's frames (about 16 fps, one
frame every 62 ms), not the proxy.

## Fix round after review cycle 8 (2026-12-23)

Same emulator, back camera, portrait.

**Release builds, round 7 against round 8** (`build/r8_ab.py`), installed in turn, 2 rounds of 4
cold starts per build after an uncounted first start, measured twice. The first run found the new
codec check reading the encoder list on the UI thread at the first prepare; that is now done only
for 10-bit and HLG codecs, and the second run is after that change.

| | Round 7 release | Round 8 release |
|---|---|---|
| Launch, first run | 346, 353, 355, 380; 285, 287, 299, 284 ms (median 323) | 321, 336, 335, 335; 316, 380, 336, 369 ms (median 336) |
| Camera ready, first run | 431, 482, 390, 473; 377, 341, 326, 364 ms (median 384) | 450, 432, 387, 427; 400, 455, 445, 438 ms (median 435) |
| Launch, second run | 425, 397, 416, 338; 294, 330, 341, 265 ms (median 340) | 421, 432, 428, 402; 280, 255, 274, 322 ms (median 362) |
| Camera ready, second run | 548, 512, 526, 439; 394, 398, 411, 352 ms (median 425) | 516, 612, 539, 487; 350, 340, 330, 429 ms (median 458) |

The emulator drifted about 100 ms between the two sets of each run, for both builds alike, and
within a set the builds trade places (round 8 slower in the first set, faster in the second). That
is no difference beyond the drift.

**Record start, debug build, sound off** (in-app, press to first recorded frame): No LUT 72, 72,
88, 66 ms (median 72); Look in clip 41, 50 ms. The emulator quit after about 30 camera starts this
session, which cut the look runs short.

- **No extra rebuild at start (#204).** The bit depth found for a 10-bit codec is saved, so a phone
  that records it as H.264 starts on 8-bit surfaces at once; checked with two cold starts (HLG
  saved, front lens): no rebuild, launch 479 and 506 ms (debug).
- **Self-test.** `move` now waits until each lens is really open (a tap while a camera opens or
  closes waits, #211), so the self-test takes about 20 s longer.

## Fix round after review cycle 7 (2026-12-23)

Same emulator (restarted several times this round, see docs/EMULATOR.md), back camera, portrait.

**Release builds, round 6 against round 7** (`build/r7_ab.py`), installed in turn, 4 cold starts
per turn after an uncounted first start. The emulator froze during the third round (its known
freeze after many quick camera opens), so round 6 has 11 starts and round 7 has 8:

| | Round 6 release | Round 7 release |
|---|---|---|
| Cold start, launch (`TotalTime`) | 302, 453, 407, 339; 310, 477, 337, 349; 275, 777, 446 ms (median 349) | 360, 412, 379, 322; 343, 325, 297, 807 ms (median 352) |
| Camera ready, same runs | 404, 570, 554, 385; 395, 609, 464, 487; 350, 1003, 513 ms (median 487) | 513, 456, 508, 372; 457, 403, 365, 926 ms (median 457) |

**Record start, debug build, sound off** (in-app, press to first recorded frame): No LUT 45, 37,
61, 66 ms (median 53); Look in clip 50, 71, 75, 71 ms (median 71).

No change in start-up shows above the spread; this session's emulator ran slower than last
round's (release launch about 350 ms against 260), for both builds alike.

- **Stills (#198).** The copy's memory is allocated on the still thread and the GL thread copies
  in 2 MB slices: a 960x1280 still took 3 slices, the longest about 20 ms. That one includes
  mapping the buffer, which on the emulator copies the pixels from the host GPU. A 4K still
  during a 4K take (17 slices) needs a real phone to measure.
- **JPEG XL during a take (#202).** Grabbed at no more than 4.2 MP (2732x1536 for 4K), estimated
  to fit libjxl's 192 MB recording budget; whether a full-size 4K JPEG XL would really have been
  refused can only be measured on a 4K phone.

## Fix round after review cycle 6 (2026-12-23)

Same emulator, back camera, portrait.

**Release builds, last round's against this round's** (`build/r6_ab.py`): installed in turn
on one emulator session, 3 rounds of 4 cold starts each, the first start after each install not
counted.

| | Round 5 release | Round 6 release |
|---|---|---|
| Cold start, launch (`TotalTime`) | 253, 275, 335, 279; 253, 263, 250, 254; 292, 260, 268, 240 ms (median 262) | 269, 247, 256, 274; 253, 276, 261, 240; 246, 275, 257, 255 ms (median 257) |
| Camera ready, same runs | 314, 344, 422, 390; 310, 340, 292, 345; 354, 335, 319, 335 ms (median 338) | 382, 357, 310, 357; 305, 336, 348, 309; 305, 333, 336, 347 ms (median 336) |

**Debug builds, codec H.264 against HLG** (#194, `build/r6_perf.py`), No LUT, alternating
sets of 4. This session's debug starts ran slower and more spread than last round's (the A/B
above shows no change between the builds):

| | H.264 | HLG codec |
|---|---|---|
| Cold start, launch | 646, 609, 583, 533; 536, 630, 626, 690 ms (median 618) | 508, 561, 534, 520; 816, 777, 765, 602 ms (median 582) |
| Camera ready | 662, 672, 578, 558; 538, 662, 645, 717 ms (median 654) | 531, 562, 573, 533; 839, 797, 829, 598 ms (median 586) |
| Record start, press to first recorded frame (sound off) | No LUT: 68, 86, 39, 70 ms (median 69) | Look in clip: 26, 66, 51, 69 ms (median 59) |

- **No lens capability list at start with HLG (#194).** The HLG and face-detection checks read
  one characteristics key each.
- **Warm-up (#189).** It now compiles 10 programs (with and without the LUT), one per GL task:
  84-96 ms in all, spread between frames, before the camera is ready. A LUT arriving during a
  'Log in clip' take was uploaded in 0 ms on the GL thread (packed on the loader thread).
- **Stills (#191).** The copy-out waits for a GPU fence without blocking: 'copied out in 14 ms
  on the GL thread, 20 ms after the read' for a 960x1280 still.

## Fix round after review cycle 5 (2026-12-23)

Same emulator, debug builds, back camera, portrait. Cold start: `am force-stop`, then
`am start -W`, 8 runs per mode in two alternating sets of 4 (No LUT, look, No LUT, look), the
colour mode set by a short record test before each set. Camera ready is from the app's log. Record
start is in-app, with sound off (`build/r5_perf.py`).

| | No LUT | Look in clip (RM Log to Rec.709) |
|---|---|---|
| Cold start, launch (`TotalTime`) | 502, 487, 512, 515; 507, 495, 505, 499 ms (median 503) | 511, 527, 527, 488; 502, 488, 507, 491 ms (median 505) |
| Camera ready, same runs | 521, 518, 509, 549; 529, 494, 489, 475 ms (median 514) | 554, 562, 523, 552; 487, 488, 522, 468 ms (median 523) |
| Record start, press to first recorded frame | 66, 54, 69, 80 ms (median 68) | 71, 83, 43, 16 ms (median 57) |

- **Cold start with a LUT mode (#181).** The lens's capability list is no longer read, or waited
  for, in onCreate. A look mode now starts like No LUT, within the emulator's spread; the
  difference in camera ready is 9 ms.
- **Shader warm-up (#160).** It runs once when the GL pipeline starts (38-41 ms on the GL thread,
  before the camera is ready), never with a LUT upload or during a take.
- **Stills during a take (#178).** On OpenGL ES 3 the read-back goes through a pixel buffer object
  and the shader flips the picture. In a 10 s take at 24 fps, no stills gave 159 frames and three
  JPEG stills gave 159 frames (the emulator camera delivers about 16 fps). Each grab was 16-21 ms.
  At the full 1280x960 stream (self-test): JPEG 21 ms, JPEG XL 55 ms, WebP 80 ms, AVIF 190 ms,
  HEIC 290 ms, PNG 318 ms.
- **.cube files (#167).** They are read line by line: an endless line costs at most a few KB, a
  65-point table about 3 MB.
- **32-bit ARM (#171) and licences (#172).** The APK now also carries librmjxl.so for armeabi-v7a
  (1,987,844 bytes) and six licence texts (53 KB). Release APK 7,580,154 bytes (was 5,544,413);
  debug 11,156,886.

## LUTs, formats and capabilities (2026-12-23)

Same emulator, debug builds, back camera, portrait, sound off for record start.

| | Without the features | With them |
|---|---|---|
| Cold start, launch (`TotalTime`), alternating sets | 502, 480, 637, 497, 494; 744, 678, 606, 559, 523; 620, 504 ms | 523, 523, 587, 634; 505, 614, 616, 523 ms |
| Camera ready, same runs | 503, 498, 671, 560, 532; 846, 720, 717, 596, 519; 665, 481 ms | 546, 547, 622, 758; 530, 597, 583, 605 ms |
| Record start, finger-down to first frame, No LUT | 59 ms median (110, 47, 59, 89, 49) | |
| Record start, Look in clip (RM Log to Rec.709) | | 51 ms median (42, 68, 50, 51, 73) |
| GPU work per camera frame (debug log, 300-frame average) | 3.75 ms, No LUT (1.5 draws a frame while recording) | 5.55 ms Look in clip, 5.87 ms Log in clip (one more draw: the LUT preview) |

- **First build was slower.** The first build with the features read every lens's full capability
  list in onCreate (each read builds the stream map again). Launch rose to a median of about 635 ms
  against 497 ms in the same session. The list is now read on a low-priority thread after start,
  and only for a LUT mode or a panel that needs it, so the start is back in the range of the build
  without the features.
- **No cost when off.** With No LUT nothing changes per frame: no curve, no extra draw, no analysis
  filter.
- **LUT changes.** A built-in table is generated in 30-600 ms on a background thread and a .cube
  file is read there too. Packing the texels happens there as well, so the GL thread only uploads
  (1-3 ms for 33 points, about 22 ms for 65).
- **Stills.** Taken from the pipeline (grab 10-45 ms on the GL thread, between frames); encoding
  happens on Reelmark's still thread. At 960x1280: JPEG 18 ms, WebP 240 ms, PNG 336 ms, JPEG XL
  364 ms, HEIC 561 ms (512x512 tiles on the emulator's software HEVC encoder), AVIF 566 ms. At
  640x480 (self-test): JPEG 4 ms, WebP 32 ms, JPEG XL 44 ms, AVIF 150 ms, PNG 133 ms, HEIC 256 ms.
- **APK size.** Release 397,838 bytes before, 5,544,413 after. libjxl for arm64 (2.3 MB) and
  x86_64 (2.7 MB) is almost all of it, built for size (-Os, thin LTO, identical-code folding);
  -O2 gave 7.2 MB. Debug 3,531,778 before, 10,893,621 after (unstripped native libraries).
- **Emulator freezes.** The emulator froze a fourth time during these runs (0 % CPU after many
  quick camera starts); it was restarted with the launcher.

## Java to Kotlin (2026-12-22, before review cycle 5)

Reelmark's own code moved from Java to Kotlin; Open Camera's engine stays Java. To compare on
equal terms, the last Java version (the retired sources, built without the Kotlin plugin) and the
Kotlin version were installed in turn on the same emulator session and measured alternately
(debug builds, back camera, portrait; `am force-stop`, then `am start -W`; "camera ready" from the
app's log; record start with sound off, `tools/startlag.py`).

| | Java | Kotlin |
|---|---|---|
| Cold start, launch (`TotalTime`), 10 runs each in two alternating sets | 377, 454, 378, 407, 373, 669, 657, 738, 588, 589 ms (median 521) | 567, 657, 528, 455, 491, 482, 520, 499, 504, 1296 ms (median 512) |
| Camera ready, same runs | 400, 523, 396, 480, 360, 786, 612, 725, 758, 579 ms (median 551) | 598, 668, 543, 505, 517, 484, 539, 512, 551, 1318 ms (median 541) |
| Record start from outside, finger-down to first picture frame, sound off | 62, 62, 71, 50, 77 ms (median 62) | 104, 47, 72, 62, 56, 113, 54, 66, 42, 74 ms (median 64) |
| In-app first frame, same runs | 55, 56, 52, 38, 64 ms (median 55) | 93, 46, 63, 45, 42, 74, 44, 54, 39, 53 ms (median 50) |
| Debug APK | 3,160,920 bytes | 3,531,778 bytes |
| Release APK (R8) | 345,852 bytes | 397,838 bytes (+52 KB: the parts of the Kotlin standard library Reelmark uses) |

No difference in speed shows above the emulator's own spread (each set drifted by 100-250 ms
between sessions, both versions alike). Measured earlier the same day on the long-running
emulator, the Java version gave launch 426, 451, 437, 452, 443, 397 ms (median about 440), camera
ready 495, 523, 528, 516, 512, 467 ms (about 514), record start 55, 40, 67, 47, 60 ms (median 55;
in-app 49, 29, 54, 38, 48). The debug APK size noted then (3,392,074 bytes) was taken after the
Kotlin plugin had been added, which bundles the whole standard library into a debug build; the
Java-only debug APK is the 3,160,920 bytes above.

Nothing new runs at start: no coroutines, no reflection, no extra threads; the GL work stays on
`rm-gl` and the recorder on `rm-rec`, as before. During these measurements the emulator froze
three times (the host's virtual-scene camera, at 0 % CPU, its log ending in `createView`), each
time after many quick camera open/close cycles and once with the Java build installed; it was
restarted with `reelmark-launcher.jar` and the runs were repeated.

## Recording start: press to first frame

Two measurements:

- **Inside the app** (log tag `Reelmark`): "first recorded frame N ms after press", from the press
  to the first frame drawn into the clip's encoder.
- **From outside, the same for any app** (`tools/startlag.py`): finger-down injected with a log
  marker, until Android's MP4 writer logs the clip's first sample ("Earliest track starting
  time"). This is the figure to compare apps with, **with sound off in both apps**: the writer
  logs whichever track starts first, and with sound on that is usually the sound (#109).

### Correction (review cycle 3, 2026-12-22): measured on the picture, sound off in both apps

All "from outside" figures further down were taken with sound on, so they time the first
*sound* sample, not the first frame: that is why Reelmark's outside figure (62 ms) came out below
its own in-app first-frame figure (~108 ms), which can't be if both were the picture. Measured
again with sound off in both apps (Reelmark: Input "No sound"; the original: Audio Source
"None"), back camera, portrait:

| | Runs (finger-down to first picture frame) | Median |
|---|---|---|
| Reelmark, from outside | 65, 47, 70, 47, 118 ms | 65 ms |
| Reelmark, in-app first frame in the same runs | 57, 38, 66, 38, 105 ms | 57 ms |
| The original app, from outside | 429, 588, 258 ms | 429 ms |

In every Reelmark run the outside figure is at least the in-app one, as it must be when both time
the picture. The comparison stands: Reelmark's first frame arrives about 0.06-0.07 s after the
finger goes down, the original's about 0.43 s. (`startlag.py` now warns when the clip has a sound
track and prints Reelmark's in-app figure beside each run.)

| | Before (engine recorder, session rebuilt at each press) | After (recorder prepared in advance, pipeline always attached) |
|---|---|---|
| Inside the app, 3 runs | 568, 408, 441 ms | 89, 112, 59 ms (portrait); 58-103 ms in landscape, front and back |
| From outside, first sample (sound on: the sound, see the correction above), 3 runs | (not measured before the change) | 148, 138, 132 ms (median 138) |
| The original app, from outside, first sample (sound on) | 432, 328, 292 ms (median 328) | |

"Before" was measured on 2026-12-22 with the first design, in which Open Camera's engine built a
MediaRecorder and rebuilt the camera session when record was pressed (the first preview frame
after the rebuild is when the clip's first frame arrives). "After": the next clip's MediaRecorder,
file and encoder surface are prepared as soon as the camera is set up (and again right after each
clip), and the camera always also feeds Reelmark's recording pipeline, so a press only starts a
ready recorder.

### After review cycle 1's fixes (2026-12-22)

| | Runs | Median |
|---|---|---|
| Inside the app, press to first recorded frame (`tools/rectest.py`) | 133, 86, 66, 70, 98, 94 ms | ~90 ms |
| From outside, finger-down to first sample, sound on (`tools/startlag.py`) | 115, 154, 134 ms | 134 ms |
| Next press after a 27 s clip with proxy | started 75 ms after the press (the proxy copy ran on its own thread) | |

### After review cycle 2's fixes (2026-12-22)

The meter no longer joins its thread at the press (#84), the repeating request is a video-record
request (#83), and a take now rolls over into new files (#82).

| | Runs | Median |
|---|---|---|
| From outside, finger-down to first sample, sound on (`tools/startlag.py`) | 56, 90, 62 ms | 62 ms |
| From outside, finger-up to first sample, sound on | 26, 59, 36 ms | 36 ms |
| Inside the app, press to first recorded frame (`tools/rectest.py`, this round's runs) | 85, 100, 90, 109, 116, 102, 157, 131, 135, 110 ms | ~108 ms |
| Self-test 'act' step | recording started 68 ms, first frame 131 ms after the press | |
| Roll-over at a part boundary (300 KB test parts) | 6 parts, 9792 ms of video against 9940 ms on the timecode | the next part is opened before the limit |

## After review cycle 4's fixes (2026-12-22)

Record start from outside, sound off, back camera, portrait (`tools/startlag.py`, 8 runs):
93, 136, 132, 166, 85, 48, 81, 44 ms from finger-down to the first picture frame (median about
89 ms; in-app first frame in the same runs 40-90 ms). The spread is the emulator's: the same build
gave 44-85 ms in its quieter runs, as in cycle 3 (65 ms median). Cold start, five runs: launch 797,
440, 547, 521, 674 ms (median 547), camera ready 956, 547, 588, 587 ms. The codec for a clip is now
decided on the recorder thread when the clip is prepared (#136), which adds nothing at the press.

## Start-up

After review cycle 3's fixes (2026-12-22: clip notes parsed after camera-ready instead of in
onCreate, the codec list never built on the UI thread, the stream chosen by the clip's size),
seven cold starts: launch 453, 719, 626, 714, 505, 471, 447 ms (median 505), camera ready 559,
786, 763, 579, 554, 538 ms (one run not logged; median about 569). The fastest runs match the
cycle 2 figures below; the slower ones came in one burst while the emulator was busy. No camera
reopen happens at start (checked in the log), and the codec list is built on `rm-codecs` in
about 80 ms.

After review cycle 2's fixes (2026-12-22), seven cold starts (`am force-stop`, `am start -W`):

| Run | Launch | Camera ready |
|---|---|---|
| 1 | 502 ms | 572 ms |
| 2 | 431 ms | 525 ms |
| 3 | 405 ms | 497 ms |
| 4 | 456 ms | 432 ms |
| 5 | 414 ms | 461 ms |
| 6 | 601 ms | 741 ms |
| 7 | 636 ms | 744 ms |

Median 456 ms / 525 ms. A first build of this round measured 552 / 587 ms (7 runs): it asked the
location service for updates in onResume and read the encoder list at normal priority. Now the
location request waits one second after the screen shows and the encoder list is read on a
low-priority thread, which brought the start back to the range of the cycle 1 figures below (the
emulator's own spread between sessions is about ±60 ms).

After review cycle 1's fixes (2026-12-22; the meter now opens the microphone off the UI thread,
the codec check is cached), five cold starts after the phone had settled:

| Run | Launch | Camera ready |
|---|---|---|
| 1 | 408 ms | 445 ms |
| 2 | 401 ms | 454 ms |
| 3 | 461 ms | 498 ms |
| 4 | 446 ms | 500 ms |
| 5 | 404 ms | 431 ms |

Median 408 ms / 454 ms. (Five runs straight after the recording tests were slower and noisier:
479-732 ms launch, 522-842 ms camera ready, while the emulator was still busy.)

Earlier measurements (before review cycle 1):

Cold start = app process killed first (`am force-stop`), then `am start -W` (`TotalTime`, time to
the first drawn frame). "Camera ready" = the app's own log line when the engine reports the camera
set up (live picture).

| Run | Launch | Camera ready |
|---|---|---|
| 1 | 437 ms | 536 ms |
| 2 | 427 ms | 491 ms |
| 3 | 755 ms | 829 ms |
| 4 | 572 ms | 621 ms |
| 5 | 496 ms | 518 ms |

Median 496 ms / 536 ms (first design: 426 / 473 ms; the original: 769-984 ms launch). The
recording pipeline is set up in the background so it doesn't delay the first frame; if the camera
session is ever built before the pipeline exists, the camera is opened once more (not needed in
these runs). The first launch after installing is slower (~1.4 s) while Android prepares the code.

## Smoothness

`dumpsys gfxinfo` while dragging the shutter ruler back and forth twelve times at 4K (335 frames,
first design): 2.1 % janky frames; frame time median 17 ms, 90th percentile 18 ms, 99th 20 ms.
Idle, the recording pipeline only updates its texture per camera frame; it draws only while
recording.

## Proxies

With proxies on, the proxy (half size, H.264) is recorded alongside the clip and gets the clip's
sound copied in when recording stops: 151 ms for a 2.5 s clip.

## How to measure

```
python tools/emu.py stop app.reelmark.camera
python tools/emu.py start app.reelmark.camera/.CineActivity        # TotalTime
adb logcat -d | grep " Reelmark"                                     # camera ready / first recorded frame
python tools/rectest.py nosound 0 shots --es audio_src none        # sound off first (stays saved), so the picture is timed (#109)
python tools/startlag.py reelmark 1080 1755 3                        # from outside (record button, portrait 4K); turn sound off in any other app the same way
python tools/rectest.py snd 0 shots --es audio_src camcorder        # sound back on afterwards
python tools/rectest.py name [lens]                                  # record ~2.5 s, fetch a still and timings
ls -l build/outputs/apk/*/*.apk                                      # APK sizes
adb shell dumpsys gfxinfo app.reelmark.camera reset                  # then interact, then:
adb shell dumpsys gfxinfo app.reelmark.camera
```
