# Reelmark: issues

Every finding not yet shown to be solved: open, fixed in part, or fixed and not yet verified.
Findings that are fixed and verified move to [FIXED.md](FIXED.md) with how they were verified.
The number in this file's name is how many findings it holds; rename the file when it changes and
update the links (README, FIXED.md). Numbers are never reused.

Rules (as in the other Craft projects): whoever fixes a finding marks it **Fixed** (date) with a
**To verify** line naming the test that should prove it, and does not move it to FIXED.md
themselves; a separate review or the person checks the proof and moves it.

| | Count |
|---|---|
| Open | 36 |
| Fixed in part | 20 |
| Fixed, not yet verified by a separate check | 30 |
| Total here | 86 |

Review cycle 1 (2026-12-22, four medium-depth reviews of Reelmark's own code, its engine changes, tools and build; see [REVIEW.md](REVIEW.md)) added #27-#74: 4 High, 19 Medium, 25 Low.

Review cycle 2 (2026-12-22) verified 46 fixes (moved to FIXED.md), found 11 fixed only in part, and added #75-#105: 1 High, 8 Medium, 22 Low.

Fix round after cycle 2 (2026-12-22): #75-#98 and #100-#105 fixed (#99 stays open: it needs a real phone), the ten rows fixed only in part are completed by their new numbers, and the 13 emulator steps marked 'Cycle 2: not verified' were run; the date and what was seen are in each row. Still open: #25, #26, #99; fixed in part: #65.

Review cycle 3 (2026-12-22) verified 42 fixes (moved to FIXED.md), found 3 fixed only in part (#82, #83, #87), and added #106-#131: 0 High, 7 Medium, 19 Low.

Fix round after cycle 3 (2026-12-22): #106-#131 fixed (each with a test that fails without its fix where one is possible, or the emulator run noted on its row); #82, #83 and #87 are completed by their new numbers; the missing checks for #18, #50, #51, #60, #90, #93 and #104 were run and recorded. Still open: #25, #26, #99 (real phone or low); fixed in part: #65.

Review cycle 4 (2026-12-22) verified 31 fixes (moved to FIXED.md), found #128 fixed only in part, and added #132-#149: 0 High, 3 Medium, 15 Low.

Fix round after cycle 4 (2026-12-22): #132-#149 fixed (tests that fail without their fix where possible; which were checked by reverting is said on each row); #128 is completed by #138; the missing checks for #114, #123 and #130 were run and recorded (the #123 run found and fixed a camera that stayed closed after a Reset from Settings). Still open: #25, #26, #99; fixed in part: #65.

Kotlin move before cycle 5 (2026-12-22, the person's request): Reelmark's own code and its 77 unit tests are now Kotlin (`src/main/kotlin`, `src/test/kotlin`); Open Camera's engine and the launcher stay Java. The code is about 14 % shorter (9,182 lines against 10,641) and has no `!!`; the record states are the `RecState` enum, clip settings an immutable data class (`ClipRecorder.Spec`), and engine callbacks Reelmark never used keep the engine's defaults. Behaviour is unchanged: the 77 tests pass, the 8-step self-test passes, and the record, roll-over (6 parts and 6 proxies from 300 KB / 150 KB pieces), proxy-with-density-change and rotation (`turn 1`, `turn 2`, clips and preview upright) checks were re-run with the same results as their dated rows. The file:line references in the findings below now point into the `.kt` files (where they were found in the `.java` files is kept in brackets). Before the move the missing checks for #132, #137 and #140 were run and recorded on their rows; the first #137 run failed and was fixed the same day (a test name now runs only once).

Features round (2026-12-22/23, the person's request): LUTs with Reelmark's own log curve, every format the phone can produce, and the camera's full capabilities, in Kotlin on top of the converted code, as rows #150-#158 in the **Feature** area. #159 is a finding made while checking them. Checked on the emulator 2026-12-23:
- the self-test now has 10 steps, all passing on both LUT texture paths (3D, and tiled with `--ez lut_tiled true`);
- 104 unit tests (27 new);
- record start with a LUT 51 ms against 59 ms without, and cold start back in range (docs/PERFORMANCE.md);
- screens in portrait, both landscape sides and a normal 1080x2340 phone.

**Real phone only:** what the emulator can't show is named on each row: RM Log in the camera's own tone curve, HEVC 10-bit and HLG HDR, DNG, high-speed rates and the lens modes the emulator doesn't list.

Review cycle 5 (2026-12-23) verified 24 fixes (moved to FIXED.md), found 5 fixed only in part, and added #160-#183: 0 High, 13 Medium, 11 Low.

Fix round after cycle 5 (2026-12-23): #160-#183 fixed, Medium first. Each row has a unit test that fails without its fix (reverted and checked where the row says so) or a dated emulator run. Two choices were made: 120/240 fps are not offered until a high-speed session can carry the pipeline (#162), and HLG clips take no look or log (#164). #150, #152 and #153 are completed by their new numbers; #151 and #157 stay fixed in part. The emulator steps for #154 and #155 were run: full-size stills in every offered format, and a still during a take. Checked on the emulator:
- 120 unit tests (16 new);
- the 10-step self-test passes;
- cold start with a look matches No LUT (docs/PERFORMANCE.md);
- the screens touched (LUT tool, Open-source licences) upright and in both landscape directions.

**Real phone only:** named on each row: HLG and its tagging, 10-bit surfaces and tables, AE lock and torch, multi-lens capabilities, 4K stills and takes, 32-bit ARM, high speed.

Review cycle 6 (2026-12-23) verified 18 fixes (moved to FIXED.md), found 6 fixed only in part, and added #184-#196: 0 High, 5 Medium, 8 Low.

Fix round after cycle 6 (2026-12-23): #184-#196 fixed, Medium first. #160, #163, #176, #178, #181 and #182 are completed by their new numbers. #184 (a regression from #182) was checked on the emulator with and without its fix, as were #190 and the reverts named on each row: every new unit test was checked to fail with its fix reverted (`build/r6_revert.py`). Checked on the emulator:
- 128 unit tests;
- the 10-step self-test passes on both LUT texture paths;
- cold start with the HLG codec is not slower than with H.264 (docs/PERFORMANCE.md);
- no screen changed this round.

**Real phone only:** named on each row: HLG on a plain lens, 10-bit surfaces, vertical 4K, 4K stills during a 4K take, OIS / AE lock / torch kept, DNG on multi-lens phones.

Review cycle 7 (2026-12-23) verified 17 fixes (moved to FIXED.md), found 1 fixed only in part, and added #197-#203: 0 High, 1 Medium, 6 Low. (Labelled 'cycle 6' by the review; corrected in the fix round.)

Fix round after cycle 7 (2026-12-23): #197-#203 fixed, #197 first; #178 is completed by #198. Every new unit test was checked to fail with its fix reverted (`build/r7_revert.py`), and #201 and #203 were run on the emulator with and without their fix. #187's missing run (a hook refusing the HLG surface) is recorded on its row. Checked on the emulator:
- 132 unit tests;
- the 10-step self-test passes on both LUT texture paths;
- start-up and record start unchanged (docs/PERFORMANCE.md);
- no screen layout changed this round.

Found while testing: this emulator's front camera lists HLG10, and an HLG10 session there crashes the emulator itself; after the #187 test the saved HLG codec and front lens made it crash at every start until they were reset (docs/EMULATOR.md). That is the emulator's fault, not Reelmark's; the earlier rows saying 'the emulator has no HLG10' are true of the back camera only.

**Real phone only:** named on each row: 4K stills and JPEG XL during a 4K take, 10-bit proxies and retries, a real EGL refusing the HLG tag, AE lock and torch.

Review cycle 8 (2026-12-23) verified 4 fixes (moved to FIXED.md), found 2 fixed only in part, and added #204-#210: 0 High, 1 Medium, 6 Low.

Fix round after cycle 8 (2026-12-23): #204-#210 fixed, #204 first; #187 and #199 are completed by #204-#206. Checking #207 on the emulator found #211 (a lens tap while the old camera is closing), fixed the same day; the list now holds 27 findings, so this file is ISSUES(27).md. The counts table had said 6 fixed in part and 10 fixed but not verified, where the rows held 5 and 11; it is corrected. Every new unit test was checked to fail with its fix reverted (`build/r8_revert.py`). Checked on the emulator:
- 139 unit tests;
- the 10-step self-test passes on both LUT texture paths;
- start-up and record start unchanged (docs/PERFORMANCE.md);
- no screen layout changed this round;
- the HLG codec on a front lens no longer crashes this emulator (#205).

**Real phone only:** named on each row: a Main 10 encoder's rate limit, HLG fallbacks with ffprobe, a 4K stream fallback after errors, another app taking the camera, and Android 11-13 (no such image here).

Look in proxy (2026-12-23, the person's request): the main clip keeps the log while the proxy carries the chosen LUT, logged as feature row #212 (Fixed, with its To verify line); the list now holds 28 findings, so this file is ISSUES(28).md. Version 0.2.0 (code 2) carries it.

Review cycle 9 (2026-12-23) verified 5 fixes (moved to FIXED.md), found #204, #205 and #212 fixed only in part, and added #213-#222: 0 High, 5 Medium, 5 Low. #218-#221 (tools/phone-test.sh, docs/PHONE-TESTING.md) were fixed outside the builder.

Fix round after cycle 9 (2026-12-23): #213-#217 and #222 fixed, #213 first; #204, #205 and #212 are completed by them. Two engine crashes were found on the emulator while checking them and fixed the same day as #223 and #224 (both in Open Camera's own code too; marked 'Reelmark' and listed in ATTRIBUTION.md); the list now holds 35 findings, so this file is ISSUES(35).md. The counts table had said 9 fixed in part and 15 fixed but not verified, where the rows held 6 and 18; it is corrected. Every new unit test was checked to fail with its fix reverted (`build/r10_revert.py`). Version 0.2.1 (code 3) carries the fixes. Checked on the emulator:
- 148 unit tests;
- the 10-step self-test on both LUT texture paths;
- cold start with a 10-bit codec saved matches H.264, and record start unchanged (docs/PERFORMANCE.md);
- no screen layout changed; the takes touched recorded upright with the phone turned both ways and upright.

**Real phone only:** named on each row: the HLG rebuild loop and its fallback on a 10-bit phone (#213), a proxy dropped for want of a 10-bit encoder (#215), and Android 11-13's set-up order (#222).

Review cycle 10 (2026-12-23) verified 12 fixes (moved to FIXED.md), found #204, #217 and #221 fixed only in part, and added #225-#232: 0 High, 1 Medium, 7 Low. #232 and the script side of #231 were fixed outside the builder.

Fix round after cycle 10 (2026-12-23): #225-#231 fixed, #225 first; #204, #217 and #221 are completed by them. No new finding, so the list still holds 31 and this file keeps its name. The counts table had said 10 fixed in part and 11 fixed but not verified, where the rows held 6 and 15; the rows were counted and the table corrected (3 open: #25, #26, #99; 3 fixed in part: #65, #151, #157; 25 fixed, not yet verified). Every new unit test was checked to fail with its fix reverted (`build/r11_revert.py`); #228 and #229 were also run on the emulator with their fix reverted. One engine change (`Preview.getCameraToPreviewMatrix()` made public for the face test hook) is marked 'Reelmark' and listed in ATTRIBUTION.md. Version 0.2.2 (code 4) carries the fixes. Checked on the emulator:
- 152 unit tests;
- the 10-step self-test on both LUT texture paths;
- cold start, camera-ready and record start unchanged (docs/PERFORMANCE.md);
- the face boxes (test faces) upright and in both landscape directions; no other screen layout changed.

**Real phone only:** named on each row: boxes on real faces (#225), HLG10 after the codec decision (#226), a slower phone's start with a 10-bit codec (#227), a real GPU driver after a release during a still (#229), and the lens correction mode on a lens that lists it (#231).

Review cycle 11 (2026-12-23) verified 7 fixes (moved to FIXED.md), found #227 and #230 fixed only in part, and added #233-#239, all Low. #233 and #234 (tools/phone-test.sh) were fixed outside the builder.

Fix round after cycle 11 (2026-12-23): #235-#239 fixed; #204, #217, #227 and #230 are completed by #235 and #236. No new finding, so the list still holds 31 and this file keeps its name. The counts table had said 11 fixed in part and 12 fixed but not verified, where the rows held 7 (#65, #151, #157, #204, #217, #227, #230) and 16; it was set from the rows counted by their status (3 open: #25, #26, #99; 3 fixed in part: #65, #151, #157; 25 fixed, not yet verified). Every new unit test that can fail without its fix was checked by reverting (`build/r12_revert.py`: #235, #236, #238); #237 and #239 are shown by emulator runs. Version 0.2.3 (code 5) carries the fixes. Checked on the emulator:
- 157 unit tests;
- the 10-step self-test on both LUT texture paths;
- cold start, camera-ready and record start unchanged (docs/PERFORMANCE.md);
- onboarding upright and in both landscape directions, started sideways, at 2160x3840 and 1080x2340; Media's delete dialog.

**Real phone only:** named on each row: a phone whose GL start is slower than its camera open (#235).

Review cycle 12 (2026-12-23) verified 8 fixes (moved to FIXED.md), found #230, #234 and #236 fixed only in part, and added #240-#247: 0 High, 3 Medium, 5 Low. The script side of #240 and all of #247 were done outside the builder.

Fix round after cycle 12 (2026-12-23): #240-#246 fixed, the Medium ones first; #230, #234 and #236 are completed by #240 and #246. No new finding, so the list still holds 31 and this file keeps its name. The counts table had said 10 fixed in part and 11 fixed but not verified, where the rows held 6 (#65, #151, #157, #230, #234, #236) and 15; it was set from the rows counted by their status (3 open: #25, #26, #99; 3 fixed in part: #65, #151, #157; 25 fixed, not yet verified). Every new unit test was checked to fail with its fix reverted (`build/r13_revert.py`: #240, #241, #243, #245, #246); #242 and #244 are shown by emulator runs. Version 0.3.0 (code 6) carries the fixes: TalkBack can now reach the camera screen, and a fresh install opens the main lens. Checked on the emulator:
- 163 unit tests;
- the 10-step self-test on both LUT texture paths;
- cold start, camera-ready and record start within the usual spread (docs/PERFORMANCE.md);
- the bars' accessibility nodes and the lift rule upright and in both landscape directions.

**Real phone only:** named on each row: the main lens on a multi-lens phone (#240), a long 4K proxy take stopped by the guard (#241), TalkBack used by hand (#242), a real HLG phone's 'rec hlg' (#243).

Review cycle 13 (2026-12-23) verified 9 fixes (moved to FIXED.md), found #242 and #247 fixed only in part, and added #248-#257: 0 High, 1 Medium, 9 Low. #248 and #249 were done outside the builder.

Fix round after cycle 13 (2026-12-23): #250-#257 fixed, #250 first; #242 and #247 are completed by #250, #253, #255, #257 and #249. No new finding, so the list still holds 32 and this file keeps its name. The counts table had said 9 fixed in part and 12 fixed but not verified, where the rows held 5 (#65, #151, #157, #242, #247) and 16; it was set from the rows counted by their status (3 open: #25, #26, #99; 3 fixed in part: #65, #151, #157; 26 fixed, not yet verified). Every new unit test that can fail without its fix was checked by reverting (`build/r14_revert.py`: #252-#257); #250 and #251 are shown by emulator runs. Version 0.3.1 (code 7) carries the fixes. The emulator froze twice (its known freeze after many camera opens) and was cold-booted (docs/EMULATOR.md). Checked on the emulator:
- 170 unit tests;
- the 10-step self-test on both LUT texture paths;
- cold start against 0.3.0 side by side, and record start, unchanged (docs/PERFORMANCE.md);
- TalkBack nodes of Media, the Slate card, Settings, the readouts and the landscape tool rail, upright and in both landscape directions where they change.

**Real phone only:** named on each row: TalkBack used by hand (#250), a lens renamed after an update (#254), long 4K proxy takes near a full storage (#252, #256).

0.4.0 (2026-12-23, the person's requests and the first real-phone run): the test phone run (docs/phone-runs/2026-12-23-phone) is logged as #258-#264 and its results noted, dated, on the rows it settles (#3, #113, #154, #155, #164, #177, #187); the person's feedback and requests as #265-#274; #275 was found while checking them. Done: the vertical view and full-frame clips (#258, #259, the highest), HEVC 8-bit before H.264 (#260), 4K and the phone's sizes in the frame-rate panel (#262), stills queued (#263), the self-test's LUT check on the same frame (#264), the frame rate, landscape record button, orientation lock and back gesture (#265-#268), the screen (#269), tap and long press with AE/AF lock (#270), the level (#271), the screen's look (#272), 18 looks, picture styles and shipped video presets (#274). Left open: the direct camera-to-encoder 10-bit path (#261), the photo mode and the rest of the video extras (#273), and #275. Every new unit test was checked to fail with its rule reverted (`build/r15_revert.py`). The counts are from the rows: 6 open (#25, #26, #99, #261, #273, #275), 3 fixed in part (#65, #151, #157), 41 fixed but not verified. Version 0.4.0 (code 8). Checked: 184 unit tests, the full offline build with lint, the 10-step self-test on both LUT texture paths, and the touched screens upright and in both landscape directions at the emulator's size and 1080x2340 (dated on each row).

0.5.0 (2026-12-23, what 0.4.0 left open and the person's two other camera apps): #273 is built as the Photo mode (#276-#285), #261 as direct takes straight from the camera to the encoder, slow motion (#286, re-opening #162) rides that path through a constrained high-speed session, timelapse is #287, and the features taken from the person's other apps are #288-#295 (A/P/M/C1/C2, touch actions, volume keys, the size line and bits-per-pixel bitrate, sound inputs, accents, the 120 Hz level and frame guides, back twice); #296 was found and fixed while testing; #297-#301 are the requests not built this round, #302 and #303 were found. New rule: no device details in tracked files (the 'test phone'); the two left in this file and one code comment were removed. Every new unit test that can fail without its fix was checked by reverting (build/r16_revert.py: #279, #261, #285, #284, #296). The counts are from the rows: 11 open (#25, #26, #99, #275, #297, #298, #299, #300, #301, #302, #303), 3 fixed in part (#65, #151, #157), 64 fixed but not verified. Version 0.5.0 (code 9). Checked on the emulator (dated on each row): 201 unit tests, the Photo mode's takes, the DNG developed, HDR and long exposures looked at, direct and timelapse takes, the screens upright and in both landscape directions and at 1080x2340, the full offline build and the 10-step self-test on both LUT texture paths. **Real phone only:** full-size and long-exposure pictures, the DNG in a RAW editor, HEVC 10-bit and HLG straight from the camera, 120/240 fps, the touch and volume actions by hand.

0.5.1 (2026-12-23, the person's feedback from using 0.4.0 on the test phone, and real-phone run 2): the points are #304-#317, the HIGH ones first: #316 and #305 (the landscape crop: run 2's lines were the landscape-while-upright take and a scaled-down 4K picture; held sideways the clip is the whole picture, now named so in the log and proven by new sideways takes), #314 (an AE/AF lock surviving restarts, which explains the black takes, #304), then the screenshot step and the overlaps it found (#306), Settings after an accent change (#307), the level's toggle (#308), Video and Photo panels (#309), back at the first try (#310), hiding the controls (#311), pause and resume (#312), the rotate button (#313), run 2's results (#315, noted on its rows) and the double tap (#317). The counts are from the rows: 11 open, 3 fixed in part (#65, #151, #157), 78 fixed but not verified. Version 0.5.1 (code 10). **Test phone only:** the back gesture, the AE lock half of #314, the sideways takes' field of view on its 16:9 stream, a paused take with a proxy, and the screens in the archive.

0.5.2 (2026-12-23, real-phone run 3: the test phone with 0.5.0): its findings are #318-#326, most important first: HEVC 10-bit straight from the camera really 10-bit (#318), HLG straight from the camera (#319), slow motion at 120/240 (#320), timelapse (#321), the HDR photo (#322), HEIC and AVIF speed (#323), the JPEG XL line explained (#324), cold start (#325) and the 4K colour tags (#326); its results are #327, noted, dated, on the rows they settle; #328 was found by the rebuild check (a self-test left in the Photo mode). #261, #263, #279, #286 and #287 turned out fixed only in part and are completed by those numbers. Every new unit test was checked to fail with its rule reverted (build/r18_revert.py). The counts are from the rows: 11 open, 3 fixed in part (#65, #151, #157), 89 fixed but not verified. Version 0.5.2 (code 11). **Test phone only:** the 10-bit and HLG files, 120/240 fps, the timelapse and the HDR photo on its camera, which HEIC encoder it takes and how fast, its cold start (debug and release) and the 4K clip's tags.

Review cycle 14 (2026-12-23) verified 42 fixes (moved to FIXED.md), found 9 fixed only in part, and added #329-#353: 3 High, 10 Medium, 12 Low.

## Work list

| # | Area | Finding | Status |
|---|---|---|---|
| 3 | Camera | Lens-distortion correction was not offered. Fixed 2026-12-22: "Correct lens distortion" (on by default) requests Android's distortion correction on lenses that offer it. | Fixed. To verify on a phone whose lens lists distortion correction (see 25). Re-checked 2026-12-22: present; see #47, #48. Cycle 2: not verified: needs a real phone (#25). Cycle 3 prep 2026-12-22: still needs a real phone (#25): none of the emulator's lenses lists distortion correction. Cycle 3: not verified: needs a real phone (#25). Cycle 4: not verified: needs a real phone (#25). Cycle 5: not verified: code is in (Camera2Settings sets DISTORTION_CORRECTION_MODE); needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 8: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 9: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone test gets a guided step (#221). Cycle 10: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone run will also log the mode once #231 is done. Cycle 11: not verified: code in, mode now logged; needs a phone whose lens lists distortion correction (#25). Cycle 12: not verified: code in, mode logged; needs a phone whose lens lists distortion correction (#25). Cycle 13: not verified: code in, mode logged; needs a phone whose lens lists distortion correction (#25). Real-phone run 2026-12-23 (test phone): its lenses list distortion correction; the run requested it off in all 42 sessions (the setting was off), so the picture with it on is still to see. Real-phone run 3 2026-12-23 (test phone, 0.5.0): the setting reaches the camera ('fast' and 'off' in the log as set); no visible change on the ultra-wide lens (checked over adb, not by eye on a straight edge). Cycle 14: not verified: code in, run 3 log shows the mode reaching the camera; no visible change judged by a person (#25). |
| 25 | Camera | Lens correction (3) cannot be seen on the emulator: none of its lenses lists distortion correction. | Open: needs a real phone. Real-phone run 3 2026-12-23 (test phone, 0.5.0): the mode reaches the camera; the ultra-wide showed no visible change, so the correction itself is still to see. |
| 26 | Recording | The proxy is written video first, then sound (not interleaved). Players handle it; streaming a proxy would start slower. | Open, low. |
| 65 | Speed | Overlay drawing allocates every frame and reads the preview back on the UI thread (Low). Found 2026-12-22, review cycle 1. | Fixed in part 2026-12-22: the overlay reuses its rectangles and caches the focus-assist colour filter (no allocation per frame); false colour grabs into two reused bitmaps and skips a grab while the last is still being processed. Still open: TextureView.getBitmap runs on the UI thread every 150 ms with false colour on, and settings are read per draw (cheap map lookups). To verify: gfxinfo jank with false colour and focus assist on, before and after. |
| 99 | Camera | Lens correction switched off may skew focus and metering regions (to confirm in the docs) (Low). Found 2026-12-22, review cycle 2. | Open |
| 133 | Recording | The 4K pipeline stream isn't checked against what the camera guarantees, and a failed 4K session comes back after every reopen (Medium). Found 2026-12-22, review cycle 4. | Fixed 2026-12-22: Above the 1080p-class default, the pipeline stream stays within the camera's largest recording size (the box LIMITED and better guarantee beside the preview: 2880x2160 of a 4:3 sensor for a 3840x2160 recorder, not 3840x2880), and sizes whose shortest frame time is too long for the frame rate are skipped. If the camera fails with a larger stream stored for a lens and resolution, that pair is marked failed, the person is told, and the camera reopens once with the standard stream (and stays on it). The engine comment says what is guaranteed. To verify: unit tests LensCatalogTest.fourKStreamStaysWithinTheRecordingSize (fails with the uncapped limit, checked 2026-12-22) and streamMustKeepUpWithTheFrameRate. The fallback after a failed 4K session needs a real 4K phone (the emulator offers only 720p, where no larger stream is used). Cycle 5: not verified: engine comment and stream cap verified by read; the fallback after a failed 4K session needs a real 4K phone. Cycle 6: not verified: fallback code in (onCameraFailed); needs a real 4K phone. Cycle 6: not verified: stream cap tests pass; the fallback after a failed 4K session needs a real 4K phone. Cycle 8: not verified: stream cap tested; the fallback needs a real 4K phone, and since #201 a device error after set-up never reaches it (#208). Cycle 9: not verified: stream cap tested and the fallback is CameraRecovery's STANDARD_STREAM step (aLargerStreamFallsBackFirst); needs a 4K phone whose larger-stream session fails. Cycle 10: not verified: fallback is CameraRecovery's STANDARD_STREAM step; needs a 4K phone whose larger-stream session fails. Cycle 11: not verified: stream cap tested; the fallback needs a 4K phone whose larger-stream session fails. Cycle 12: not verified: stream cap tested; the fallback needs a 4K phone whose larger-stream session fails. Cycle 13: not verified: stream cap tested; the fallback needs a 4K phone whose larger-stream session fails. Cycle 14: not verified: stream cap holds; the fallback after a failed larger-stream session never ran. |
| 151 | Feature | Reelmark's own log curve (RM Log) with its gamut handling and a built-in RM Log to Rec.709 LUT (plus three more looks); the camera's own log / 10-bit HDR output where offered, with the right metadata. Asked 2026-12-22. | Fixed in part 2026-12-23: RM Log and the looks are documented in docs/COLOUR.md (`RmLog.kt`, `Looks.kt`); RM Log is made in the camera's tone curve where the lens takes one (engine hook `custom_tonemap_curve`), else on the GPU from sRGB, or from HLG10 for HDR clips (engine hook `dynamic_range_profile`; recorded with the camera's HLG recording profile, which carries the 10-bit and HLG metadata, MediaRecorder.setVideoProfile). Not done: vendor log profiles, because Camera2 exposes none as a standard profile. To verify: ColourTest (documented points, smooth toe, inverse, camera curve, looks' grey/white/black, HLG scaling); emulator: GPU path (the emulator's lenses take no curve and offer no HLG). **Real phone:** the in-camera curve, HLG10 recording and its metadata. **Fixed in part, see #163, #164** (cycle 5). 2026-12-23: #163 and #164 are fixed; HLG clips now take no look or log. Stays fixed in part: no vendor log profile is offered (Camera2 lists none as a standard profile). |
| 154 | Feature | Video formats: H.264, HEVC 8/10-bit, AV1 where an encoder exists; MP4/MOV where Android allows; bitrate and key-frame interval; AAC and PCM where a container allows. Asked 2026-12-22. | Fixed 2026-12-23: `rec/Formats.kt` (pure rules) and the recorder: H.264, HEVC, HEVC 10-bit (Main 10, 10-bit GL surfaces), HEVC HDR (HLG) and AV1, each only where an encoder takes the clip's size; bitrate Auto or 10-200 Mbit/s. Greyed out with the reason: MOV (Android writes MP4, not MOV), PCM (MP4 from Android can't hold it), key-frame interval (Android's recorder sets it). To verify: FormatsCapsTest; emulator 2026-12-23: an AV1 clip recorded (the file's sample entry is `av01`); HEVC greyed out there ("the encoder doesn't take 1280x720", the emulator's software encoder). **Real phone:** HEVC 10-bit, HLG. Cycle 5: not verified: H.264 and AV1 proven (FormatsCapsTest, dated av01 run); HEVC 10-bit and HLG have no device proof; frame rate not checked (#169); HLG problems #163, #164. 2026-12-23: the frame rate is checked now (#169); on the emulator HEVC falls back to H.264 with a message (its encoder stops at 512x512); HLG with a look or log is blocked (#164). **Real phone:** HEVC 10-bit, HLG. Cycle 6: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone; 8-bit GPU surfaces: #187. Cycle 6: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 8: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 9: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 10: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 11: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 12: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 13: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Real-phone run 2026-12-23 (test phone): H.264, HEVC and AV1 recorded as chosen (ffprobe h264 High, hevc Main, av1 Main); HEVC 10-bit and HLG fell back to H.264 because the GPU has no 10-bit surfaces (#260, #261). |
| 155 | Feature | Stills: JPEG, HEIF/HEIC, AVIF, PNG, WebP, DNG (RAW) where offered, JPEG XL; only what the device can produce, others greyed out with the reason. Asked 2026-12-22. | Fixed 2026-12-23: the Still tool grabs the current frame from the pipeline (with the clip's look), also while recording: `Stills.kt`, `rec/StillWriter.kt` (HEIC/AVIF through the phone's HEVC/AV1 encoder in Android's HEIF muxer, 512x512 tiles where the encoder is small); DNG through the engine's photo mode with RAW for that one picture. To verify: self-test `stills` (every offered format decodes back, 43-46 dB; PNG exact); emulator 2026-12-23: the DNG flow ran (photo mode, RAW frame, back to video), but Android's DngCreator refused the emulator's RAW metadata ("Missing metadata fields for tag BaselineExposure") and Reelmark said so. **Real phone:** DNG. Cycle 5: not verified: JPEG, PNG, WebP, HEIC, AVIF and JXL proven only by the self-test's 640x480 grab; full-size stills and stills while recording untested (#176, #178); DNG has no proof (the emulator's DngCreator refused). Emulator 2026-12-23: the self-test's stills step now uses the full stream (1280x960), and all six offered formats decode back (JPEG 47.2 dB, HEIC 46.4, AVIF 44.9, PNG exact, WebP 46.6, JPEG XL 47.8). A still during a take in each of JPEG, HEIC, AVIF, PNG, WebP and JPEG XL (record tests `--ez still true --es still_format X`, 4 s takes): each still was saved, the take kept recording and was saved. Three stills in a 10 s take cost no frames (#178), and a still that runs out of memory leaves the take intact (#176). **Real phone:** DNG, and 4K stills. Cycle 6: not verified: six formats proven at full stream size and during a take; DNG needs a real phone (and #195 on multi-lens phones). Cycle 6: not verified: six formats proven at full stream size and during a take; DNG needs a real phone. Cycle 8: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 9: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 10: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 11: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 12: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 13: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Real-phone run 2026-12-23 (test phone): during a take JPEG, PNG, WebP and JPEG XL saved 3 of 3, HEIC and AVIF 1 of 3 (#263), DNG refused during a take as designed; the self-test's stills step passed (JPEG 46.7 dB, HEIC 44.1, AVIF 44.4, PNG exact, WebP 45.3, JPEG XL 47.0). 0.5.0 (2026-12-23): DNG now comes from the Photo mode's RAW stream, written by Reelmark's own DngWriter (#278); on the emulator a 1280x960 DNG develops upright with the right colours. Real-phone run 3 2026-12-23 (test phone, 0.5.0): HEIC and AVIF stills during takes took 12-14 s each (2 of 3 saved): #323; JPEG, PNG, WebP and JPEG XL 3 of 3; the 'rmjxl encode failed' line is the self-test's deliberate check (#324). |
| 157 | Feature | Use the camera's full potential: every capability per lens (all lenses, highest sizes and rates incl. high speed, 10-bit/HDR, RAW, every stabilisation mode, manual controls, AE/AF/AWB locks, peaking/zebra/false colour, zoom ratio, torch, noise reduction and edge modes, tone map and colour correction modes, face detection), with each lens's real limits. Asked 2026-12-22. | Fixed in part 2026-12-23: `LensCaps.kt` reads every capability per lens (pure rules unit-tested) and offers it: Settings > Camera processing (noise reduction, sharpening, colour-fringe correction, tone-curve quality, optical stabilisation: only the lens's own modes), the Stabilisation panel (Off / On / Preview / Optical), the Exposure panel (AE lock, torch), Focus AUTO off holds the distance autofocus found, face boxes, 120/240 fps where a lens lists high-speed rates; manual controls, zoom ratio and the WB lock were there. All through the engine hook `extra_request_keys` (applied at once). To verify: FormatsCapsTest; emulator 2026-12-23: Camera info lists the emulator's lenses (Limited level, RAW, no high speed, no HLG). **Real phone:** high-speed recording, OIS, preview stabilisation, the modes the emulator doesn't list, face boxes. **Fixed in part, see #162, #165, #166, #168, #169** (cycle 5). 2026-12-23: those five are fixed. Stays fixed in part: 120/240 fps are no longer offered (#162) until a constrained high-speed session can carry the pipeline. 0.5.0 (2026-12-23): 120/240 fps are offered again where the lens lists them, recorded as direct takes through a constrained high-speed session (#286); real-phone only. Real-phone run 3 2026-12-23 (test phone, 0.5.0): all four lenses recorded (1080x1920 each); 120/240 fps recorded at 60 (#320). |
| 164 | Recording | HLG clips' colour tagging can't match what the GPU writes (Medium). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: **Choice made: HLG with a look or log is blocked, with the reason.** With the HLG codec the LUT modes are off, and the plan is No LUT whatever the setting says. The LUT tool greys out 'Look in clip' and 'Log in clip' and shows 'Not with HLG'. Settings > LUT use greys them out with 'HDR (HLG) clips are recorded as the camera gives them: no look or log with HLG'. The encoder's surface is created with EGL_GL_COLORSPACE_BT2020_HLG_EXT where `EGL_EXT_gl_colorspace_bt2020_hlg` exists (`FramePipeline.hlgSurfaces`). Without it, HLG is greyed out ('the GPU can't tag its picture as HLG here') and the recorder records H.264 and says so. To verify: FormatsCapsTest.hlgNeedsAGpuThatCanTagIt. Emulator 2026-12-23: `--es codec hlg --es colour_mode look` records with colour 'none'. The LUT tool, upright and in both landscape directions, offers only No LUT with 'Not with HLG'. **Real HLG phone:** ffprobe shows arib-std-b67 / bt2020 for a 'No LUT' clip. The emulator has neither HLG10 nor the EGL extension (2026-12-23: correction, its front camera and lenses do list HLG10, and an HLG10 session there crashes the emulator; see docs/EMULATOR.md). Cycle 6: not verified: EGL colour space, hlgSurfaces probe and greying rules are in (hlgNeedsAGpuThatCanTagIt); ffprobe tagging needs a real HLG phone; 8-bit-surface case: #187. Cycle 6: not verified: code in and hlgNeedsAGpuThatCanTagIt discriminates; ffprobe tagging needs a real HLG phone. Cycle 8: not verified: code in and the greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 9: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 10: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 11: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 12: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 13: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Real-phone run 2026-12-23 (test phone): the HLG take fell back to H.264 (no 10-bit surfaces, #260, #261), so the HLG tagging is still to see. Real-phone run 3 2026-12-23 (test phone, 0.5.0): HLG was refused on the direct route (#319), so its tagging is still to see. |
| 177 | Colour | 10-bit clips with a look use an 8-bit LUT texture (Low). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: On OpenGL ES 3 with 10-bit surfaces the LUT is uploaded as GL_RGB10_A2 (`Lut.packed3d10`, `packedTiled10`); 8-bit clips and OpenGL ES 2 keep RGBA8. To verify: LoaderAndTableTest.tenBitTablesKeepEveryNodeWithinHalfACode (a smooth 65-point table: every packed node within 1/1023 of its value, where 8 bits would be off by more). **Real 10-bit phone:** how the GPU filters the 10-bit texture. The emulator gives 8-bit surfaces, so it never takes this path. Cycle 6: not verified: RGB10_A2 upload and packer read correct; the test checks only the packer (#196); the GL path needs a 10-bit phone. Cycle 6: not verified: upload and packer share lutTenBit and the test discriminates; the GL path needs a 10-bit phone. Cycle 8: not verified: code in, packer test discriminates; the 10-bit GL path needs a 10-bit phone. Cycle 9: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 10: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 11: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 12: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 13: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Real-phone run 2026-12-23 (test phone): the test phone's GPU gives no 10-bit surfaces, so the 10-bit LUT path wasn't used. |
| 178 | Stills | A full-size still read back on the GL thread may hold up recording frames (Low). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: On OpenGL ES 3 the still is read through a pixel buffer object: glReadPixels into it returns at once, and the copy out happens in a later GL task. The shader flips the picture (no row flip on the CPU), and the bitmap is made on the still thread. To verify: emulator 2026-12-23, 10 s takes at 24 fps (the emulator camera delivers about 16): with no stills 159 frames, with three JPEG stills 159 frames; grab 16-21 ms each in the log. **Real phone:** a 4K still during a 4K take. **Fixed in part, see #191** (cycle 6). Completed 2026-12-23 by #191 (Fixed, not yet verified). **Fixed in part, see #198** (cycle 7). Completed 2026-12-23 by #198 (Fixed, not yet verified). Cycle 8: not verified: completed by #198, which is not yet verified. Cycle 9: not verified: completed by #198, still unverified. Cycle 10: not verified: completed by #198, still unverified. Cycle 11: not verified: completed by #198, still unverified. Cycle 12: not verified: completed by #198, still unverified. Cycle 13: not verified: completed by #198, still unverified. |
| 187 | Recording | 10-bit and HLG codecs are offered and recorded even when the GPU only gives 8-bit surfaces; an HLG surface EGL refuses leaves no working recorder (Medium). Found 2026-12-23, review cycle 6. | Fixed 2026-12-23: FramePipeline probes once at GL start whether a recordable 10-bit config exists (`tenBitAvailable`) and logs it. Settings greys out HEVC 10-bit and HLG without it ('the GPU has no 10-bit surfaces to record from here'). The recorder's choice uses the pipeline's real surfaces (`surfaces10`) and falls back to H.264 with a message giving the reason. If the HLG-tagged surface is refused, the recorder prepares once more as H.264 and says so. To verify: FormatsCapsTest.tenBitCodecsNeedTenBitSurfaces (fails with the rule removed, checked 2026-12-23). Emulator 2026-12-23: 'GL ready: ... 8-bit surfaces, 10-bit recordable not available, HLG surface tag not available'. `--es codec hevc10` recorded H.264 with the message; the reason shown there is the size one, because the emulator's HEVC encoder stops at 512x512. **Real phone:** a GPU without 10-bit configs, and the HLG surface retry. Cycle 6: not verified: probe and Settings greying in, tenBitCodecsNeedTenBitSurfaces discriminates; the emulator fell back for the size reason, and the HLG-surface retry is proven by nothing (a hook forcing hlgSurfaces true and addTarget(hlg) null would show it); H.264 targets on a 10-bit pipeline: #199. Emulator 2026-12-23, that hook (`--es codec hlg --ez hlg_refused true`, back lens): 'eglCreateWindowSurface (BT.2020 HLG) refused: hlg_refused test hook', 'the HLG recording surface was refused: trying H.264 (AVC)', the message 'HLG can't be recorded here (the GPU refused its surface): recording H.264 (AVC)', and the take recorded a 1280x720 clip. The first run gave that message at every prepare; the recorder now remembers the refusal and says it once (checked in a second run). On a 10-bit pipeline the retry is HEVC 10-bit (#199). **Real phone:** a real EGL refusing the HLG tag. **Fixed in part, see #205, #206** (cycle 8). Completed 2026-12-23 by #205, #206 (Fixed, not yet verified). Cycle 9: not verified: completed by #205 and #206; #206 verified, #205 fixed in part (#213). Cycle 10: not verified: completed by #205 and #206; #205 still awaits its real-phone check. Cycle 11: not verified: completed by #205 and #206; #205 still awaits a real EGL refusing the HLG tag. Cycle 12: not verified: completed by #205 and #206; #205 still awaits a real HLG phone. Cycle 13: not verified: completed by #205 and #206; #205 still awaits a real HLG phone. Real-phone run 2026-12-23 (test phone): 'GL ready: ... 8-bit surfaces, 10-bit recordable not available, HLG surface tag available': the 10-bit codecs fell back as designed (now to HEVC 8-bit, #260). |
| 198 | Speed | A 4K still's 33 MB copy-out is still allocated and copied on the GL thread during a take (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: `grab()` allocates the copy's memory on the still thread before it posts to the GL thread. The GL thread copies out of the mapped pixel buffer in 2 MB slices, one task each, so frames are drawn between them; the buffer is unmapped after the last slice and on any error. `grab()` waits up to 4 s (2 s for the GPU, then the slices). To verify: emulator 2026-12-23: two JPEG stills during a 4 s take: 'still 960x1280 copied out in 3 slices of up to 2 MB, the longest 21 ms on the GL thread', both saved, the take saved. The longest slice is the first, which includes the map; on the emulator the map copies the pixels from the host GPU. **Real phone:** a 10 s 4K30 take with three 4K stills (17 slices each), frames against duration x fps, compared with a take without stills. Cycle 8: not verified: slicing in (output allocated on the still thread, 2 MB slices, unmap after last slice and in catch) and logged; the longest task is still the mapping one (21 ms on the emulator), so the per-task time at 4K needs the real-phone 4K30 take. Cycle 9: not verified: slicing in; the per-slice time at 4K needs the real-phone 4K30 take. Cycle 10: not verified: slicing in; per-slice time at 4K needs the real-phone 4K30 take (and #229). Cycle 11: not verified: slicing and the release unmap in; per-slice time at 4K needs the real-phone 4K30 take. Cycle 12: not verified: slicing and release unmap in; per-slice time at 4K needs the real-phone 4K30 take. Cycle 13: not verified: slicing and release unmap in; per-slice time at 4K needs the real-phone 4K30 take. |
| 199 | Recording | On a 10-bit pipeline, H.264 targets (proxy, the HLG retry, size fallbacks) get 10-bit EGL surfaces (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: **Choice made: on a 10-bit pipeline only 10-bit codecs, rather than a second (8-bit) EGL config.** `Formats.fallbacks`: on a 10-bit pipeline a clip falls back only to HEVC 10-bit (HLG to HEVC 10-bit), and is refused with a reason when no 10-bit codec takes it. The proxy is HEVC 10-bit there (`Formats.proxyCodec`) or left out with a note ('No proxy with 10-bit clips on this phone'). #187's HLG retry takes HEVC 10-bit on 10-bit surfaces and H.264 on 8-bit ones. The other route, an 8-bit config for 8-bit targets through EGL_KHR_no_config_context, can't even be tried on this emulator, which has no 10-bit configs. To verify: Cycle7Test.aTenBitPipelineFeedsOnlyTenBitEncoders (fails with the 10-bit fallback rule, or the proxy rule, reverted, checked 2026-12-23). **Real 10-bit phone:** an HEVC 10-bit take with proxy gives a readable HEVC 10-bit proxy with the right colours; the forced HLG retry records HEVC 10-bit. **Fixed in part, see #204** (cycle 8). Completed 2026-12-23 by #204 (Fixed, not yet verified). Cycle 9: not verified: rules verified (Cycle7Test); its completion #204 is fixed in part (#213, #216, #217); a readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 10: not verified: rules verified; completion #204 fixed in part; readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 11: not verified: rules verified; completion #204 still fixed in part; readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 12: not verified: rules verified and #204 now verified; readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 13: not verified: rules verified and #204 verified; readable HEVC 10-bit proxy needs a 10-bit phone. |
| 202 | Stills | A JPEG XL still during a 4K take may always be refused by the 192 MB recording budget (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: **Behaviour made sensible; the measurement is real-phone only.** A JPEG XL still taken during a take, larger than 4.2 MP, is grabbed at no more than 4.2 MP, keeping its shape (`Stills.stillSize`: 2732x1536 for a 4K frame), and the message says 'smaller while recording'. That size is estimated (about 25 bytes a pixel in libjxl) to fit the 192 MB recording budget. To verify: Cycle7Test.aJpegXlDuringATakeIsMadeSmaller (fails with the rule reverted, checked 2026-12-23). **Real 4K phone only:** a JPEG XL during a 4K take is saved, and whether a full-size one would have exceeded the budget (log the budget used). The emulator's 1280x960 stream is below the limit, so it never makes a still smaller. Cycle 8: not verified: rule wired and Cycle7Test.aJpegXlDuringATakeIsMadeSmaller discriminates; whether a 2732x1536 encode fits the 192 MB budget needs a real 4K phone. Cycle 9: not verified: rule wired and discriminating; the 192 MB budget at 2732x1536 needs a 4K phone. Cycle 10: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone. Cycle 11: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone (the phone run now logs rmjxl, #233). Cycle 12: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone. Cycle 13: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone. |
| 205 | Colour | HLG10 is asked of the camera even when the recorder can't record HLG: fallback clips get HLG pixels on an untagged surface, and the emulator crashes (Low). Found 2026-12-23, review cycle 8. | Fixed 2026-12-23: HLG10 is asked of the camera only when an HLG clip can really be recorded: the codec is HLG, the lens and Android 13+ offer it, the camera has an HLG recording profile, and the GPU tags HLG on 10-bit surfaces and hasn't refused it. Before the pipeline is up that isn't known, so none is asked for; the first prepare asks for it and reopens (`matchRecordedCodec`) if the clip will really be HLG. After an HLG refusal with the camera still sending HLG, the screen sets the camera back to SDR before the fallback clip (`onRecordedCodecChanged`), so no clip gets HLG pixels on an untagged surface. To verify: Cycle8Test.hlgIsOnlyRecordedWhereItCanBe (HLG only with an HLG lens, the HLG tag and 10-bit surfaces). Emulator 2026-12-23, the case that crashed this emulator at every start: a record test on Front UW 13mm with `--es codec hlg`. Log: 'session built from output configurations (physical lens 6, dynamic range wanted 0)', 'session configured ... dynamic range 0'; the clip recorded and the emulator stayed up. Then two cold starts with that saved (HLG codec, front lens 6): 'dynamic range 0' both times, no rebuild, the emulator up. An older build crashed it in the same state (docs/EMULATOR.md). **Real HLG phone:** with the forced refusal, ffprobe of the fallback clip shows bt709 and the picture isn't flat. **Fixed in part, see #213** (cycle 9). Completed 2026-12-23 by #213 (Fixed, not yet verified). Cycle 10: not verified: completed by #213 (verified); ffprobe of the fallback clip on a real HLG phone still owed, and #226 reopens a narrow cold-start window. Cycle 11: not verified: completed by #213 and #226 closes the cold-start window; ffprobe of the fallback clip on a real HLG phone still owed. Cycle 12: not verified: code in, emulator shows no HLG10 session and no crash; ffprobe of the fallback clip on a real HLG phone owed (and #243 affects that run). Cycle 13: not verified: HLG10 gating in; ffprobe of the fallback clip on a real HLG phone owed. Cycle 14: not verified: ffprobe of the fallback clip on a real HLG phone owed. |
| 261 | Recording | No direct camera-to-encoder path: with no look needed, 10-bit HEVC and HLG could be recorded without the GL pipeline (Medium). Found 2026-12-23, real-phone run. | Fixed 2026-12-23 (0.5.0): a direct take: where the GPU can't record HEVC 10-bit or HLG (no 10-bit recordable surfaces, or no HLG tag) and no look or log is wanted, the take's own MediaRecorder surface becomes the camera session's extra output in place of the pipeline (the session is rebuilt when the take is prepared, without reopening the camera), and the camera feeds it only while it records (one repeating-request change at the press). HLG asks the camera for HLG10 where the lens has it. Settings > '10-bit and HLG straight from the camera' (on). What a direct take can't have: a look, a proxy, stills during the take; the clip is the camera's full frame with an orientation tag, and its frames aren't counted (no dropped-frame warning). Engine hooks (marked 'Reelmark', ATTRIBUTION.md): extra_surface_live / setExtraSurfaceLive, extra_is_direct, rebuildSessionForReelmark. To verify: Release050Test.tenBitAndHlgGoStraightFromTheCameraWhereTheGpuCant (fails with the HEVC 10-bit rule reverted, build/r16_revert.py). Emulator 2026-12-23, the path forced with H.264 (`--ez direct true`; the emulator has neither 10-bit nor HLG): 'session rebuilt for a direct take', 'extra surface fed from now' at the press (55 ms press to start), 'not fed' at the stop, the next take prepared with a new surface; the clip 1280x960 tagged to play upright (960x1280) held upright, and landscape and upright held sideways. **Real phone:** phone-test's hevc10 and hlg takes: ffprobe hevc Main 10, yuv420p10le, and for hlg arib-std-b67 / bt2020. Real-phone run 2 2026-12-23 (test phone, 0.4.0): ran 0.4.0, without the direct path: 10-bit and HLG went 8-bit. The next run (0.5.x) checks it. Real-phone run 3 2026-12-23 (test phone, 0.5.0): the direct path ran (an HEVC Main 10 file), but the camera wasn't asked for 10 bits ('dynamic range 0', ffprobe yuvj420p) and HLG was refused. **Fixed in part, see #318, #319** (real-phone run 3). Completed 2026-12-23 by #318, #319 (Fixed, not yet verified). Cycle 14: not verified: completed by #318 and #319, which need phone run 4. |
| 263 | Stills | Stills during a take: HEIC and AVIF saved 1 of 3 (DNG 0 of 3) (Medium). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: only the frame grab (10-90 ms) holds the Still tool now; encoding waits in a queue of up to three and runs on its own thread, so a slow HEIC or AVIF no longer turns the next still away; a fourth still while three wait is refused and says so. The record test waits for the queue before writing its summary. DNG during a take stays refused ('Stop recording to take a DNG'): a DNG comes from the camera's RAW stream in the photo mode (#273). 0.5.0 (2026-12-23): a DNG is taken in the Photo mode (RAW or RAW + JPEG, #278); the Still tool's DNG uses the same writer. Real-phone run 2 2026-12-23 (test phone, 0.4.0): HEIC, AVIF, JPEG, PNG, WebP and JPEG XL saved 3 of 3 during takes; DNG 0 of 3 as designed (refused during a take; DNG is the Photo mode's since 0.5.0, #278). Real-phone run 3 2026-12-23 (test phone, 0.5.0): HEIC and AVIF stills during takes 2 of 3 each, 12-14 s per still. **Fixed in part, see #323** (real-phone run 3). Completed 2026-12-23 by #323 (Fixed, not yet verified). |
| 266 | Layout | In landscape the controls overlap near the record button (Low). Found 2026-12-23, the person's request. | Fixed 2026-12-23: the record button has the two middle slots of the landscape rail and is never taller than they are (CineActivity.landscapeRecordSize). |
| 268 | Navigation | The Android back gesture doesn't work (Medium). Found 2026-12-23, the person's request. | Fixed 2026-12-23: back is delivered through OnBackInvokedCallback on Android 13 and later (the manifest opts in; newer Android may not call onBackPressed at all) and keeps onBackPressed for Android 11-12. It closes the slate, then a Settings page, then leaves Media or Settings for the camera, then closes the open panel, and only then leaves the app. |
| 270 | Feature | Tap to focus and tap-and-hold aren't visible; what they do should be a setting. Found 2026-12-23, the person's request. | Fixed 2026-12-23: a tap draws a focus marker where the finger touched (its colour follows the focus); a long press locks focus and exposure and shows 'AE/AF lock' on the picture until a tap or another long press releases it. Settings: 'Touch on the picture' (on/off), 'A tap on the picture' (Nothing / Focus there / Focus and expose there), 'A long press on the picture' (Nothing / AE/AF lock). Without a tap, continuous autofocus follows the subject. Two engine changes (marked 'Reelmark', ATTRIBUTION.md): the app can take a touch for itself, and a tap may focus without metering. Real-phone run 2 2026-12-23 (test phone, 0.4.0): an AE/AF lock from a long press stayed on across restarts and darkened every later take: #314. |
| 272 | Feature | More focus-peaking colours; UI customisation: accent colour, readouts shown, grid types, overlay opacity, histogram style, left-handed layout. Found 2026-12-23, the person's request. | Fixed 2026-12-23: peaking in ten colours (white, red, green, blue, yellow, cyan, magenta, orange, the accent, black); a Settings section SCREEN: Accent colour (amber, coral, lime, cyan, blue, violet, white; the text on it dark or white by brightness), Overlay opacity (40-100%), Histogram (colour, brightness, outlines), Readouts shown (all seven, exposure, minimal; a hidden cell takes no room and has no TalkBack node), Left-handed (sideways, the screen laid out mirrored, the controls on the left); grids: thirds, 4x4, golden, diagonal, cross, dot. Changing the accent or the opacity rebuilds the screen. **Fixed in part, see #345** (cycle 14). |
| 273 | Feature | A photo mode and a video mode: full manual, RAW/JPEG/RAW+JPEG, bracketing, timer, burst, long exposure, interval, aspect ratios, photo-sized output; 4K/60/slow motion and timelapse video. Found 2026-12-23, the person's request. | Fixed 2026-12-23 (0.5.0): the Photo mode and the video extras, one row each: #276-#285 (Photo), #286 slow motion, #287 timelapse; 4K and 60 fps were done in 0.4.0 (#262). To verify: the rows named. |
| 275 | Accessibility | The camera screen sends accessibility content-change events about twice a second while the camera runs, so uiautomator can't dump it after the first seconds (Low). Found 2026-12-23, 0.4.0 work. | Open: two of the causes are fixed (the bars announce only a real change; the storage card's description changes once a minute, not every second); a plain View and the preview's FrameLayout still report a subtree change about once a second. To find: which view's change it is. |
| 277 | Feature | Photo: full manual control (ISO, shutter, white balance in Kelvin, manual focus, EV). Asked 2026-12-23. | Fixed 2026-12-23: the readouts and rulers of Video work in Photo; the shutter ruler runs from 30 s to 1/16000 within the lens (no longer one frame at most in Photo); the frame-rate readout shows exposure compensation (EV) and opens its ruler. To verify: emulator 2026-12-23: the EV readout and ruler (screenshots); the emulator's lens stops at 0.3 s. **Real phone:** a 1 s and longer manual exposure. |
| 278 | Feature | Photo: JPEG, RAW (DNG), RAW + JPEG and the other still formats; the DNG from RAW16 with the camera's black/white levels, colour matrices and orientation (the test phone saved 0 of 3 DNGs, #263). Asked 2026-12-23. | Fixed 2026-12-23: Reelmark's own DngWriter (uncompressed CFA DNG 1.4 from the RAW16 rows): this frame's dynamic black and white levels (else the camera's pattern), ColorMatrix1/2, ForwardMatrix1/2, CameraCalibration1/2, the illuminants, the as-shot neutral (green scaled to 1), the engine's EXIF orientation, exposure, ISO, aperture, focal length, the active area and the shape's crop as DefaultCrop; HEIC, AVIF, PNG, WebP and JPEG XL from the camera's JPEG (cropped to the shape where needed). To verify: Release050Test.theDngCarriesTheCamerasLevelsMatricesAndOrientation, dngOrientationFollowsTheTurnAndTheMirror. Emulator 2026-12-23: RAW, RAW + JPEG (2 files), a 1280x960 DNG developed by build/r16_dngcheck.py: upright, right colours; the emulator reported a neutral point of 1023/1023/1023, now scaled. **Real phone:** the DNG in a RAW editor. Real-phone run 3 2026-12-23 (test phone, 0.5.0): RAW (DNG) and RAW + JPEG (two files) saved at 4624x3472. **Fixed in part, see #337** (cycle 14). |
| 279 | Feature | Photo: exposure bracketing, and HDR by exposure fusion of 3-6 frames. Asked 2026-12-23. | Fixed 2026-12-23: brackets of 3, 5 or 7 frames 0.7-2 EV apart, HDR of 3-6 (an even count takes one more darker frame; engine change, ATTRIBUTION.md); HDR fuses them in bands (ExposureFusion, two bands: the broad brightness blended with smooth weights, the detail with each pixel's own), optionally keeping the frames. The first, single-band fusion (as in the person's other app) left a bright halo around the emulator scene's TV; two bands remove it (build/r16_hdrproto.py tried the variants on the same four frames). To verify: Release050Test.bracketsTakeExactlyTheFramesAskedFor, exposureFusionTakesEachPartFromTheFrameExposedBestThere, exposureFusionLeavesNoHaloAroundAHighContrastObject (each fails with its rule reverted, build/r16_revert.py). Emulator 2026-12-23: a bracket of 3 saved, an HDR of exactly 4 exposures fused in 341 ms. **Real phone:** the fusion time at 12 MP; frames aren't aligned, so hand-held HDR may ghost. Real-phone run 3 2026-12-23 (test phone, 0.5.0): a bracket of 3 saved; an HDR of 4 saved nothing within the test's 60 s. **Fixed in part, see #322** (real-phone run 3). Completed 2026-12-23 by #322 (Fixed, not yet verified). **Fixed in part, see #329** (cycle 14). |
| 285 | Feature | Photo presets ('Night photo', 'Landscape RAW', 'Portrait' and so on). Asked 2026-12-23. | Fixed 2026-12-23: Night photo (HDR of 5, 2 s timer), Landscape RAW (RAW + JPEG, 3:2, 2 s timer), Portrait, Action burst, Light trails, Smooth water; each preset holds its mode and loading it switches to it; an upgrade adds the photo set once (deleted video presets stay deleted). To verify: Release050Test.photoPresetsShipWithTheirModeAndComeOnceOnUpgrade (fails with every shipped preset re-added, build/r16_revert.py). **Fixed in part, see #343** (cycle 14). |
| 286 | Feature | Slow motion: 120/240 fps through a constrained high-speed session where the phone offers it (re-opens #162). Asked 2026-12-23. | Fixed 2026-12-23: the lens's high-speed rates are offered on the frame-rate ruler again; such a take is a direct take (#261) whose encoder surface is the recording output of the high-speed session (engine change, ATTRIBUTION.md), captured at 120/240 and played at 30 or 24 fps (slowed) or its own rate (Settings > Slow motion plays at); no sound when slowed. To verify: Release050Test.slowMotionAndTimelapseRates; the emulator lists no high-speed rates, so only the direct-take path is shown there (#261's run). **Real phone:** phone-test's slowmo120 and slowmo240 takes. Real-phone run 3 2026-12-23 (test phone, 0.5.0): slowmo120 and slowmo240 recorded 60 fps (ffprobe about 59.3 fps, log 'high speed false'). **Fixed in part, see #320** (real-phone run 3). Completed 2026-12-23 by #320 (Fixed, not yet verified). |
| 287 | Feature | Timelapse video. Asked 2026-12-23. | Fixed 2026-12-23: a frame every 0.5-30 s played at the frame rate, through the pipeline (so looks still apply), no sound; chosen in the frame-rate panel or Settings. To verify: Release050Test.slowMotionAndTimelapseRates; emulator 2026-12-23: a 6 s take with a frame every 0.5 s gave a 500 ms clip (12 frames at 24 fps). Real-phone run 3 2026-12-23 (test phone, 0.5.0): 235 frames in 0.82 s: every camera frame kept and squeezed. **Fixed in part, see #321** (real-phone run 3). Completed 2026-12-23 by #321 (Fixed, not yet verified). |
| 288 | Feature | Camera modes A / P / M / C1 / C2 from the person's other app (ISO or shutter by hand: M; all automatic: A; C1/C2 keep settings). Asked 2026-12-23. | Fixed 2026-12-23: the Exposure panel's second row: A (everything automatic), P (auto exposure, the rest kept), M (manual exposure at what the camera measures), C1, C2, Save C1, Save C2; the lit one follows what is set by hand. In Reelmark a manual ISO is a manual exposure (the camera's AE is all or nothing), so ISO by hand gives M. To verify: Release050Test.exposureModesFollowWhatIsSetByHand; emulator 2026-12-23: the row (screenshot). **Fixed in part, see #342** (cycle 14). |
| 289 | Feature | More tap and long-press actions (shutter, hide the controls, exposure up/down by half stops; focus, reset), a settable hold time (250-1500 ms) with the lock shown at the marker, and a clean screen. Asked 2026-12-23. | Fixed 2026-12-23: Settings > A tap / A long press offer them; the long press is timed by Settings > Long press takes; 'Hide or show the controls' leaves the picture, the button and the tabs; the AE/AF lock label sits at the marker (0.4.0). To verify: Release050Test.theNewTapAndLongPressActions. **Not run by hand on the emulator**; a real phone by hand. |
| 290 | Feature | Volume keys: shutter, zoom, exposure, ISO, focus. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Volume keys: nothing, the phone's volume (default), record / take a picture, zoom, exposure, ISO, focus (up +1, down -1, held repeats); the old record toggle carries over. To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine. **Real phone:** the keys by hand. |
| 292 | Feature | Sound input choice: auto, built-in, camcorder, unprocessed, voice. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Input adds Automatic and Voice (noise and echo reduced). **Real phone:** each input recorded. |
| 293 | Feature | 20 accent swatches and the phone's own colour. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Accent colour: Reelmark's 7 and the 17 colours of the person's other app, and 'The phone's own colour' (Android 12+ wallpaper accent). To verify: the list in Settings; not screenshotted this round. |
| 294 | Feature | Monitoring from the person's other apps: a 120 Hz level, grids and frame shapes. Asked 2026-12-23. | Fixed 2026-12-23: the level's sensor at 120 Hz; frame guides add 16:9 and 3:2 (2.39, 1.85, 4:3, 1:1, 9:16 were there); thirds, 4x4, golden, diagonals and centre grids, three histogram styles, zebras with a level and false colour were there (0.4.0 and before). Open parts: #298. |
| 297 | Feature | Track mode for VFX: video with the phone's motion (poses CSV) and the lens intrinsics (JSON). Asked 2026-12-23. | Open: not built this round. |
| 298 | Feature | Noise-robust focus peaking (blur, Laplacian, noise floor) with adjustable sensitivity, from the person's other app. Asked 2026-12-23. | Open: Reelmark's peaking is the engine's, with ten colours and two styles but no sensitivity; needs Reelmark's own edge filter. |
| 299 | Feature | Fractional rates 23.976 and 29.97 (timestamps rewritten), and VP9 in WebM. Asked 2026-12-23. | Open: MediaRecorder takes whole frame rates only and Reelmark records MP4; both need a muxer of Reelmark's own. |
| 300 | Feature | Preview layouts (between bars, full screen, full screen with surroundings) and modern / retro styles. Asked 2026-12-23. | Open: not built this round. |
| 301 | Feature | Colour profiles through the camera's tone curve (Standard, Flat, Log low, Log, Log strong) with a matching view LUT. Asked 2026-12-23. | Open: RM Log (camera curve or GPU) and Flat exist as picture styles (#274); the low and strong log variants and their view LUTs are not built. |
| 302 | Media | Photos aren't listed in Media (Low). Found 2026-12-23, 0.5.0 work. | Open: photos go to Pictures/Reelmark and show in the phone's gallery; Media lists clips only. |
| 303 | Privacy | The published 0.4.0 commit names the test phone's GPU family in the issue list and one code comment (Low). Found 2026-12-23, 0.5.0 work (the new privacy rule). | Open: both are fixed in the files now; whether to rewrite the published history is the person's decision. |
| 304 | Recording | Recordings came out black (High). Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1) with #314: the person confirmed a low shutter and ISO; run 2's log shows an AE/AF lock from a long press that stayed on across restarts (#314). To verify: #314's checks. Real-phone run 3 2026-12-23 (test phone, 0.5.0): no black takes (every take starts automatic, #314). Cycle 14: not verified: run 3 was 0.5.0; a 0.5.1+ phone run is owed. |
| 305 | Camera | Held sideways with auto-rotate on, the landscape clip still looks cropped as before; vertical is much better now (High). Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1), to be confirmed on the test phone (#316): held sideways the clip is the whole picture of its shape. On the emulator 2026-12-23 (build/r17_takes.py): held sideways by the motion sensor, as if sideways (`--ei test_orientation 90`) and turned by the new rotate button (#313) with the phone upright, each a 1280x720 clip showing 100% of the width of the 1280x960 stream (75% of its 4:3 height: a 16:9 clip of a 4:3 sensor). Run 2 recorded no take held sideways: the crops it logged are #316's. phone-test now records landscape-sideways and landscape-sideways-4k takes (their JSON gives 'held', view_w and view_h). **Test phone:** those takes show view_w 1.0; if the clip still looks cropped by hand, this reopens with that clip. Cycle 14: not verified: no phone take held sideways yet; emulator shows 100% width. |
| 306 | Layout | Overlapping controls; a phone-test screenshot step of Reelmark's own screens upright and both landscape ways, panels open, into the archive only. Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1): a debug screen tour (`--es screen_tour <tag>`) shows 17 screens in turn (Video idle, frame rate, exposure, monitoring tools, LUT, recording, the slate, Media, Settings' three panels, Photo, drive, format, timer, controls hidden) and saves a screenshot of each in the app's own files folder; phone-test.sh runs it with the screen rotation forced to 0, 1 and 3 (given back after) and pulls the PNGs into the run's archive (screens/), never into the repository. The emulator tour 2026-12-23 (build/r17_tour.py: upright and both landscape directions, at 2160x3840 and 1080x2340) found and fixed: sideways the panel column showed at most two of its parts, so the timelapse row, the A/P/M row and a bracket's counts were missing; Settings' Video panel was empty (a 0.5.1 slip, #309). **Test phone:** the archive's screens/. Cycle 14: not verified: emulator tour done; the phone's screens/ archive owed. |
| 310 | Navigation | The back gesture works only on the second try (Medium). Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1), real-phone only: the navigation bar was hidden (immersive): the first swipe from the edge only brought it back. It stays shown now (Settings > Camera and screen > Hide the phone's navigation bar, off), and 0.5.0's 'Back twice to leave' is off by default. **Test phone:** one back gesture from the camera screen leaves; from Media or Settings it goes to the camera. Cycle 14: not verified: real-phone only; no 0.5.1+ run. |
| 311 | Layout | A hide/show button for the controls, and auto-hide while recording, so the controls aren't over the picture all the time. Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1): an eye button on the picture hides or shows the readouts, tools, histogram and storage card (the record button, the round buttons and the tabs stay); Settings > Hide the controls while recording (on): a take hides them and its end brings them back, the timecode and the meters staying. To verify: the tour's recording and controls-hidden screens. **Fixed in part, see #339** (cycle 14). |
| 312 | Recording | Pause and resume during a recording: one clip, the timecode going on from where it stopped, the proxy and notes in step. Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1): while recording, a pause button beside the record button pauses the clip and its proxy together (MediaRecorder.pause) and goes on in the same clip; the timecode and the take's length leave the pauses out; the notes are the take's; no pause in a timelapse. To verify: Release051Test.aPausedTakeKeepsCountingFromWhereItStopped (fails with the pauses counted, build/r17_revert.py); emulator 2026-12-23: a 6 s take with a 2 s pause (`--el pause_ms 2000`) gave one clip of 3.96 s and a timecode of 3.985 s. **Test phone:** a paused take with a proxy. Cycle 14: not verified: plain pause proven on the emulator; the paused take with a proxy on a phone owed. |
| 313 | Camera | A rotate button for people who keep the system's auto-rotate off: Reelmark turns between upright and landscape (both ways) by itself, and the recording follows. Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1): a rotate button on the picture cycles follow the phone, upright, landscape, landscape the other way (shown on the button), requests that orientation, and the clip's shape and turn follow it. To verify: Release051Test.theRotateButtonTurnsTheScreenAndTheClip (fails with the sensor first, build/r17_revert.py); emulator 2026-12-23: `--ei rotate_to 1` with the phone upright: the screen landscape, a 1280x720 landscape clip of the whole width. **Fixed in part, see #334** (cycle 14). |
| 316 | Recording | Run 2's log: 'clip 1920x1080 (landscape), 25% of the 3840x2160 stream' and 'clip 2160x1214 (landscape), 32% of the 3840x2160 stream': a landscape clip uses only a quarter to a third of the picture (High). Found 2026-12-23, real-phone run 2. | Fixed 2026-12-23 (0.5.1): both lines are from the landscape-while-upright take (Settings > Clip shape > Always landscape with the phone upright), whose 16:9 clip is the full width of the upright picture and a third of its height by its nature; the 25% was a pixel count: 1920x1080 is that part scaled down from 2160x1214. The log now names the field of view and the scale apart ('clip 1280x720 (landscape, held sideways): 100% of the width and 75% of the height of the 1280x960 stream'), and every record test's JSON gives 'held', view_w and view_h. Held sideways (the motion sensor, auto-rotate or the rotate button) the clip is the whole picture: #305. To verify: Release051Test.sidewaysClipsShowTheWholePicture; emulator 2026-12-23 as #305. **Test phone:** run 3's landscape-sideways takes. Cycle 14: not verified: sideways phone takes owed. |
| 318 | Recording | HEVC 10-bit straight from the camera held 8-bit pictures: the file is HEVC Main 10, but ffprobe reads yuvj420p and the log says 'dynamic range 0': the camera was never asked for a 10-bit output (High). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): a direct 10-bit take asks the camera for its recommended 10-bit dynamic range profile (REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE, read per lens in LensCaps, Android 14+) where it is HLG10, HDR10 or HDR10+ and the lens lists it, else the first of those the lens lists (TakeKind.directRange); Dolby Vision profiles are left out, as Android's HEVC encoder doesn't write their metadata. A lens with no 10-bit output records HEVC 8-bit and says why in the camera's terms (Formats.chooseDirect), and an encoder that can't take the 10-bit clip leaves the camera at 8 bits. The log line 'session rebuilt for a direct take ... dynamic range N' names the profile. Camera2 gives 10 bits only through those HDR profiles, so a 10-bit clip straight from the camera carries the profile's HDR tags (HLG or PQ). To verify: Release052Test.aDirectTenBitTakeAsksTheCameraForItsRecommendedProfile (fails with the rule reverted, build/r18_revert.py). **Test phone only** (no emulator lens that records gives 10 bits): phone-test's 'PASS hevc10: pix_fmt yuv420p10le'. Cycle 14: not verified: code and test in; phone pix_fmt yuv420p10le owed. |
| 319 | Recording | HLG straight from the camera was refused with 'can't record HLG ... (the GPU has no 10-bit surfaces)', though a direct take has no GPU in its way (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the direct route required the camera's HLG recording profile (CamcorderProfile), which the test phone doesn't list, and the message named the GPU because the reason was worked out with the pipeline's values. A direct take now needs only the lens's HLG10 (Android 13+): the camera is asked for HLG10, and without an HLG recording profile the recorder takes HEVC Main 10, the HLG / BT.2020 data space coming with each frame from the camera. A direct take's reasons are the camera's and the encoder's (Formats.directCodecs, whyDirect); Settings offers HEVC 10-bit and HLG where the direct route can record them, saying 'straight from the camera'. To verify: Release052Test.hlgGoesStraightFromTheCameraWhereTheLensGivesHlg10 (fails with the GPU's limits applied, build/r18_revert.py). **Test phone only:** 'PASS hlg: pix_fmt yuv420p10le, transfer arib-std-b67, primaries bt2020'. Cycle 14: not verified: phone ffprobe arib-std-b67/bt2020 owed. |
| 320 | Camera | Slow motion: 'slowmo120' and 'slowmo240' recorded 60 fps (ffprobe about 59.3 fps, log 'high speed false') on a lens that lists constrained high-speed video (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the start-up check (LensLimits.clampToLens) brought the stored 120 or 240 down to the lens's highest normal rate before the camera opened, as it knew only the normal ranges; it now keeps a rate the lens lists as high speed (LensLimits.fpsFor), so the engine opens a constrained high-speed session, which records straight to the encoder (#286). The file is written to play slowed: Settings > Slow motion plays at (30 by default: 240 fps plays 8x slower, the recorder stretching the take), or at its own rate (for an editor to slow down); no sound when slowed. To verify: Release052Test.aHighSpeedRateSurvivesTheStartUpCheck (fails with the rule reverted, build/r18_revert.py). **Test phone only** (no emulator lens lists high speed): 'PASS slowmo240: about 960 frames for 4 s', playing at 30. Cycle 14: not verified: phone with high-speed lens owed (also check the direct size matches the high-speed size). |
| 321 | Recording | Timelapse kept every camera frame and squeezed them: a 10 s take at one frame per 0.5 s gave 235 frames in 0.82 s (about 287 fps) (High). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the test phone's recorder ignored its own frame dropping (MediaRecorder's capture rate) but still squeezed the time; the emulator's dropped them. The GPU pipeline now draws one camera frame per interval for each encoder target and stamps the kept frames 1/fps apart (TakeKind.lapseKeep, FramePipeline.Target.stamp), and the recorder takes them at the frame rate (TakeKind.recorderCaptureRate), so no recorder's own time-lapse is relied on; a timelapse never goes straight from the camera, and its pause holds the pipeline's frames and clock instead of pausing the recorder. To verify: Release052Test.aTimelapseKeepsOneFrameAnInterval (fails with either rule reverted, build/r18_revert.py). Emulator 2026-12-23 (build/r18_lapse.py): a 10 s take at 0.5 s gave 20 frames in 0.833 s at 24.0 fps. **Test phone:** 'PASS timelapse: about 20 frames, 0.8 s'. **Fixed in part, see #348** (cycle 14). |
| 322 | Photo | HDR saved nothing and the test waited 60 s ('drive hdr ... saved 0') (High). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): not a hang: the fusion of four 4624x3472 frames was still running when the test stopped waiting and closed the app (no 'saved' or 'failed' line). It was slow: three exp() a pixel and frame, the grid interpolated six times a pixel and frame, one boxed function call per grid sample, and the frames decoded in 128-row bands, each decode skipping down from the top. Now the well-exposedness comes from a 256-entry table, the grid is interpolated once a row, the samples are read from arrays through a non-boxing interface, the bands are about 450 rows (32 MB for the frames together, HdrRules) and each band's rows are fused on up to six threads; each phase is timed in the log ('HDR: N exposures of WxH fused in N ms (small copies, grid, band decode, fusion on N threads, upright)'). The photo test waits up to 180 s, phone-test up to 200 s. To verify: Release052Test.theFasterHdrFusionGivesTheSamePicture (the new fusion within one level of the old one on every pixel). Emulator 2026-12-23, the debug build, `--es bench hdr` (four 4624x3472 frames): 5.6 s with the first changes, 3.6 s with the samples unboxed (the grid 1954 ms to 220 ms). **Test phone:** an HDR of 4 saved, its time in the log. Cycle 14: not verified: an HDR saved on the phone (0.5.2) owed. |
| 323 | Stills | HEIC far too slow on the test phone: a 4032x2268 HEIC photo failed after 54 s ('the encoder took too long'); HEIC stills during a take took 12-14 s each (2 of 3 saved; AVIF the same) (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): StillWriter takes Android's own HEIC image encoder where the phone has one (it tiles the picture itself), else a hardware HEVC or AV1 encoder (before, whatever createEncoderByType gave), with constant quality where the encoder offers it and a frame rate of one per tile (a rate of 1 can make an encoder pace itself); the luma is copied a row at a time; the encoder's name and its times are logged ('HEIC WxH by <encoder> ... in N ms (set-up, encode, mux)'). Each HEIC and AVIF encode's milliseconds per megapixel are kept for this version of the app (StillSpeed): past 400 ms per MP (about 5 s for 12 MP), or an encode stopped at 20 s, the format is greyed out in Settings and in the Photo format chips with the reason ('too slow on this phone (about N s for a 12 MP picture)'), and a picture or still already set to it is saved as JPEG with a note. The still encoder thread is no longer at the lowest priority. To verify: Release052Test.aStillFormatTooSlowHereIsGreyedOutWithTheReason (fails with the speed ignored, build/r18_revert.py). Emulator 2026-12-23 (`--es bench heic` and `avif`, the emulator's software encoders): HEIC 4032x2268 in 1.9 s (211 ms per MP), 1920x1080 in 0.36 s; AVIF 2.5 s and 0.32 s. **Test phone only:** which encoder it takes and its time; if HEIC stays slow there, it is greyed out with the time measured. Cycle 14: not verified: phone timing owed; see #340. |
| 325 | Speed | Cold start about 1.2 s on the test phone (TotalTime 1209-1326 ms) (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2) in what Reelmark's own start does: the start is traced in the log ('start to first frame: process to onCreate N ms, super, theme N, settings read N, ..., layout and first draw N; N ms after onCreate began'). On the emulator the debug build (the one the phone run measured: test hooks, not optimised) spent its own time mostly on the lens list (60-110 ms, now read on its own thread from the first moment of onCreate and waited for 1-7 ms) and on bringing the settings up to date at every start (about 50 ms, now once per version). Emulator 2026-12-23, median of 5 cold starts (build/r18_coldstart.py): debug 0.5.1 701 ms, 0.5.2 617-641 ms; release 0.5.1 350 ms, 0.5.2 386 ms (no real change: one start of 569 ms; the release build's own work up to the first frame is about 100 ms, the rest is Android starting the process and showing the window). phone-test now measures the release build too (its second APK argument, else downloaded) and keeps the start trace in coldstart.txt. To verify: phone-test's coldstart.txt, debug and release, with the trace. **Test phone only:** where its 1.2 s goes, and the release build's time. **Fixed in part, see #341** (cycle 14). |
| 326 | Recording | The 4K clip is tagged color_primaries bt2020 while its transfer is bt709 and it is 8-bit Main (Low). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the GPU pipeline's encoder surface carried no colour tag (an EGL window surface leaves its data space 'unknown'), and for a 4K picture the encoder picked BT.2020 by its own default. The clip's and the proxy's surfaces are now tagged BT.709 (ANativeWindow_setBuffersDataSpace right after the EGL surface is made: SurfaceTags, through Reelmark's own small native helper src/main/cpp/rmsurface.cc, NDK only; Android's Java API can't set it); HLG surfaces keep their HLG tag. Emulator 2026-12-23 (build/r18_colr.py reads the clip's colr box): a take tagged BT.709 reads primaries 1, transfer 1, matrix 1; with the test hook `--ei surface_dataspace 281149440` (BT.601 625) the same take reads primaries 5, matrix 6, so the encoder follows the surface's tag. **Test phone only:** 'PASS 4k: 8-bit, primaries bt709' (its hardware encoder at 4K). Cycle 14: not verified: emulator hook shows the tag reaches the encoder; phone PASS 4k primaries bt709 owed. |
| 329 | Photo | A RAW burst, bracket or HDR crashes the app: the RAW reader holds only 2 pictures (High). Found 2026-12-23, review cycle 14. | Open |
| 330 | Photo | With RAW chosen, a lens without RAW saves nothing and gives no message (High). Found 2026-12-23, review cycle 14. | Open |
| 331 | Photo | After direct takes, the Photo session keeps the released encoder surface: dead preview or a crashing shutter (High). Found 2026-12-23, review cycle 14. | Open |
| 332 | Recording | A reopen or new screen after a direct take uses the released encoder surface and stale direct flags (Medium). Found 2026-12-23, review cycle 14. | Open |
| 333 | Layout | During a direct take held upright the screen switches to a landscape 16:9 box (Medium). Found 2026-12-23, review cycle 14. | Open |
| 334 | Recording | A direct take's orientation is fixed when prepared: turned to the other landscape side, it plays upside down (Medium). Found 2026-12-23, review cycle 14. | Open |
| 335 | Stills | The Still tool during direct takes saves an old or black frame (Medium). Found 2026-12-23, review cycle 14. | Open |
| 336 | Camera | A lens tap during a Photo capture, long exposure or interval run changes the app's lens but not the camera's, or mixes lenses (Medium). Found 2026-12-23, review cycle 14. | Open |
| 337 | Photo | Phone DNGs carry no lens-shading gain map, so corners come out dark and tinted (Medium). Found 2026-12-23, review cycle 14. | Open |
| 338 | Settings | Settings' Photo format offers formats the phone can't write, and every picture then fails (Medium). Found 2026-12-23, review cycle 14. | Open |
| 339 | Layout | Sideways, an open panel covers the pause button during a take; a tap there changes a setting (Medium). Found 2026-12-23, review cycle 14. | Open |
| 340 | Stills | One slow HEIC or AVIF encode, such as a still during a take, greys the format out for Photo too, and it's never measured again (Medium). Found 2026-12-23, review cycle 14. | Open |
| 341 | Tools | phone-test never downloads the release APK, so the release cold start never runs (Medium). Found 2026-12-23, review cycle 14. | Open |
| 342 | Photo | C1 and C2 never show as lit while the focus distance is a whole number (Low). Found 2026-12-23, review cycle 14. | Open |
| 343 | Settings | Settings > Reset brings back the shipped presets the person deleted (Low). Found 2026-12-23, review cycle 14. | Open |
| 344 | Photo | If the long exposure's read-back fails, the frozen stack stays over the live picture (Low). Found 2026-12-23, review cycle 14. | Open |
| 345 | Layout | Left-handed layout puts the tabs and tool rail under a side cutout or navigation bar (Low). Found 2026-12-23, review cycle 14. | Open |
| 346 | Recording | Slow motion checks the encoder at the playback rate, not the 120/240 fps it really runs at (Low). Found 2026-12-23, review cycle 14. | Open |
| 347 | Speed | A direct take can build the encoder list on the UI thread at start-up (Low). Found 2026-12-23, review cycle 14. | Open |
| 348 | Tools | phone-test's timelapse check passes a clip that plays in real time (Low). Found 2026-12-23, review cycle 14. | Open |
| 349 | Tools | phone-test's checks.txt reports FAIL for clips the phone can't make by design (Low). Found 2026-12-23, review cycle 14. | Open |
| 350 | Tools | phone-test's cold-start step clears the phone's log, so logcat-full.txt holds only the last starts (Low). Found 2026-12-23, review cycle 14. | Open |
| 351 | Tools | An interrupted phone run leaves the phone's auto-rotate off and the screen forced (Low). Found 2026-12-23, review cycle 14. | Open |
| 352 | Privacy | Every public commit carries the person's email address (Low). Found 2026-12-23, review cycle 14. | Open |
| 353 | Docs | PHONE-TESTING says the run takes about 15 minutes; it now takes over 20 (Low). Found 2026-12-23, review cycle 14. | Open |

## Reference folder

The person asked to move stray home-screen captures out of `reference/` or list them here. The
accidental home-screen captures from the first settings run (`reference/original/s-p1-*`) were
overwritten when that run was redone correctly, so none is left. One home-screen capture stays on
purpose: `reference/original/p17b-after-back.png` (and `.txt`), the evidence that the original's
Back key leaves the app.

## Review cycle 1 findings in full

### - [ ] 65. Overlay drawing allocates every frame and reads the preview back on the UI thread (Low)

- **Status:** Fixed in part 2026-12-22: the overlay reuses its rectangles and caches the focus-assist colour filter (no allocation per frame); false colour grabs into two reused bitmaps and skips a grab while the last is still being processed. Still open: TextureView.getBitmap runs on the UI thread every 150 ms with false colour on, and settings are read per draw (cheap map lookups).
- **Found:** 2026-12-22, review cycle 1

`ui/OverlayDrawer.kt:60-125, 177-195` (found in OverlayDrawer.java:67, 86, 107, 201): New RectF and colour filters per draw, prefs lookups per draw, TextureView.getBitmap every 150 ms with false colour on.

**Fix:** Reuse objects, cache filters, read prefs on change. **Test:** gfxinfo jank with false colour and peaking on, before and after.

**To verify:** gfxinfo jank with false colour and focus assist on, before and after.

## Review cycle 2 findings in full

### - [ ] 99. Lens correction switched off may skew focus and metering regions (to confirm in the docs) (Low)

- **Status:** Open
- **Found:** 2026-12-22, review cycle 2

`Camera2Settings.java:160-163; LensCatalog.correctionMode`: With correction explicitly OFF, regions may be measured against the pre-correction array.

**Fix:** If confirmed, use the pre-correction array for regions when OFF, or leave the key unset. **Test:** Real phone: tap-to-focus near a corner with correction off.

## Review cycle 3 findings in full

## Review cycle 4 findings in full

### - [x] 133. The 4K pipeline stream isn't checked against what the camera guarantees, and a failed 4K session comes back after every reopen (Medium)

- **Status:** Fixed 2026-12-22. Above the 1080p-class default, the pipeline stream stays within the camera's largest recording size (the box LIMITED and better guarantee beside the preview: 2880x2160 of a 4:3 sensor for a 3840x2160 recorder, not 3840x2880), and sizes whose shortest frame time is too long for the frame rate are skipped. If the camera fails with a larger stream stored for a lens and resolution, that pair is marked failed, the person is told, and the camera reopens once with the standard stream (and stays on it). The engine comment says what is guaranteed.
- **Found:** 2026-12-22, review cycle 4

`LensCatalog.kt:54-75, 297-357; CineActivity.kt:722-735, 1024-1037, 1280-1330; CameraController2.java:5631-5637` (found in LensCatalog.java:76-84, 383-388, CineActivity.java:802-805, 1392-1400): Above LEGACY the stream can be up to 3840 per side (e.g. 3840x2880), but LIMITED only guarantees up to RECORD size and the stream's min frame duration isn't compared with the fps. If the session fails, the stored need makes every reopen fail the same way until the resolution changes.

**Fix:** Cap at the largest MediaRecorder size of that shape; require minFrameDuration <= 1e9/fps; on a failed session with a need stored, clear it and reopen once with the default stream, telling the person; correct the comment. **Test:** LensCatalogTest: record size 3840x2160 caps a 3840x2880 pick; an fps filter test; a debug hook forcing a configure failure comes up at the fallback.

**To verify:** unit tests LensCatalogTest.fourKStreamStaysWithinTheRecordingSize (fails with the uncapped limit, checked 2026-12-22) and streamMustKeepUpWithTheFrameRate. The fallback after a failed 4K session needs a real 4K phone (the emulator offers only 720p, where no larger stream is used).

## Review cycle 5 findings in full

### - [x] 164. HLG clips' colour tagging can't match what the GPU writes (Medium)

- **Status:** Fixed 2026-12-23. **Choice made: HLG with a look or log is blocked, with the reason.** With the HLG codec the LUT modes are off, and the plan is No LUT whatever the setting says. The LUT tool greys out 'Look in clip' and 'Log in clip' and shows 'Not with HLG'. Settings > LUT use greys them out with 'HDR (HLG) clips are recorded as the camera gives them: no look or log with HLG'. The encoder's surface is created with EGL_GL_COLORSPACE_BT2020_HLG_EXT where `EGL_EXT_gl_colorspace_bt2020_hlg` exists (`FramePipeline.hlgSurfaces`). Without it, HLG is greyed out ('the GPU can't tag its picture as HLG here') and the recorder records H.264 and says so.
- **Found:** 2026-12-23, review cycle 5

`ClipRecorder.kt:958-963; FramePipeline.kt:160`: The encoder surface is an EGL window with no colour space, so the encoder sees default-dataspace RGB; setVideoProfile(HLG) only sets codec, size, rate and profile. With 'No LUT' the pixels are HLG but likely tagged SDR (flat); with a look or log the pixels are Rec.709/RM Log (FROM_HLG), and an HLG tag makes HDR players expand them wrongly.

**Fix:** With HLG and no colour mode, create the encoder surface with EGL_GL_COLORSPACE_BT2020_HLG_EXT where available (else grey HLG out); with a look or log record HEVC Main10 tagged BT.709, or block the combination with a reason. **Test:** Real HLG phone: ffprobe color_transfer/color_primaries per mode: arib-std-b67/bt2020 only for 'No LUT'.

**To verify:** FormatsCapsTest.hlgNeedsAGpuThatCanTagIt. Emulator 2026-12-23: `--es codec hlg --es colour_mode look` records with colour 'none'. The LUT tool, upright and in both landscape directions, offers only No LUT with 'Not with HLG'. **Real HLG phone:** ffprobe shows arib-std-b67 / bt2020 for a 'No LUT' clip. The emulator has neither HLG10 nor the EGL extension.

### - [x] 177. 10-bit clips with a look use an 8-bit LUT texture (Low)

- **Status:** Fixed 2026-12-23. On OpenGL ES 3 with 10-bit surfaces the LUT is uploaded as GL_RGB10_A2 (`Lut.packed3d10`, `packedTiled10`); 8-bit clips and OpenGL ES 2 keep RGBA8.
- **Found:** 2026-12-23, review cycle 5

`FramePipeline.kt:39-40, 402-403, 412`: The 3D table (and the tiled path) is uploaded as RGBA8, so for HEVC10/HLG with 'Look recorded' every node is rounded to 1/255 (about ±2 codes at 10 bits), against the class comment, showing as hue wobble in slow gradients.

**Fix:** With 10-bit surfaces on ES3, upload GL_RGBA16F (filterable in ES3) or RGB10_A2; keep RGBA8 for 8-bit and ES2. **Test:** Self-test colour with a smooth 65-point table on a 10-bit pipeline: largest error against Lut.sample under 1/1023.

**To verify:** LoaderAndTableTest.tenBitTablesKeepEveryNodeWithinHalfACode (a smooth 65-point table: every packed node within 1/1023 of its value, where 8 bits would be off by more). **Real 10-bit phone:** how the GPU filters the 10-bit texture. The emulator gives 8-bit surfaces, so it never takes this path.

### - [x] 178. A full-size still read back on the GL thread may hold up recording frames (Low)

- **Status:** Fixed 2026-12-23. On OpenGL ES 3 the still is read through a pixel buffer object: glReadPixels into it returns at once, and the copy out happens in a later GL task. The shader flips the picture (no row flip on the CPU), and the bitmap is made on the still thread.
- **Found:** 2026-12-23, review cycle 5

`FramePipeline.kt:248-283; Stills.kt:52`: On rm-gl, which feeds the encoders, a still does a draw, a blocking glReadPixels of w*h*4 bytes, a CPU row flip and a Bitmap copy; a 4K still during a 4K30 take stalls an estimated 50-150 ms (2-4 frames), dropping frames once the camera queue fills.

**Fix:** While recording, read through a PBO (ES3, async) or an ImageReader target and do the copy on rm-still; flip in the shader instead of on the CPU. **Test:** 10 s take with three 4K stills: frames in the file vs duration × fps, and the GL frame timing log, before and after.

**To verify:** emulator 2026-12-23, 10 s takes at 24 fps (the emulator camera delivers about 16): with no stills 159 frames, with three JPEG stills 159 frames; grab 16-21 ms each in the log. **Real phone:** a 4K still during a 4K take.

## Review cycle 6 findings in full

### - [x] 187. 10-bit and HLG codecs are offered and recorded even when the GPU only gives 8-bit surfaces; an HLG surface EGL refuses leaves no working recorder (Medium)

- **Status:** Fixed 2026-12-23. FramePipeline probes once at GL start whether a recordable 10-bit config exists (`tenBitAvailable`) and logs it. Settings greys out HEVC 10-bit and HLG without it ('the GPU has no 10-bit surfaces to record from here'). The recorder's choice uses the pipeline's real surfaces (`surfaces10`) and falls back to H.264 with a message giving the reason. If the HLG-tagged surface is refused, the recorder prepares once more as H.264 and says so.
- **Found:** 2026-12-23, review cycle 6

`Formats.kt:56-73; ClipRecorder.kt:448, 470-471; FramePipeline.kt:198, 382-397, 406-415`: Without a recordable RGBA1010102 config initGl falls back to 8-bit (surfaces10 = false; the emulator logs '8-bit surfaces'), but videoCodecs, choose and codecFor ignore it: HEVC 10-bit records Main10 from 8-bit output (banding, notes say 10-bit), and HLG creates a BT2020_HLG surface on an 8-bit config, which is 8-bit HLG or fails, making build() report 'could not be prepared' and every press 'isn't ready' with no fallback.

**Fix:** Probe once in initGl whether a recordable 10-bit config exists and publish it; grey out HEVC 10-bit and HLG with the reason and fall back with a message; if the HLG addTarget fails, retry once untagged with H.264 and say so. **Test:** FormatsCapsTest: with 10-bit surfaces false, HEVC 10-bit and HLG unavailable and choose falls back; emulator (8-bit): --es codec hevc10 gives the message and an 8-bit codec.

**To verify:** FormatsCapsTest.tenBitCodecsNeedTenBitSurfaces (fails with the rule removed, checked 2026-12-23). Emulator 2026-12-23: 'GL ready: ... 8-bit surfaces, 10-bit recordable not available, HLG surface tag not available'. `--es codec hevc10` recorded H.264 with the message; the reason shown there is the size one, because the emulator's HEVC encoder stops at 512x512. **Real phone:** a GPU without 10-bit configs, and the HLG surface retry.

## Review cycle 7 findings in full

### - [x] 198. A 4K still's 33 MB copy-out is still allocated and copied on the GL thread during a take (Low)

- **Status:** Fixed 2026-12-23. `grab()` allocates the copy's memory on the still thread before it posts to the GL thread. The GL thread copies out of the mapped pixel buffer in 2 MB slices, one task each, so frames are drawn between them; the buffer is unmapped after the last slice and on any error. `grab()` waits up to 4 s (2 s for the GPU, then the slices).
- **Found:** 2026-12-23, review cycle 7

`FramePipeline.kt:398, 402-409`: After the fence signals, finishPboRead on rm-gl does allocateDirect(w*h*4) (33 MB, zero-filled) and out.put from the mapped buffer; at 4K30 this likely exceeds the 33 ms frame interval, dropping a frame or more per still. #191's row notes it but nothing tracked it; the emulator can't show it.

**Fix:** Allocate the output in grab() on the still thread and pass it in; copy in slices (e.g. 4 MB per GL task between frames, keeping the PBO mapped), unmapping after the last slice and on every error. **Test:** Log rm-gl time per slice (a few ms each); real phone: 10 s 4K30 take with three 4K stills, frames vs duration × fps match a take without stills.

**To verify:** emulator 2026-12-23: two JPEG stills during a 4 s take: 'still 960x1280 copied out in 3 slices of up to 2 MB, the longest 21 ms on the GL thread', both saved, the take saved. The longest slice is the first, which includes the map; on the emulator the map copies the pixels from the host GPU. **Real phone:** a 10 s 4K30 take with three 4K stills (17 slices each), frames against duration x fps, compared with a take without stills.

### - [x] 199. On a 10-bit pipeline, H.264 targets (proxy, the HLG retry, size fallbacks) get 10-bit EGL surfaces (Low)

- **Status:** Fixed 2026-12-23. **Choice made: on a 10-bit pipeline only 10-bit codecs, rather than a second (8-bit) EGL config.** `Formats.fallbacks`: on a 10-bit pipeline a clip falls back only to HEVC 10-bit (HLG to HEVC 10-bit), and is refused with a reason when no 10-bit codec takes it. The proxy is HEVC 10-bit there (`Formats.proxyCodec`) or left out with a note ('No proxy with 10-bit clips on this phone'). #187's HLG retry takes HEVC 10-bit on 10-bit surfaces and H.264 on 8-bit ones. The other route, an 8-bit config for 8-bit targets through EGL_KHR_no_config_context, can't even be tried on this emulator, which has no 10-bit configs.
- **Found:** 2026-12-23, review cycle 7

`FramePipeline.kt:244, 478, 484; ClipRecorder.kt:490, 505`: Every window surface uses the pipeline's one config, RGBA1010102 with HEVC 10-bit or HLG; the always-H.264 proxy, #187's H.264 retry and any H.264 fallback then feed RGBA_1010102 to an 8-bit AVC encoder, which many hardware encoders refuse or mis-colour, losing the proxy or leaving #187's fallback without a recorder. Needs a real 10-bit phone; the path is certain.

**Fix:** Use an 8-bit recordable config for 8-bit targets (EGL_KHR_no_config_context so both share the context), or refuse the H.264 fallback/proxy on a 10-bit pipeline with a message. **Test:** Real 10-bit phone: HEVC 10-bit take with proxy gives a readable proxy with right colours; the forced HLG retry records a playable H.264 clip; the log names the 8-bit config used.

**To verify:** Cycle7Test.aTenBitPipelineFeedsOnlyTenBitEncoders (fails with the 10-bit fallback rule, or the proxy rule, reverted, checked 2026-12-23). **Real 10-bit phone:** an HEVC 10-bit take with proxy gives a readable HEVC 10-bit proxy with the right colours; the forced HLG retry records HEVC 10-bit.

### - [x] 202. A JPEG XL still during a 4K take may always be refused by the 192 MB recording budget (Low)

- **Status:** Fixed 2026-12-23. **Behaviour made sensible; the measurement is real-phone only.** A JPEG XL still taken during a take, larger than 4.2 MP, is grabbed at no more than 4.2 MP, keeping its shape (`Stills.stillSize`: 2732x1536 for a 4K frame), and the message says 'smaller while recording'. That size is estimated (about 25 bytes a pixel in libjxl) to fit the 192 MB recording budget.
- **Found:** 2026-12-23, review cycle 7

`src/main/cpp/rmjxl.cc (budget while recording); Stills.kt`: libjxl keeps a float copy of the input (3840×2160×12 B ≈ 100 MB) plus coefficient planes of similar size, so the 192 MB budget tried only on the emulator's 1280x960 grabs may refuse every 4K JXL still during a take; the person just sees 'couldn't be made'.

**Fix:** Measure on a 4K phone; if refused, downscale JXL stills taken while recording or encode in tiles/streaming input, and say why in the message. **Test:** Real 4K phone: a JPEG XL still during a 4K take is saved (or downscaled with a note); log the peak budget used.

**To verify:** Cycle7Test.aJpegXlDuringATakeIsMadeSmaller (fails with the rule reverted, checked 2026-12-23). **Real 4K phone only:** a JPEG XL during a 4K take is saved, and whether a full-size one would have exceeded the budget (log the budget used). The emulator's 1280x960 stream is below the limit, so it never makes a still smaller.

## Review cycle 8 findings in full

### - [x] 205. HLG10 is asked of the camera even when the recorder can't record HLG: fallback clips get HLG pixels on an untagged surface, and the emulator crashes (Low)

- **Status:** Fixed 2026-12-23. HLG10 is asked of the camera only when an HLG clip can really be recorded: the codec is HLG, the lens and Android 13+ offer it, the camera has an HLG recording profile, and the GPU tags HLG on 10-bit surfaces and hasn't refused it. Before the pipeline is up that isn't known, so none is asked for; the first prepare asks for it and reopens (`matchRecordedCodec`) if the clip will really be HLG. After an HLG refusal with the camera still sending HLG, the screen sets the camera back to SDR before the fallback clip (`onRecordedCodecChanged`), so no clip gets HLG pixels on an untagged surface.
- **Found:** 2026-12-23, review cycle 8

`CineActivity.kt:902-903; ColourController.kt:68-71, 88; ClipRecorder.kt:452, 490-501`: dynamic_range_profile = HLG10 follows only the saved codec and l.hlg10, ignoring hlgSurfaces, surfaces10, hlgProfile and hlgSurfaceRefused, while the colour plan passes the camera's HLG picture through unchanged. After #187's refusal (or any fallback) the clip is HEVC 10-bit/H.264 untagged but holds HLG-curve pixels: flat and wrongly coloured, for every take in that run. On the emulator, a saved HLG codec with a front lens (lenses 4-6 list HLG10, no HLG surface tag) crashes the emulator at every start (docs/EMULATOR.md).

**Fix:** Ask for HLG10 only when an HLG clip can really be recorded (codec HLG, l.hlg10, API 33+, hlgProfile != null, and once known hlgSurfaces && surfaces10 && !hlgSurfaceRefused); after a refusal re-run applyLensOutputs and reopen so the fallback gets SDR. **Test:** Emulator: --es codec hlg on a front lens logs 'dynamic range 0', no HLG10 session, and the emulator stays up (crashes today); real HLG phone with the forced refusal: ffprobe of the retried clip shows bt709 and the picture isn't flat.

**To verify:** Cycle8Test.hlgIsOnlyRecordedWhereItCanBe (HLG only with an HLG lens, the HLG tag and 10-bit surfaces). Emulator 2026-12-23, the case that crashed this emulator at every start: a record test on Front UW 13mm with `--es codec hlg`. Log: 'session built from output configurations (physical lens 6, dynamic range wanted 0)', 'session configured ... dynamic range 0'; the clip recorded and the emulator stayed up. Then two cold starts with that saved (HLG codec, front lens 6): 'dynamic range 0' both times, no rebuild, the emulator up. An older build crashed it in the same state (docs/EMULATOR.md). **Real HLG phone:** with the forced refusal, ffprobe of the fallback clip shows bt709 and the picture isn't flat.

## Review cycle 9 findings in full

## Review cycle 10 findings in full

## Review cycle 11 findings in full

## Review cycle 12 findings in full

## Review cycle 13 findings in full

## Real-phone run (2026-12-23) and the 0.4.0 requests in full

### - [x] 261. No direct camera-to-encoder path: with no look needed, 10-bit HEVC and HLG could be recorded without the GL pipeline (Medium)

- **Status:** Fixed 2026-12-23 (0.5.0): a direct take: where the GPU can't record HEVC 10-bit or HLG (no 10-bit recordable surfaces, or no HLG tag) and no look or log is wanted, the take's own MediaRecorder surface becomes the camera session's extra output in place of the pipeline (the session is rebuilt when the take is prepared, without reopening the camera), and the camera feeds it only while it records (one repeating-request change at the press). HLG asks the camera for HLG10 where the lens has it. Settings > '10-bit and HLG straight from the camera' (on). What a direct take can't have: a look, a proxy, stills during the take; the clip is the camera's full frame with an orientation tag, and its frames aren't counted (no dropped-frame warning). Engine hooks (marked 'Reelmark', ATTRIBUTION.md): extra_surface_live / setExtraSurfaceLive, extra_is_direct, rebuildSessionForReelmark. To verify: Release050Test.tenBitAndHlgGoStraightFromTheCameraWhereTheGpuCant (fails with the HEVC 10-bit rule reverted, build/r16_revert.py). Emulator 2026-12-23, the path forced with H.264 (`--ez direct true`; the emulator has neither 10-bit nor HLG): 'session rebuilt for a direct take', 'extra surface fed from now' at the press (55 ms press to start), 'not fed' at the stop, the next take prepared with a new surface; the clip 1280x960 tagged to play upright (960x1280) held upright, and landscape and upright held sideways. **Real phone:** phone-test's hevc10 and hlg takes: ffprobe hevc Main 10, yuv420p10le, and for hlg arib-std-b67 / bt2020.
- **Found:** 2026-12-23, real-phone run

The camera lists the 10-bit profile maps, but the GPU gives no 10-bit surfaces, so every 10-bit take went 8-bit.

### - [x] 263. Stills during a take: HEIC and AVIF saved 1 of 3 (DNG 0 of 3) (Medium)

- **Status:** Fixed 2026-12-23: only the frame grab (10-90 ms) holds the Still tool now; encoding waits in a queue of up to three and runs on its own thread, so a slow HEIC or AVIF no longer turns the next still away; a fourth still while three wait is refused and says so. The record test waits for the queue before writing its summary. DNG during a take stays refused ('Stop recording to take a DNG'): a DNG comes from the camera's RAW stream in the photo mode (#273).
- **Found:** 2026-12-23, real-phone run

From the log: a HEIC encode took 5.4 s and an AVIF 5.2 s on the test phone; the next stills came while the first was still encoding and were dropped (no failure counted). DNG was refused during the take, as designed.

### - [x] 266. In landscape the controls overlap near the record button (Low)

- **Status:** Fixed 2026-12-23: the record button has the two middle slots of the landscape rail and is never taller than they are (CineActivity.landscapeRecordSize).
- **Found:** 2026-12-23, the person's request

The button was 1.5 slots tall in one slot, so it pressed on the tools above and below on a 1080x2340 screen.

### - [x] 268. The Android back gesture doesn't work (Medium)

- **Status:** Fixed 2026-12-23: back is delivered through OnBackInvokedCallback on Android 13 and later (the manifest opts in; newer Android may not call onBackPressed at all) and keeps onBackPressed for Android 11-12. It closes the slate, then a Settings page, then leaves Media or Settings for the camera, then closes the open panel, and only then leaves the app.
- **Found:** 2026-12-23, the person's request

### - [x] 270. Tap to focus and tap-and-hold aren't visible; what they do should be a setting

- **Status:** Fixed 2026-12-23: a tap draws a focus marker where the finger touched (its colour follows the focus); a long press locks focus and exposure and shows 'AE/AF lock' on the picture until a tap or another long press releases it. Settings: 'Touch on the picture' (on/off), 'A tap on the picture' (Nothing / Focus there / Focus and expose there), 'A long press on the picture' (Nothing / AE/AF lock). Without a tap, continuous autofocus follows the subject. Two engine changes (marked 'Reelmark', ATTRIBUTION.md): the app can take a touch for itself, and a tap may focus without metering.
- **Found:** 2026-12-23, the person's request

### - [x] 272. More focus-peaking colours; UI customisation: accent colour, readouts shown, grid types, overlay opacity, histogram style, left-handed layout

- **Status:** Fixed 2026-12-23: peaking in ten colours (white, red, green, blue, yellow, cyan, magenta, orange, the accent, black); a Settings section SCREEN: Accent colour (amber, coral, lime, cyan, blue, violet, white; the text on it dark or white by brightness), Overlay opacity (40-100%), Histogram (colour, brightness, outlines), Readouts shown (all seven, exposure, minimal; a hidden cell takes no room and has no TalkBack node), Left-handed (sideways, the screen laid out mirrored, the controls on the left); grids: thirds, 4x4, golden, diagonal, cross, dot. Changing the accent or the opacity rebuilds the screen.
- **Found:** 2026-12-23, the person's request

### - [x] 273. A photo mode and a video mode: full manual, RAW/JPEG/RAW+JPEG, bracketing, timer, burst, long exposure, interval, aspect ratios, photo-sized output; 4K/60/slow motion and timelapse video

- **Status:** Fixed 2026-12-23 (0.5.0): the Photo mode and the video extras, one row each: #276-#285 (Photo), #286 slow motion, #287 timelapse; 4K and 60 fps were done in 0.4.0 (#262). To verify: the rows named.
- **Found:** 2026-12-23, the person's request

### - [ ] 275. The camera screen sends accessibility content-change events about twice a second while the camera runs, so uiautomator can't dump it after the first seconds (Low)

- **Status:** Open: two of the causes are fixed (the bars announce only a real change; the storage card's description changes once a minute, not every second); a plain View and the preview's FrameLayout still report a subtree change about once a second. To find: which view's change it is.
- **Found:** 2026-12-23, 0.4.0 work

Found while checking 0.4.0 on the emulator: `uiautomator dump` answers 'could not get idle state' a few seconds after the start (it works in the first second); `uiautomator events` shows TYPE_WINDOW_CONTENT_CHANGED from android.view.View and android.widget.FrameLayout about once a second.

## 0.5.0 requests in full

### - [x] 277. Photo: full manual control (ISO, shutter, white balance in Kelvin, manual focus, EV)

- **Status:** Fixed 2026-12-23: the readouts and rulers of Video work in Photo; the shutter ruler runs from 30 s to 1/16000 within the lens (no longer one frame at most in Photo); the frame-rate readout shows exposure compensation (EV) and opens its ruler. To verify: emulator 2026-12-23: the EV readout and ruler (screenshots); the emulator's lens stops at 0.3 s. **Real phone:** a 1 s and longer manual exposure.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 278. Photo: JPEG, RAW (DNG), RAW + JPEG and the other still formats; the DNG from RAW16 with the camera's black/white levels, colour matrices and orientation (the test phone saved 0 of 3 DNGs, #263)

- **Status:** Fixed 2026-12-23: Reelmark's own DngWriter (uncompressed CFA DNG 1.4 from the RAW16 rows): this frame's dynamic black and white levels (else the camera's pattern), ColorMatrix1/2, ForwardMatrix1/2, CameraCalibration1/2, the illuminants, the as-shot neutral (green scaled to 1), the engine's EXIF orientation, exposure, ISO, aperture, focal length, the active area and the shape's crop as DefaultCrop; HEIC, AVIF, PNG, WebP and JPEG XL from the camera's JPEG (cropped to the shape where needed). To verify: Release050Test.theDngCarriesTheCamerasLevelsMatricesAndOrientation, dngOrientationFollowsTheTurnAndTheMirror. Emulator 2026-12-23: RAW, RAW + JPEG (2 files), a 1280x960 DNG developed by build/r16_dngcheck.py: upright, right colours; the emulator reported a neutral point of 1023/1023/1023, now scaled. **Real phone:** the DNG in a RAW editor.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 279. Photo: exposure bracketing, and HDR by exposure fusion of 3-6 frames

- **Status:** Fixed 2026-12-23: brackets of 3, 5 or 7 frames 0.7-2 EV apart, HDR of 3-6 (an even count takes one more darker frame; engine change, ATTRIBUTION.md); HDR fuses them in bands (ExposureFusion, two bands: the broad brightness blended with smooth weights, the detail with each pixel's own), optionally keeping the frames. The first, single-band fusion (as in the person's other app) left a bright halo around the emulator scene's TV; two bands remove it (build/r16_hdrproto.py tried the variants on the same four frames). To verify: Release050Test.bracketsTakeExactlyTheFramesAskedFor, exposureFusionTakesEachPartFromTheFrameExposedBestThere, exposureFusionLeavesNoHaloAroundAHighContrastObject (each fails with its rule reverted, build/r16_revert.py). Emulator 2026-12-23: a bracket of 3 saved, an HDR of exactly 4 exposures fused in 341 ms. **Real phone:** the fusion time at 12 MP; frames aren't aligned, so hand-held HDR may ghost.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 285. Photo presets ('Night photo', 'Landscape RAW', 'Portrait' and so on)

- **Status:** Fixed 2026-12-23: Night photo (HDR of 5, 2 s timer), Landscape RAW (RAW + JPEG, 3:2, 2 s timer), Portrait, Action burst, Light trails, Smooth water; each preset holds its mode and loading it switches to it; an upgrade adds the photo set once (deleted video presets stay deleted). To verify: Release050Test.photoPresetsShipWithTheirModeAndComeOnceOnUpgrade (fails with every shipped preset re-added, build/r16_revert.py).
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 286. Slow motion: 120/240 fps through a constrained high-speed session where the phone offers it (re-opens #162)

- **Status:** Fixed 2026-12-23: the lens's high-speed rates are offered on the frame-rate ruler again; such a take is a direct take (#261) whose encoder surface is the recording output of the high-speed session (engine change, ATTRIBUTION.md), captured at 120/240 and played at 30 or 24 fps (slowed) or its own rate (Settings > Slow motion plays at); no sound when slowed. To verify: Release050Test.slowMotionAndTimelapseRates; the emulator lists no high-speed rates, so only the direct-take path is shown there (#261's run). **Real phone:** phone-test's slowmo120 and slowmo240 takes.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 287. Timelapse video

- **Status:** Fixed 2026-12-23: a frame every 0.5-30 s played at the frame rate, through the pipeline (so looks still apply), no sound; chosen in the frame-rate panel or Settings. To verify: Release050Test.slowMotionAndTimelapseRates; emulator 2026-12-23: a 6 s take with a frame every 0.5 s gave a 500 ms clip (12 frames at 24 fps).
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 288. Camera modes A / P / M / C1 / C2 from the person's other app (ISO or shutter by hand: M; all automatic: A; C1/C2 keep settings)

- **Status:** Fixed 2026-12-23: the Exposure panel's second row: A (everything automatic), P (auto exposure, the rest kept), M (manual exposure at what the camera measures), C1, C2, Save C1, Save C2; the lit one follows what is set by hand. In Reelmark a manual ISO is a manual exposure (the camera's AE is all or nothing), so ISO by hand gives M. To verify: Release050Test.exposureModesFollowWhatIsSetByHand; emulator 2026-12-23: the row (screenshot).
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 289. More tap and long-press actions (shutter, hide the controls, exposure up/down by half stops; focus, reset), a settable hold time (250-1500 ms) with the lock shown at the marker, and a clean screen

- **Status:** Fixed 2026-12-23: Settings > A tap / A long press offer them; the long press is timed by Settings > Long press takes; 'Hide or show the controls' leaves the picture, the button and the tabs; the AE/AF lock label sits at the marker (0.4.0). To verify: Release050Test.theNewTapAndLongPressActions. **Not run by hand on the emulator**; a real phone by hand.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 290. Volume keys: shutter, zoom, exposure, ISO, focus

- **Status:** Fixed 2026-12-23: Settings > Volume keys: nothing, the phone's volume (default), record / take a picture, zoom, exposure, ISO, focus (up +1, down -1, held repeats); the old record toggle carries over. To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine. **Real phone:** the keys by hand.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 292. Sound input choice: auto, built-in, camcorder, unprocessed, voice

- **Status:** Fixed 2026-12-23: Settings > Input adds Automatic and Voice (noise and echo reduced). **Real phone:** each input recorded.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 293. 20 accent swatches and the phone's own colour

- **Status:** Fixed 2026-12-23: Settings > Accent colour: Reelmark's 7 and the 17 colours of the person's other app, and 'The phone's own colour' (Android 12+ wallpaper accent). To verify: the list in Settings; not screenshotted this round.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 294. Monitoring from the person's other apps: a 120 Hz level, grids and frame shapes

- **Status:** Fixed 2026-12-23: the level's sensor at 120 Hz; frame guides add 16:9 and 3:2 (2.39, 1.85, 4:3, 1:1, 9:16 were there); thirds, 4x4, golden, diagonals and centre grids, three histogram styles, zebras with a level and false colour were there (0.4.0 and before). Open parts: #298.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [ ] 297. Track mode for VFX: video with the phone's motion (poses CSV) and the lens intrinsics (JSON)

- **Status:** Open: not built this round.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [ ] 298. Noise-robust focus peaking (blur, Laplacian, noise floor) with adjustable sensitivity, from the person's other app

- **Status:** Open: Reelmark's peaking is the engine's, with ten colours and two styles but no sensitivity; needs Reelmark's own edge filter.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [ ] 299. Fractional rates 23.976 and 29.97 (timestamps rewritten), and VP9 in WebM

- **Status:** Open: MediaRecorder takes whole frame rates only and Reelmark records MP4; both need a muxer of Reelmark's own.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [ ] 300. Preview layouts (between bars, full screen, full screen with surroundings) and modern / retro styles

- **Status:** Open: not built this round.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [ ] 301. Colour profiles through the camera's tone curve (Standard, Flat, Log low, Log, Log strong) with a matching view LUT

- **Status:** Open: RM Log (camera curve or GPU) and Flat exist as picture styles (#274); the low and strong log variants and their view LUTs are not built.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [ ] 302. Photos aren't listed in Media (Low)

- **Status:** Open: photos go to Pictures/Reelmark and show in the phone's gallery; Media lists clips only.
- **Found:** 2026-12-23, 0.5.0 work

### - [ ] 303. The published 0.4.0 commit names the test phone's GPU family in the issue list and one code comment (Low)

- **Status:** Open: both are fixed in the files now; whether to rewrite the published history is the person's decision.
- **Found:** 2026-12-23, 0.5.0 work

## 0.5.1: the person's feedback and real-phone run 2 in full

### - [x] 304. Recordings came out black (High)

- **Status:** Fixed 2026-12-23 (0.5.1) with #314: the person confirmed a low shutter and ISO; run 2's log shows an AE/AF lock from a long press that stayed on across restarts (#314). To verify: #314's checks.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 305. Held sideways with auto-rotate on, the landscape clip still looks cropped as before; vertical is much better now (High)

- **Status:** Fixed 2026-12-23 (0.5.1), to be confirmed on the test phone (#316): held sideways the clip is the whole picture of its shape. On the emulator 2026-12-23 (build/r17_takes.py): held sideways by the motion sensor, as if sideways (`--ei test_orientation 90`) and turned by the new rotate button (#313) with the phone upright, each a 1280x720 clip showing 100% of the width of the 1280x960 stream (75% of its 4:3 height: a 16:9 clip of a 4:3 sensor). Run 2 recorded no take held sideways: the crops it logged are #316's. phone-test now records landscape-sideways and landscape-sideways-4k takes (their JSON gives 'held', view_w and view_h). **Test phone:** those takes show view_w 1.0; if the clip still looks cropped by hand, this reopens with that clip.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 306. Overlapping controls; a phone-test screenshot step of Reelmark's own screens upright and both landscape ways, panels open, into the archive only

- **Status:** Fixed 2026-12-23 (0.5.1): a debug screen tour (`--es screen_tour <tag>`) shows 17 screens in turn (Video idle, frame rate, exposure, monitoring tools, LUT, recording, the slate, Media, Settings' three panels, Photo, drive, format, timer, controls hidden) and saves a screenshot of each in the app's own files folder; phone-test.sh runs it with the screen rotation forced to 0, 1 and 3 (given back after) and pulls the PNGs into the run's archive (screens/), never into the repository. The emulator tour 2026-12-23 (build/r17_tour.py: upright and both landscape directions, at 2160x3840 and 1080x2340) found and fixed: sideways the panel column showed at most two of its parts, so the timelapse row, the A/P/M row and a bracket's counts were missing; Settings' Video panel was empty (a 0.5.1 slip, #309). **Test phone:** the archive's screens/.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 310. The back gesture works only on the second try (Medium)

- **Status:** Fixed 2026-12-23 (0.5.1), real-phone only: the navigation bar was hidden (immersive): the first swipe from the edge only brought it back. It stays shown now (Settings > Camera and screen > Hide the phone's navigation bar, off), and 0.5.0's 'Back twice to leave' is off by default. **Test phone:** one back gesture from the camera screen leaves; from Media or Settings it goes to the camera.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 311. A hide/show button for the controls, and auto-hide while recording, so the controls aren't over the picture all the time

- **Status:** Fixed 2026-12-23 (0.5.1): an eye button on the picture hides or shows the readouts, tools, histogram and storage card (the record button, the round buttons and the tabs stay); Settings > Hide the controls while recording (on): a take hides them and its end brings them back, the timecode and the meters staying. To verify: the tour's recording and controls-hidden screens.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 312. Pause and resume during a recording: one clip, the timecode going on from where it stopped, the proxy and notes in step

- **Status:** Fixed 2026-12-23 (0.5.1): while recording, a pause button beside the record button pauses the clip and its proxy together (MediaRecorder.pause) and goes on in the same clip; the timecode and the take's length leave the pauses out; the notes are the take's; no pause in a timelapse. To verify: Release051Test.aPausedTakeKeepsCountingFromWhereItStopped (fails with the pauses counted, build/r17_revert.py); emulator 2026-12-23: a 6 s take with a 2 s pause (`--el pause_ms 2000`) gave one clip of 3.96 s and a timecode of 3.985 s. **Test phone:** a paused take with a proxy.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 313. A rotate button for people who keep the system's auto-rotate off: Reelmark turns between upright and landscape (both ways) by itself, and the recording follows

- **Status:** Fixed 2026-12-23 (0.5.1): a rotate button on the picture cycles follow the phone, upright, landscape, landscape the other way (shown on the button), requests that orientation, and the clip's shape and turn follow it. To verify: Release051Test.theRotateButtonTurnsTheScreenAndTheClip (fails with the sensor first, build/r17_revert.py); emulator 2026-12-23: `--ei rotate_to 1` with the phone upright: the screen landscape, a 1280x720 landscape clip of the whole width.
- **Found:** 2026-12-23, the person (using 0.4.0 on the test phone)

### - [x] 316. Run 2's log: 'clip 1920x1080 (landscape), 25% of the 3840x2160 stream' and 'clip 2160x1214 (landscape), 32% of the 3840x2160 stream': a landscape clip uses only a quarter to a third of the picture (High)

- **Status:** Fixed 2026-12-23 (0.5.1): both lines are from the landscape-while-upright take (Settings > Clip shape > Always landscape with the phone upright), whose 16:9 clip is the full width of the upright picture and a third of its height by its nature; the 25% was a pixel count: 1920x1080 is that part scaled down from 2160x1214. The log now names the field of view and the scale apart ('clip 1280x720 (landscape, held sideways): 100% of the width and 75% of the height of the 1280x960 stream'), and every record test's JSON gives 'held', view_w and view_h. Held sideways (the motion sensor, auto-rotate or the rotate button) the clip is the whole picture: #305. To verify: Release051Test.sidewaysClipsShowTheWholePicture; emulator 2026-12-23 as #305. **Test phone:** run 3's landscape-sideways takes.
- **Found:** 2026-12-23, real-phone run 2

## 0.5.2: real-phone run 3 in full

Run 3 tested 0.5.0 on the test phone (docs/phone-runs/2026-12-23-phone-run3, git-ignored: every take's and photo's JSON, the Reelmark log, ffprobe of every clip, cold starts, the by-hand result). Its findings, most important first, as the person listed them:

### - [x] 318. HEVC 10-bit straight from the camera held 8-bit pictures: the file is HEVC Main 10, but ffprobe reads yuvj420p and the log says 'dynamic range 0': the camera was never asked for a 10-bit output (High)

- **Status:** Fixed 2026-12-23 (0.5.2): a direct 10-bit take asks the camera for its recommended 10-bit dynamic range profile (REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE, read per lens in LensCaps, Android 14+) where it is HLG10, HDR10 or HDR10+ and the lens lists it, else the first of those the lens lists (TakeKind.directRange); Dolby Vision profiles are left out, as Android's HEVC encoder doesn't write their metadata. A lens with no 10-bit output records HEVC 8-bit and says why in the camera's terms (Formats.chooseDirect), and an encoder that can't take the 10-bit clip leaves the camera at 8 bits. The log line 'session rebuilt for a direct take ... dynamic range N' names the profile. Camera2 gives 10 bits only through those HDR profiles, so a 10-bit clip straight from the camera carries the profile's HDR tags (HLG or PQ). To verify: Release052Test.aDirectTenBitTakeAsksTheCameraForItsRecommendedProfile (fails with the rule reverted, build/r18_revert.py). **Test phone only** (no emulator lens that records gives 10 bits): phone-test's 'PASS hevc10: pix_fmt yuv420p10le'.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 319. HLG straight from the camera was refused with 'can't record HLG ... (the GPU has no 10-bit surfaces)', though a direct take has no GPU in its way (Medium)

- **Status:** Fixed 2026-12-23 (0.5.2): the direct route required the camera's HLG recording profile (CamcorderProfile), which the test phone doesn't list, and the message named the GPU because the reason was worked out with the pipeline's values. A direct take now needs only the lens's HLG10 (Android 13+): the camera is asked for HLG10, and without an HLG recording profile the recorder takes HEVC Main 10, the HLG / BT.2020 data space coming with each frame from the camera. A direct take's reasons are the camera's and the encoder's (Formats.directCodecs, whyDirect); Settings offers HEVC 10-bit and HLG where the direct route can record them, saying 'straight from the camera'. To verify: Release052Test.hlgGoesStraightFromTheCameraWhereTheLensGivesHlg10 (fails with the GPU's limits applied, build/r18_revert.py). **Test phone only:** 'PASS hlg: pix_fmt yuv420p10le, transfer arib-std-b67, primaries bt2020'.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 320. Slow motion: 'slowmo120' and 'slowmo240' recorded 60 fps (ffprobe about 59.3 fps, log 'high speed false') on a lens that lists constrained high-speed video (Medium)

- **Status:** Fixed 2026-12-23 (0.5.2): the start-up check (LensLimits.clampToLens) brought the stored 120 or 240 down to the lens's highest normal rate before the camera opened, as it knew only the normal ranges; it now keeps a rate the lens lists as high speed (LensLimits.fpsFor), so the engine opens a constrained high-speed session, which records straight to the encoder (#286). The file is written to play slowed: Settings > Slow motion plays at (30 by default: 240 fps plays 8x slower, the recorder stretching the take), or at its own rate (for an editor to slow down); no sound when slowed. To verify: Release052Test.aHighSpeedRateSurvivesTheStartUpCheck (fails with the rule reverted, build/r18_revert.py). **Test phone only** (no emulator lens lists high speed): 'PASS slowmo240: about 960 frames for 4 s', playing at 30.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 321. Timelapse kept every camera frame and squeezed them: a 10 s take at one frame per 0.5 s gave 235 frames in 0.82 s (about 287 fps) (High)

- **Status:** Fixed 2026-12-23 (0.5.2): the test phone's recorder ignored its own frame dropping (MediaRecorder's capture rate) but still squeezed the time; the emulator's dropped them. The GPU pipeline now draws one camera frame per interval for each encoder target and stamps the kept frames 1/fps apart (TakeKind.lapseKeep, FramePipeline.Target.stamp), and the recorder takes them at the frame rate (TakeKind.recorderCaptureRate), so no recorder's own time-lapse is relied on; a timelapse never goes straight from the camera, and its pause holds the pipeline's frames and clock instead of pausing the recorder. To verify: Release052Test.aTimelapseKeepsOneFrameAnInterval (fails with either rule reverted, build/r18_revert.py). Emulator 2026-12-23 (build/r18_lapse.py): a 10 s take at 0.5 s gave 20 frames in 0.833 s at 24.0 fps. **Test phone:** 'PASS timelapse: about 20 frames, 0.8 s'.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 322. HDR saved nothing and the test waited 60 s ('drive hdr ... saved 0') (High)

- **Status:** Fixed 2026-12-23 (0.5.2): not a hang: the fusion of four 4624x3472 frames was still running when the test stopped waiting and closed the app (no 'saved' or 'failed' line). It was slow: three exp() a pixel and frame, the grid interpolated six times a pixel and frame, one boxed function call per grid sample, and the frames decoded in 128-row bands, each decode skipping down from the top. Now the well-exposedness comes from a 256-entry table, the grid is interpolated once a row, the samples are read from arrays through a non-boxing interface, the bands are about 450 rows (32 MB for the frames together, HdrRules) and each band's rows are fused on up to six threads; each phase is timed in the log ('HDR: N exposures of WxH fused in N ms (small copies, grid, band decode, fusion on N threads, upright)'). The photo test waits up to 180 s, phone-test up to 200 s. To verify: Release052Test.theFasterHdrFusionGivesTheSamePicture (the new fusion within one level of the old one on every pixel). Emulator 2026-12-23, the debug build, `--es bench hdr` (four 4624x3472 frames): 5.6 s with the first changes, 3.6 s with the samples unboxed (the grid 1954 ms to 220 ms). **Test phone:** an HDR of 4 saved, its time in the log.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 323. HEIC far too slow on the test phone: a 4032x2268 HEIC photo failed after 54 s ('the encoder took too long'); HEIC stills during a take took 12-14 s each (2 of 3 saved; AVIF the same) (Medium)

- **Status:** Fixed 2026-12-23 (0.5.2): StillWriter takes Android's own HEIC image encoder where the phone has one (it tiles the picture itself), else a hardware HEVC or AV1 encoder (before, whatever createEncoderByType gave), with constant quality where the encoder offers it and a frame rate of one per tile (a rate of 1 can make an encoder pace itself); the luma is copied a row at a time; the encoder's name and its times are logged ('HEIC WxH by <encoder> ... in N ms (set-up, encode, mux)'). Each HEIC and AVIF encode's milliseconds per megapixel are kept for this version of the app (StillSpeed): past 400 ms per MP (about 5 s for 12 MP), or an encode stopped at 20 s, the format is greyed out in Settings and in the Photo format chips with the reason ('too slow on this phone (about N s for a 12 MP picture)'), and a picture or still already set to it is saved as JPEG with a note. The still encoder thread is no longer at the lowest priority. To verify: Release052Test.aStillFormatTooSlowHereIsGreyedOutWithTheReason (fails with the speed ignored, build/r18_revert.py). Emulator 2026-12-23 (`--es bench heic` and `avif`, the emulator's software encoders): HEIC 4032x2268 in 1.9 s (211 ms per MP), 1920x1080 in 0.36 s; AVIF 2.5 s and 0.32 s. **Test phone only:** which encoder it takes and its time; if HEIC stays slow there, it is greyed out with the time measured.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 325. Cold start about 1.2 s on the test phone (TotalTime 1209-1326 ms) (Medium)

- **Status:** Fixed 2026-12-23 (0.5.2) in what Reelmark's own start does: the start is traced in the log ('start to first frame: process to onCreate N ms, super, theme N, settings read N, ..., layout and first draw N; N ms after onCreate began'). On the emulator the debug build (the one the phone run measured: test hooks, not optimised) spent its own time mostly on the lens list (60-110 ms, now read on its own thread from the first moment of onCreate and waited for 1-7 ms) and on bringing the settings up to date at every start (about 50 ms, now once per version). Emulator 2026-12-23, median of 5 cold starts (build/r18_coldstart.py): debug 0.5.1 701 ms, 0.5.2 617-641 ms; release 0.5.1 350 ms, 0.5.2 386 ms (no real change: one start of 569 ms; the release build's own work up to the first frame is about 100 ms, the rest is Android starting the process and showing the window). phone-test now measures the release build too (its second APK argument, else downloaded) and keeps the start trace in coldstart.txt. To verify: phone-test's coldstart.txt, debug and release, with the trace. **Test phone only:** where its 1.2 s goes, and the release build's time.
- **Found:** 2026-12-23, real-phone run 3

### - [x] 326. The 4K clip is tagged color_primaries bt2020 while its transfer is bt709 and it is 8-bit Main (Low)

- **Status:** Fixed 2026-12-23 (0.5.2): the GPU pipeline's encoder surface carried no colour tag (an EGL window surface leaves its data space 'unknown'), and for a 4K picture the encoder picked BT.2020 by its own default. The clip's and the proxy's surfaces are now tagged BT.709 (ANativeWindow_setBuffersDataSpace right after the EGL surface is made: SurfaceTags, through Reelmark's own small native helper src/main/cpp/rmsurface.cc, NDK only; Android's Java API can't set it); HLG surfaces keep their HLG tag. Emulator 2026-12-23 (build/r18_colr.py reads the clip's colr box): a take tagged BT.709 reads primaries 1, transfer 1, matrix 1; with the test hook `--ei surface_dataspace 281149440` (BT.601 625) the same take reads primaries 5, matrix 6, so the encoder follows the surface's tag. **Test phone only:** 'PASS 4k: 8-bit, primaries bt709' (its hardware encoder at 4K).
- **Found:** 2026-12-23, real-phone run 3

## Review cycle 14 findings in full

### - [ ] 329. A RAW burst, bracket or HDR crashes the app: the RAW reader holds only 2 pictures (High)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineAppInterface.kt (no getMaxRawImages override); CameraController2.java:1097-1110, 1196, 4218; ControlPanel.kt:218-228; PhotoMode.kt:233-249`: The engine's RAW ImageReader is made with max 2 images; a bracket keeps every RAW Image open until all arrive, and a RAW burst closes each only after its DNG is written (130-170 ms), so the third frame's acquireNextImage throws IllegalStateException on the looper thread and the app crashes, for RAW or RAW+JPEG with Bracket 3/5/7, HDR 3-6 or Burst 5-30.

**Fix:** Override getMaxRawImages to cover the largest RAW group allowed (bounded by memory), or refuse RAW for burst and large brackets in a pure rule used by the Format chips and Settings, saying why. **Test:** Unit test of the rule; emulator RAW+JPEG Bracket 3 saves 3 DNG + 3 JPEG with no crash, a RAW burst is refused or saved.

### - [ ] 330. With RAW chosen, a lens without RAW saves nothing and gives no message (High)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`PhotoMode.kt:205; ControlPanel.kt:218-228; SettingsScreen.kt:207`: RAW chosen on the main lens, then switch to the front or ultra-wide (no RAW): only a JPEG arrives, onJpeg drops it because RAW isn't a processed format, no RAW callback comes, and every picture is silently lost; loading 'Landscape RAW' on such a lens does the same.

**Fix:** Work out the effective format from the lens (RAW-only → JPEG with a one-time note; RAW+JPEG keeps the JPEG), or save the JPEG when the session has no RAW stream. **Test:** Unit test of effectiveFormat(format, lensRaw); emulator: RAW chosen on a lens without RAW (or a hook clearing caps.raw), one press saves a JPEG and says why.

### - [ ] 331. After direct takes, the Photo session keeps the released encoder surface: dead preview or a crashing shutter (High)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:150-153, 1768, 1831-1840; CameraController2.java:5731-5733, 5769-5778, 6679-6694`: modeChanged resets the direct flags but extra_video_surface still holds the direct take's MediaRecorder surface, which unprepare releases; the Photo session is then built with it and without the JPEG reader: either 'Surface was abandoned' (dead preview) or the still request targets a reader not in the session and the uncaught IllegalArgumentException crashes the app. Happens after HEVC 10-bit on the test phone or slow motion, then Photo + JPEG; persists across activity restarts in the process.

**Fix:** Whenever the direct route is left (mode change, leaveDirect, onPause, onDestroy) clear extra_video_surface if it isn't the pipeline's input, reset the direct flags and dynamic_range_profile; or have withdrawPipelineSurface clear any foreign surface. **Test:** Emulator --ez direct true take, then Photo + JPEG: a JPEG is saved and the session has no extra surface; a unit rule for which extra surface a Photo session may carry.

### - [ ] 332. A reopen or new screen after a direct take uses the released encoder surface and stale direct flags (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:143, 296-315, 944, 1414, 2195; Preview.java:7268-7273; CameraController2.java:5606`: publishPipelineSurface returns while directNow; onPause and applyLensOutputs release the direct recorder while extra_video_surface still points at it, so the next open fails ('preview did not start') for up to 30 s; the static extra_is_direct/extra_surface_live are never reset in onCreate, so a rebuilt non-direct screen records takes with no frames.

**Fix:** In onPause/onDestroy while direct clear extra_video_surface and restore the pipeline flags; publish the pipeline surface even while direct; reset the statics in onCreate. **Test:** Emulator --ez direct true: take, Home and back, lens tap: no 'Surface was abandoned', the next take records; unit test that a new screen starts with extra_surface_live true.

### - [ ] 333. During a direct take held upright the screen switches to a landscape 16:9 box (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:1655-1656, 1963, 3224-3260`: recordingVertical = height > width, but a direct spec is always landscape and turned only by its tag, so during every direct take (10-bit on the test phone, slow motion) the layout drops to the landscape box while the clip records 9:16.

**Fix:** For a direct spec use whether the tagged clip plays vertical (rotation % 180 == 90), e.g. a Spec.playsVertical used in both places. **Test:** Unit test (direct 1920x1080 turn 90 is vertical); emulator direct take upright: screenshot during the take shows the vertical box.

### - [ ] 334. A direct take's orientation is fixed when prepared: turned to the other landscape side, it plays upside down (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:322-328, 1606, 1659, 2195, 2724; ClipRecorder.kt:326-328, 768`: setOrientationHint takes the rotation at prepare; a re-prepare happens only when heldUpright or the shape changes, so a 180° turn between the landscape sides (by hand or the rotate button's 'other way' step) keeps the old tag and the clip plays upside down until the 30 s re-prepare. Pipeline takes are fine. (Found by two reviews.)

**Fix:** While direct, re-prepare on every quarter change of the effective orientation (listener and rotateNext), and refuse-then-re-prepare at the press when the rotation differs. **Test:** Pure rule 'a direct take is prepared again when its tag would change'; emulator --ez direct true, orientation 90 then 270, record: the display matrix differs by 180°.

### - [ ] 335. The Still tool during direct takes saves an old or black frame (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:1245-1247; Stills.kt:49-53; FramePipeline.grab`: While takes go straight from the camera the pipeline gets no frames, but stills.shoot only checks pipeline.isOk, so a Still saves the last frame from before the switch (possibly minutes old) or nothing, as a normal still; TakeKind's 'no stills' note isn't enforced, idle included.

**Fix:** Refuse with 'No stills with takes straight from the camera' when direct or the session doesn't feed the pipeline; grey the Still icon. **Test:** Emulator --ez direct true --ez still true: refusal logged, no file; unit test of the rule.

### - [ ] 336. A lens tap during a Photo capture, long exposure or interval run changes the app's lens but not the camera's, or mixes lenses (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:1304-1329; ControlPanel.kt:326; Preview.java:4813; PhotoMode.kt:56`: selectLens guards only recording and the chips are disabled only while recording: during a burst or long manual exposure the app's lens, saved id and request keys change while setCamera does nothing (PHASE_TAKING_PHOTO), so limits apply to the wrong camera; during a long-exposure stack the new lens's frames are added; during an interval run the capture can be cut and the run stalls. (Found by two reviews.)

**Fix:** Treat photo.busy, stills.wantRaw and isTakingPhoto as busy in selectLens (wait or refuse with a message) and grey the lens chips. **Test:** Unit test of LensTaps.select with a capturing input; emulator burst of 30 or a 30 s long exposure with a lens tap: refused or waited, readout matches the open camera.

### - [ ] 337. Phone DNGs carry no lens-shading gain map, so corners come out dark and tinted (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`DngWriter.kt:112-158; PhotoSaver.dngMeta; Camera2Settings.java:727-731`: RAW_SENSOR data has no shading correction; the engine requests the shading map but the writer drops it (no OpcodeList2/3), so every phone DNG opens with the lens's uncorrected fall-off (1-2 stops at the corners) and colour shading; the emulator's RAW has none, so it looked right. Distortion (WarpRectilinear) is also left out.

**Fix:** Write OpcodeList2 with one GainMap per Bayer plane from the capture's lens shading map (big-endian opcode lists); optionally WarpRectilinear from LENS_DISTORTION. **Test:** Unit test: a 2x2 shading map gives tag 51009 with four GainMap opcodes; phone: an evenly lit wall's DNG has corners within ~0.3 EV of the centre.

### - [ ] 338. Settings' Photo format offers formats the phone can't write, and every picture then fails (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`SettingsScreen.kt:207; ControlPanel.kt:222-228; Formats.stills`: The Photo format choice lists every format without the Formats.stills check the chips use: AVIF on Android 11-13, JPEG XL without libjxl, RAW on a lens without RAW: each picture's encode returns null and the camera's JPEG is thrown away.

**Fix:** Fill the choice from Formats.stills (with the lens's RAW and StillSpeed), greyed with the reason; as a fallback save the camera's JPEG when the encoder returns null. **Test:** Unit test of the option list for sdk 33 without AV1; emulator: AVIF greyed below Android 14, or a forced failing encoder still saves a JPEG.

### - [ ] 339. Sideways, an open panel covers the pause button during a take; a tap there changes a setting (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:774-779, 1997-1999, 2748, 3315-3318`: On a 20:9 phone sideways the pause button (colL-50..colL-10 dp) lies wholly inside the panel column, which is added later and drawn over it; a take's auto-hide doesn't close the panel, so after setting ISO and pressing record the pause button is hidden and a tap there moves a chip or ruler mid-take.

**Fix:** Close the panel when a take hides the controls and/or move the pause button out of the panel column; keep the round buttons above panels. **Test:** Screen tour 'recording' sideways with a panel open before the press: pause visible and not intersecting the panel; a pure layout check at 2340x1080 and 3840x2160.

### - [ ] 340. One slow HEIC or AVIF encode, such as a still during a take, greys the format out for Photo too, and it's never measured again (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`StillWriter.kt:43-48, 63; Stills.kt:101, 208-222`: Every HEIC/AVIF time (in-take ones with the encoder busy, 12-14 s on the test phone) overwrites StillSpeed, which then saves JPEG instead and never measures again until the version changes; the time also includes building a MediaCodecList each still.

**Fix:** Separate in-take and photo figures, use the best or a median of the last few, allow re-measuring, leave the codec-list build out of the time. **Test:** StillSpeed unit test: a slow in-take timing leaves Photo HEIC available, one slow photo among fast ones doesn't grey it; emulator bench during a 4K take, Photo chips still offer HEIC.

### - [ ] 341. phone-test never downloads the release APK, so the release cold start never runs (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`tools/phone-test.sh:48; .github/workflows/build.yml`: The release APK is matched by '…release.apk' but CI names it reelmark-<V>.apk, so RELEASE_APK stays empty and the release cold starts (#325's proof) are skipped silently, though PHONE-TESTING says they run.

**Fix:** Match '/reelmark-[0-9.]*\.apk' (excluding the debug one) and log when no release APK is found. **Test:** The grep on the live release JSON gives …/reelmark-0.5.2.apk; a fake-adb run shows '-- release' in coldstart.txt.

### - [ ] 342. C1 and C2 never show as lit while the focus distance is a whole number (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:2887-2899`: The slot is stored as JSON text where 0.0 reads back as integer 0, so its string ('0') never equals the live value ('0.0'): with autofocus (the default) or a whole-dioptre focus, the Exposure row lights A/P/M instead of C1/C2.

**Fix:** Compare slot values as numbers per key in a pure ControlRules helper. **Test:** Unit test: a snapshot round-tripped through JSON with FOCUS_DIST 0.0 and 2.0 matches (fails with the string compare).

### - [ ] 343. Settings > Reset brings back the shipped presets the person deleted (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`Prefs.kt:179-202, 315-333`: reset() clears SHIPPED_PRESETS and migrated_version, so the next start re-adds every missing shipped preset (and forgets the HEIC/AVIF speed figures), though the dialog says presets stay.

**Fix:** Keep SHIPPED_PRESETS (and StillSpeed keys) through reset(). **Test:** Unit test: delete 'Sports 60p', reset() and migrate(): it stays deleted.

### - [ ] 344. If the long exposure's read-back fails, the frozen stack stays over the live picture (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`PhotoMode.kt:382-384; FramePipeline.kt:1007-1041`: grabStack() returning null returns before showStack(false) is posted, so the last stacked picture stays on screen in Photo and Video until the next long exposure; the camera looks frozen.

**Fix:** Hide the stack before checking the result (or in a finally). **Test:** Debug hook making grabStack return null: after the failure toast the live picture is back (stackShown false).

### - [ ] 345. Left-handed layout puts the tabs and tool rail under a side cutout or navigation bar (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:3115-3116, 3195, 3266`: Mirroring uses the full width but keeps the unmirrored insets, so with the inset on the left (rotation 3 with 3-button navigation, or a left cutout) the tabs and rail sit under it while the inset space stays empty on the right.

**Fix:** Swap the left and right insets when mirroring (or mirror within the inset area). **Test:** Unit test of the mirrored rectangles with left inset 120 (tabs start at x >= 120); emulator screenshot.

### - [ ] 346. Slow motion checks the encoder at the playback rate, not the 120/240 fps it really runs at (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:1648-1658; ClipRecorder.kt:636, 897, 1312-1313`: directCodec checks spec.fps (the 30 fps playback rate) while the encoder is fed captureRate frames a second, so an encoder that stops at 120 fps is accepted for 240 and drops frames or fails at the press.

**Fix:** Check the encoder at max(fps, captureRate) for direct and slow-motion takes. **Test:** Unit test: an encoder taking 1080p up to 120 refuses a 240 fps take played at 30.

### - [ ] 347. A direct take can build the encoder list on the UI thread at start-up (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:1731-1743; ClipRecorder.kt:1270`: prepareDirect waits for the encoder list only for 10-bit codecs, then calls directCodec which builds the list itself, so a cold start with 240 fps stored builds it on the UI thread (110-160 ms on the test phone), breaking #217/#226.

**Fix:** Wait for the encoder list for every direct take, or decide on the recorder thread. **Test:** Emulator encoder_delay_ms 3000 with --ez direct true: 'encoder list built on thread rm-codecs', never main.

### - [ ] 348. phone-test's timelapse check passes a clip that plays in real time (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`tools/phone-test.sh:270-271`: The check counts frames only (15-26), so 20 frames spread over 10 s at 2 fps would PASS.

**Fix:** Also require the duration ≤ ~1.2 s or avg_frame_rate near the take's fps. **Test:** Fake ffprobe nb_frames=20 duration=10 gives FAIL; duration 0.83 gives PASS.

### - [ ] 349. phone-test's checks.txt reports FAIL for clips the phone can't make by design (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`tools/phone-test.sh:246, 260-268`: On a lens without high-speed rates or a 10-bit profile, slowmo and hevc10/hlg takes are correctly lowered, but the checks print FAIL.

**Fix:** Read the take's JSON (fps, codec recorded, why) and print SKIP with the reason. **Test:** Fake-adb run whose slowmo JSON says fps 60 gives SKIP; fps 120 with 230 frames still FAILs.

### - [ ] 350. phone-test's cold-start step clears the phone's log, so logcat-full.txt holds only the last starts (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`tools/phone-test.sh:376, 400`: coldstart() runs adb logcat -c before each start, and logcat-full.txt is taken afterwards, losing the stills, long take and by-hand codec/HAL lines.

**Fix:** Save logcat-full before the cold-start section, or bracket starts with logcat -T. **Test:** Fake-adb log shows the full dump before the first clear.

### - [ ] 351. An interrupted phone run leaves the phone's auto-rotate off and the screen forced (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`tools/phone-test.sh:93, 322-338`: The screen tour sets accelerometer_rotation 0 and user_rotation and restores them only after the loop; Ctrl-C or a dropped USB link leaves them, and the person's Reelmark settings aren't put back either.

**Fix:** Save and restore rotation (and the prefs) in the EXIT trap. **Test:** Fake adb, SIGINT during the tour: adb.log ends with the saved accelerometer_rotation.

### - [ ] 352. Every public commit carries the person's email address (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`git commit metadata (all commits)`: The repository's git user.email is the person's address, so every commit on GitHub shows it.

**Fix:** Use the GitHub noreply address for this repository's commits (done 2026-12-23 for future commits); turn on 'Keep my email address private' and 'Block command line pushes that expose my email' on GitHub; rewriting published history is the person's decision, as with #303. **Test:** git log -1 --format=%ae on the next commit shows the noreply address.

### - [ ] 353. PHONE-TESTING says the run takes about 15 minutes; it now takes over 20 (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 14

`docs/PHONE-TESTING.md:64`: Run 3 took over 20 minutes before 0.5.1-0.5.2 added the screen tour, a longer HDR wait and release cold starts.

**Fix:** State about 25-30 minutes, or time the next run. **Test:** The next run's log span matches the doc.
