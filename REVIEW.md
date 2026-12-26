# Reelmark code review

How Reelmark's code is reviewed, and how far each part has got. The findings themselves are in
`ISSUES(N).md` (open, fixed in part, or fixed and not yet verified) and [FIXED.md](FIXED.md)
(fixed and verified). Keep this file short: write-ups go in the issue list, never here.

## A cycle

1. **Review.** Each part below is read in full by its own medium-depth review (a subagent),
   in parallel. Reviews only read; they change no file. Each review skips findings already in
   the two lists, and says for each item marked Fixed in its part whether the fix is really in
   the code.
2. **List.** Every new finding gets the next number (numbers are never reused), a row in the
   issue list's work list, and a section at the end in this form:

   ```
   ### - [ ] N. What goes wrong, in a few words (Priority)

   - **Status:** Open
   - **Found:** YYYY-MM-DD, review cycle C

   `file:line`: what happens and when, with a concrete case.

   **Fix:** what to change. **Test:** the test or emulator step that proves it.
   ```

   The issue list is renamed whenever its count changes; README and FIXED.md links follow.
3. **Fix.** The builder (a Craft Anything follow-up job) fixes the list, High first. It ticks the
   box, marks the item **Fixed** (date) with a **To verify** line naming the test, and does not
   move it to FIXED.md itself.
4. **Verify.** The next cycle's reviews check each Fixed item: the fix is in the code and its
   test or emulator step proves it. Verified items move to FIXED.md with how they were verified;
   a fix that left part of the problem stays as "Fixed in part, see #N" with a new finding N.

Priority: **High** a crash, data loss or a lost recording in normal use; **Medium** wrong results,
freezes or a likely failure; **Low** rare cases, small costs, hardening.

## What is reviewed

Reelmark's own code (Kotlin since 2026-12-22: `src/main/kotlin/app/reelmark/camera/`, tests in
`src/test/kotlin/`), every change it makes to Open
Camera's engine (compared with the pristine `reference/opencamera/`), the launcher, `tools/`,
the build files and the manifest. Open Camera's untouched code is not reviewed, except to check
what Reelmark relies on.

## The parts

| # | Part | Files | Cycle 1 (2026-12-22) | Cycle 2 (2026-12-22) | Cycle 3 (2026-12-22) | Cycle 4 (2026-12-22) | Cycle 5 (2026-12-23) | Cycle 6 (2026-12-23) | Cycle 7 (2026-12-23) | Cycle 8 (2026-12-23) | Cycle 9 (2026-12-23) | Cycle 10 (2026-12-23) | Cycle 11 (2026-12-23) | Cycle 12 (2026-12-23) | Cycle 13 (2026-12-23) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | Main screen | `CineActivity.kt` (with `RecState.kt`, `FrameWatch.kt`, `OrientationMath.kt`, `LensLimits.kt`) | Read in full: #27, #31-#34, #57-#59 | Read in full (plus FrameWatch): #76-#78, #85-#88 | Read in full (plus FrameWatch, OrientationMath, LensLimits): #106, #114-#116 | Read in full: #135-#137 | Read in full (Kotlin, compared with the retired Java): #160-#162, #170, #179-#181 | Read in full: #184, #189, #193, #194 | Read in full: #197 | Read in full: #207, #208, #210 | Read in full (plus LensTaps): #213, #216, #217, #222 | Read in full (plus TakeProxy): #226, #227 | Read in full: #235 | Read in full (plus TestGate): #243 | Read in full (plus ProxyFlag, default lens): #251, #252 |
| 2 | App logic | `CineAppInterface.kt`, `ControlPanel.kt`, `LensCatalog.kt`, `MediaScreen.kt`, `Microphones.kt`, `OnboardingScreen.kt`, `Prefs.kt`, `Presets.kt`, `ClipNotes.kt`, `SelfTest.kt`, `SettingsScreen.kt`, `SlateScreen.kt`, `Theme.kt`, `AudioMeter.kt`; since 2026-12-23 `LensCaps.kt`, `ColourController.kt`, `Stills.kt`, `colour/*.kt` (RM Log, LUTs, .cube reader, looks, plan) | Read in full: #29, #30, #39-#46, #50-#56 | Read in full (plus ClipNotes, Presets, unit tests): #79, #80, #84, #89-#94 | Read in full (plus ClipNotes, Presets, tests): #120-#127 | Read in full (plus tests): #132, #138-#144 | Read in full (plus colour tests): #160, #161, #167, #168, #173-#175 | Read in full (plus colour tests): #186, #195, #196 | Read in full: #200 | Read in full: #204, #205 | Read in full (plus the #212 diff): #215 | Read in full: #230 | Read in full, with fresh reads of Media, Slate, notes, audio meter and onboarding: #237-#239 | Read in full: #244 | Read in full: #250, #253-#255 |
| 3 | Recording and on-screen controls | `rec/ClipRecorder.kt`, `rec/FramePipeline.kt`, `ui/*.kt` (`Hud`, `Icons`, `OverlayDrawer`, `PreviewHost`, `RulerView`); since 2026-12-23 `rec/ColourShader.kt`, `rec/Formats.kt`, `rec/StillWriter.kt`, `src/main/cpp/` (JNI to libjxl) | Read in full: #28, #35-#38, #60-#65 | Read in full (plus ClipRecorderTest): #75, #81, #82, #95-#98 | Read in full: #107, #108, #110, #111, #128-#131 | Read in full: #134, #147-#149 | Read in full (plus cpp/ JNI): #160, #164, #169, #176-#178, #180 | Read in full: #187-#192 | Read in full: #198, #199 | Read in full: #204, #206 | Read in full except ui/ (unchanged since 0.1.0, owed next cycle): #214, #215 | Read in full, ui/ included: #225, #226, #229 | Read in full (FaceBoxes mapping checked): #236 | Read in full, Hud and Icons included: #241, #242, #245, #246 | Read in full (ItemNodes, ProxyFlag): #256, #257 |
| 4 | Engine changes and tooling | "Reelmark" changes in `Camera2Settings.java`, `CameraController2.java`, `Preview.java`, `TakePhoto.java` (the engine stays Java); `launcher/` (Java), `tools/` (incl. `vendor_libjxl.py`), Gradle files, manifest; the 2026-12-23 engine hooks (`custom_tonemap_curve`, `extra_request_keys`, `dynamic_range_profile`, `reapplyReelmarkSettings`, `preview_bitmap_filter`); `third_party/libjxl/` is vendored as is (not reviewed) | Read in full: #47-#49, #66-#74 | Diffed in full against upstream: #83, #99-#105 | Diffed in full; tools run: #109, #112, #113, #117-#119 | Diffed in full; tools run: #133, #145, #146 | Diffed in full; APK, R8 seeds and tools checked: #162, #163, #165, #166, #171, #172, #182, #183 | Diffed in full; APK licence files and ABIs checked: #184, #185 | Diffed in full; APK (ABIs, 16 KB alignment, licences) checked: #201-#203 | Diffed in full; lint and APK checked: #208, #209 | Diffed in full; CI workflows, signing, phone-test.sh and its doc read: #218-#221 | Diffed; phone-test.sh run against a fake adb: #228, #231, #232 | Diffed; release APK and CI checked; phone-test.sh run against a fake adb: #233, #234 | Diffed; docs checked against the code; phone-test.sh on a fake adb: #240, #247 | No engine change; release APK (R8 keeps the accessibility classes) and phone-test.sh on a real-order fake adb: #248, #249 |

Cycle 1 verified #15 and #21 (moved to FIXED.md). The other Fixed items were found present in
the code but still need their emulator step; notes are on their rows.

Cycle 2 verified 46 fixes (moved to FIXED.md), found 10 fixed only in part (each with a new finding), and left 13 Fixed items unverified because their emulator step was never run or recorded. Before a later cycle, run and record those steps.

Cycle 3 verified 42 fixes (90 in FIXED.md in all), found #82, #83 and #87 fixed only in part, and added #106-#131 (7 Medium, 19 Low; no High). 8 Fixed items still lack their check (3 needs a real phone).

Cycle 4 verified 31 fixes (121 in FIXED.md in all), found #128 fixed only in part, and added #132-#149 (3 Medium, 15 Low; no High). #3, #25, #99 and the 4K detail of #113 need a real phone.

Before cycle 5 (2026-12-22) Reelmark's own code and its unit tests moved from Java to Kotlin, the person's request; the engine and the launcher stay Java. File names in the table are the Kotlin ones; earlier cycles' findings name the `.java` files they were found in (their line numbers in ISSUES rows that are still open were moved to the `.kt` files). The cycle 1-4 Java sources are kept, outside the build, in `build/retired-java/` until cycle 5 is done.

Cycle 5 (2026-12-23), the first on the Kotlin code and the LUT, format and capability features, verified 24 fixes (145 in FIXED.md in all), found #150-#153 and #157 fixed only in part, and added #160-#183 (13 Medium, 11 Low; no High). Several findings were reported by two or three reviews and were merged. The Kotlin conversion itself showed no behaviour change. #3, #25, #99, #113, #133, #154 and #155 still need a real phone (4K, HLG, 10-bit, DNG, lens correction).

Cycle 6 (2026-12-23) verified 18 fixes (163 in FIXED.md in all), found #160, #163, #176, #178, #181 and #182 fixed only in part, and added #184-#196 (5 Medium, 8 Low; no High). #184 is a regression from #182's fix: the app's camera settings were cleared on more than lens switches.

Cycle 7 (2026-12-23) verified 17 fixes (180 in FIXED.md in all), found #178 still fixed only in part, and added #197-#203 (1 Medium, 6 Low; no High). What remains open is mostly what only a real phone can show (4K, HLG, 10-bit, DNG, torch and AE lock, lens correction).

Cycle 8 (2026-12-23) verified 4 fixes (184 in FIXED.md in all), found #187 and #199 fixed only in part, and added #204-#210 (1 Medium, 6 Low; no High). Ten Fixed items now wait only on a real phone (4K, HLG, 10-bit, DNG, AE lock and torch, lens correction).

Cycle 9 (2026-12-23), the first on the git repository and the proxy look (#212), verified 5 fixes (189 in FIXED.md in all), found #204, #205 and #212 fixed only in part, and added #213-#222 (5 Medium, 5 Low; no High). Four of them (#218-#221) are in the phone-test script, fixed straight away so the first real-phone run gives usable results.

Cycle 10 (2026-12-23) verified 12 fixes (201 in FIXED.md in all), found #204, #217 and #221 fixed only in part, and added #225-#232 (1 Medium, 7 Low; no High). #225: face boxes were drawn in camera coordinates, never on the faces.

Cycle 11 (2026-12-23) verified 7 fixes (208 in FIXED.md in all), found #227 and #230 fixed only in part, and added #233-#239 (all Low; the first cycle with no Medium or High finding). #233 and #234 (phone-test.sh) were fixed at once.

Cycle 12 (2026-12-23) verified 8 fixes (216 in FIXED.md in all), found #230, #234 and #236 fixed only in part, and added #240-#247 (3 Medium, 5 Low). A fresh read found TalkBack can't reach the drawn controls (#242), a storage-full take loses its proxy (#241), and the phone run used the ultra-wide as its main lens (#240; script side fixed at once, with #247).

Cycle 13 (2026-12-23), the tenth since the move to Kotlin, verified 9 fixes (225 in FIXED.md in all), found #242 and #247 fixed only in part, and added #248-#257 (1 Medium, 9 Low). Most are TalkBack gaps beyond the camera screen (Media, Slate, Settings). #248 and #249 were fixed at once.

Cycle 14 (2026-12-23), the first full read of 0.4.0-0.5.2 (photo mode, direct takes, timelapse, slow motion, pause, rotate, panels), verified 42 fixes (267 in FIXED.md in all; many by real-phone runs 2 and 3), found 9 fixed only in part, and added #329-#353 (3 High, 10 Medium, 12 Low): a RAW burst or bracket crashes (#329), RAW on a lens without RAW saves nothing (#330), and the Photo session can keep a direct take's released encoder surface (#331).

Cycle 15 (2026-12-23) verified 23 fixes, found #338, #340, #345 and #349 fixed only in part, and added #354-#365 (4 Medium, 8 Low; no High). Its tooling review also listed what 1.0 needs (real-phone run 4 on the newest build, release notes, docs brought up to date, 1.0 published as a full release).

Cycle 16 (2026-12-23), on 1.0.0, verified 7 fixes, found #354, #359 and #362 fixed only in part, and added #367-#370 (1 High: a full-size RAW bracket can exhaust the Java heap since #354's copy; 3 Low).

Validation of 1.1.0 (2026-12-24), before cycle 17: three separate checks of the 1.1.0 rows verified #65, #301, #302 and #372, found #297, #298, #299 and #300 fixed only in part, and added #375-#396 (3 High: direct takes record no poses, the lens JSON is wrong for 16:9 streams, the focus-assist and false-colour masks are unrotated in landscape; 9 Medium; 10 Low). Cycle 17 starts once these are fixed and verified.

Validation of 1.1.1 (2026-12-24): three separate checks verified 22 fixes (#375-#387, #389-#394, #396, and #298, #300 completed), found #388, #395, #297 and #299 fixed only in part, and added #397-#409 (4 Medium, 9 Low; no High), including the person's request for an in-app player (#408) and the phone-test fix for Windows (#409, fixed). Cycle 17 waits for the next fix round and its check.

Validation of 1.1.2 (2026-12-24): three separate checks verified 18 fixes (#397-#407, #411, #412, #414 and the parents #297, #299, #388, #395), found the viewer (#408), the meter during a take (#410) and the turning labels (#413) fixed only in part (re-fix rows #415-#418), and filed what they noticed on the way as #419-#428 for cycle 17.

Validation of 1.1.3 (2026-12-24): #415-#418 verified, completing #408, #410 and #413; #429-#431 filed for cycle 17. The list now holds only open rows for cycle 17 (#419-#431 and the older #25, #26, #99, #275, #303) and fixes waiting for the test phone, so cycle 17 starts.

Cycle 17 (2026-12-24), on 1.1.3: four reviews added #432-#444 (7 Medium, 6 Low; no High): the panel moving the upright 16:9 layout, labels swinging with auto-rotate on, turned toasts and battery, the level when sideways and locked upright, the idle meter skipping audio, the VP9 key frame dropped after resume, and a release-workflow queueing gap (#442, fixed by Claude). The fix round takes the whole list: #419-#441, #443, #444 and the older #26, #99, #275.

Validation of 1.1.4 (2026-12-24): three separate checks verified 26 fixes; #420 and #99 hold only in part (re-fix rows #446, #447); #442 completed by Claude for multi-commit pushes; #448-#453 filed for cycle 18.

Validation of 1.1.5 (2026-12-24): #446 and #447 verified, completing #420 and #99 (their phone checks stay open). Cycle 18 starts.

Cycle 18 (2026-12-24), on 1.1.5: four reviews added #454-#460 (2 Medium: the exposure tap judged in the wrong coordinates, the release 403 when workflow files change during a version build (#455, fixed by Claude); 5 Low). The fix round takes the whole list: #445, #448-#454, #456-#460.

Validation of 1.1.6 (2026-12-24): 12 fixes verified; #454 holds only in part (re-fix #461); #462-#464 filed for cycle 19; #455 waits for the next CI release.

Validation of 1.1.7 (2026-12-24): #461 verified, completing #454; #455 verified by CI publishing 1.1.5 and 1.1.6. Cycle 19 starts.

Cycle 19 (2026-12-24), on 1.1.7: four reviews (including older areas: LUT import, DNG, fusion, 4 GB takes, proxies, EGL, JPEG XL) added #465-#472 (4 Medium: phone-test lacks the 1.1.x checks, the photo shutter dead after the camera closes mid-capture, deleting the LUT in use mid-take, HLG proxies and stills labelled SDR; 4 Low). #467 fixed by Claude. The fix round takes #462-#466 and #468-#472.

Validation of 1.1.8 (2026-12-24): 8 fixes verified; #469 and #465 hold only in part (re-fix #473, #474); #475-#478 filed for cycle 20.

Stopped 2026-12-24 ~09:25 at the person's request, before cycle 20: 1.1.9 (#473, #474, completing #469 and #465) is pushed, but its separate check did not run (the check agent stopped on an account error), so #473 and #474 wait for validation. Open for cycle 20: #475-#478 (Low). #25 needs the test phone; #303 is the person's decision.

Validation of 1.2.0 (2026-12-24): #473, #474 (completing #469, #465) verified; the landscape redesign #479 and the level #480 hold only in part (re-fix #481-#485, including #482 High: the horizon line tilts the wrong way).

Validation of 1.2.1 (2026-12-24): #481-#485 verified, completing the landscape redesign #479 and the level #480; #486, #487 (Low, toasts) filed for cycle 20.

Requests and heavy test (2026-12-24 evening): #494-#500 filed (custom aspect ratios, slow photos, hold-to-burst, monitoring panel menus, zoom not working (High), the take meter still ~0.5 s late (High), AE-lock badge and histogram not turning). Validation of 1.2.2: 11 verified; #487 in part (#501); #502-#504 new.

Validation of 1.3.0/1.3.1 (2026-12-25): 9 verified; zoom #498 in part (#505 volume key, #506 HDR); #507-#512 new (tap focus when zoomed, slow motion framing, held burst last picture, WebM stop drops sound, two small ones).

Validation of 1.3.2 (2026-12-25): 8 verified (completing zoom #498); #510 in part (#513); #514-#516 new (Low).

Validation of 1.3.3 (2026-12-25): #514-#516 and #510 verified; #513 in part (#517); #518-#520 new (Low).

Validation of 1.3.4 (2026-12-25): #513, #517-#520 verified; #521-#523 (Low, VP9 sound under a lagging encoder) filed.

Validation of 1.3.5 (2026-12-25): #521-#523 verified; #524, #525 (Low) filed. Open now: #25 and #502 (test phone), #524, #525 (Low).

**Validation of 1.4.0 (2026-12-25).** Two read-only checkers went through #524-#537 against the code, the revert log (all 14 reverted tests fail as they should) and the emulator screenshots. Verified and moved to FIXED.md: #524, #525, #526, #528, #529, #530, #531, #532, #533, #534, #536, #537. Fixed in part: #527 (upright, the clock pill's fixed 64 dp box cuts off the battery percent: #538) and #535 (the popover backing is nearly invisible over the margin, the clock overlaps FPS, FPS is still large: #539). New Low rows from the checkers: #540-#545. Still for the test phone: real-light white balance (#526), the real corners and cutout (#529), a take with the direction lock (#536, #542), a slow turn (#537), #25 and #502.

**Validation of 1.4.1 (2026-12-25).** One read-only checker went through #538-#545 (the revert log shows all 8 reverts failing as they should; the 1080x2400 screenshots checked by eye). Verified and moved to FIXED.md: #538, #539, #540, #541, #544, #545, and with them #527 and #535. #542: the emulator stills agree with the arrow; a take by eye on the test phone is still needed. #543: fixed in part (the code is right but nothing proves the warning never fires: #546). New Low rows: #547-#550. Open now: #546-#550 (Low), #25 and #502 (test phone).

**Validation of 1.4.2 and the 1.4.0 heavy phone test (2026-12-26).** One read-only checker verified #546-#550 (and with #546, #543) against the code, the revert outputs and the 1080x2400 screenshots. The resumed heavy test on the test phone (1.4.0) confirmed the live auto white balance in real light (3900-4250K under warm indoor light, #526), 8 ms press-to-capture and 362 ms to the picture, the held burst as one tile, the 4:5 and 2.39:1 custom ratios and 2x zoom on the main lens. It failed the meter chain (about 190 ms, want 100) and found layout problems sideways, a hard-to-find torch and a slow held burst: #551-#558. The checker's two small finds are #559 and #560. Open now: #551-#560, #25 and #502 (test phone), #542 (a locked take by eye).

**Validation of 1.4.3 (2026-12-26).** Two read-only checkers went through #551-#560 against the code, the revert log (every reverted test fails as it should) and the emulator logs and screenshots (1080x2400 poses, 540x1200 at font scale 1.0-2.0). Verified and moved to FIXED.md: #551, #552, #555, #556, #557, #558, #559, #560 (the meter delay on hardware, a real pinch, the torch and the burst rate are still for the test phone). Fixed in part: #553 (the picture is centred and popovers use a free band, but on 16:9 and 2.39 frames no band holds them, so they still open over the picture: #561) and #554 (the Photo tabs group around the shutter, but a gap is still beside it: #562). New: #563-#573 (3 Medium: the zoom pill drawn too small, the meter's source no longer the recording's, the storage chip cut at 540 px; 8 Low).

**Validation of 1.4.4 (2026-12-26).** Two read-only checkers went through #561-#573 against the code, the revert log (every named test fails when its fix is reverted) and the emulator logs and screenshots. Verified and moved to FIXED.md: #561, #562, #563, #564, #566, #567, #568, #569, #570, #572, #573, and with #561 and #562, #553 and #554. Fixed in part: #565 (the calibration is right, but phone-test's meter-source check passes even when no offset was kept: #574) and #571 (the refused-start paths are right, but the 3 s timeout leaves the camera's burst running: #575). New: #576-#583 (1 Medium: column popovers see-through over the readouts; 7 Low).

**Validation of 1.4.5 (2026-12-26).** Two read-only checkers went through #574-#583 against the code, the revert log and the emulator logs and screenshots. All ten verified and moved to FIXED.md, and with #574 and #575, #565 and #571. The meter-source check, a long-shutter burst and the burst rate still need the test phone. New: #584-#590 (2 Medium: a burst refused during precapture still runs, and the dB scale is hidden in the normal sideways column; 5 Low).

**Validation of 1.4.6 (2026-12-26).** One read-only checker went through #584-#590 against the code, the revert log (13 reverts fail as they should), the non-empty unit and assemble logs and the screenshots. All seven verified and moved to FIXED.md; a refusal during a real slow focus still needs the test phone. New: #591-#594 (2 Medium: a turned-away burst now holds the shutter for 3 s or more, and onError / onCameraClosed leave the refusal gate pending; 2 Low).

**Validation of 1.4.7 (2026-12-26).** One read-only checker went through #591-#594 against the code, the revert log (7 reverts fail as they should) and the build and burst logs. All four verified and moved to FIXED.md; a turned-away burst freeing the shutter at once still needs a look on the test phone. No user-facing regression found. New: #595 (Low: no test that freeShutter really frees the shutter).

**Validation of 1.4.8 (2026-12-26).** Checked #595 against the diff and build/r51_revert.txt: RefuseOps.freeShutter is abstract, PhotoMode's body sets IDLE and calls presses.done(), and the wiring test fails when that body is emptied or loses presses.done(). Verified and moved to FIXED.md. Nothing new found. The list now holds only what needs the test phone: #25 and #502 open, #151 and #157 fixed in part, and 66 fixed rows whose last checks are on the phone.

**Code review of 1.4.3-1.4.8 (2026-12-26).** A medium-effort code review of everything since 1.4.2 (07dcf37..3560eb8) found 7 problems, added as #596-#602: a release during autofocus that doesn't stop the held burst (the engine's stop flag cleared in takePicture), the meter reading the built-in mic while the clip records a headset, the source check and the meter picking different sources, the check starting before the meter's mic is released, the sideways storage chip kept short after a narrow upright layout, the burst count not rising during a continuous burst, and phone-test grading the wrong VP9 take.

**Validation of 1.4.9 (2026-12-26).** One read-only checker went through #596-#602 against the code, the revert log (9 reverts fail as they should), the build, dry-run and source-check logs and the screenshots. All seven verified and moved to FIXED.md; the phone still has to show a quick release with continuous AF, the Bluetooth 'voice' meter and the two-take VP9 run. New: #603 (Low: the source check ignores the chosen built-in microphone).

**Validation of 1.4.10 (2026-12-26).** Checked #603 against the diff and build/r53_revert.txt: one openRecord step routes the meter's reader and both source-check readers to the chosen microphone, and the check is given Microphones.chosen(); the 1.4.9 test only follows the new signature. Verified and moved to FIXED.md; nothing new. The list again holds only what needs the test phone (#25, #502 open; #151, #157 in part; 66 rows with phone checks left).
