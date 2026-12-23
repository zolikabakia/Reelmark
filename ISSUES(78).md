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
| Open | 11 |
| Fixed in part | 3 |
| Fixed, not yet verified by a separate check | 64 |
| Total here | 78 |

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

## Work list

| # | Area | Finding | Status |
|---|---|---|---|
| 3 | Camera | Lens-distortion correction was not offered. Fixed 2026-12-22: "Correct lens distortion" (on by default) requests Android's distortion correction on lenses that offer it. | Fixed. To verify on a phone whose lens lists distortion correction (see 25). Re-checked 2026-12-22: present; see #47, #48. Cycle 2: not verified: needs a real phone (#25). Cycle 3 prep 2026-12-22: still needs a real phone (#25): none of the emulator's lenses lists distortion correction. Cycle 3: not verified: needs a real phone (#25). Cycle 4: not verified: needs a real phone (#25). Cycle 5: not verified: code is in (Camera2Settings sets DISTORTION_CORRECTION_MODE); needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 8: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 9: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone test gets a guided step (#221). Cycle 10: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone run will also log the mode once #231 is done. Cycle 11: not verified: code in, mode now logged; needs a phone whose lens lists distortion correction (#25). Cycle 12: not verified: code in, mode logged; needs a phone whose lens lists distortion correction (#25). Cycle 13: not verified: code in, mode logged; needs a phone whose lens lists distortion correction (#25). Real-phone run 2026-12-23 (test phone): its lenses list distortion correction; the run requested it off in all 42 sessions (the setting was off), so the picture with it on is still to see. |
| 25 | Camera | Lens correction (3) cannot be seen on the emulator: none of its lenses lists distortion correction. | Open: needs a real phone. |
| 26 | Recording | The proxy is written video first, then sound (not interleaved). Players handle it; streaming a proxy would start slower. | Open, low. |
| 65 | Speed | Overlay drawing allocates every frame and reads the preview back on the UI thread (Low). Found 2026-12-22, review cycle 1. | Fixed in part 2026-12-22: the overlay reuses its rectangles and caches the focus-assist colour filter (no allocation per frame); false colour grabs into two reused bitmaps and skips a grab while the last is still being processed. Still open: TextureView.getBitmap runs on the UI thread every 150 ms with false colour on, and settings are read per draw (cheap map lookups). To verify: gfxinfo jank with false colour and focus assist on, before and after. |
| 99 | Camera | Lens correction switched off may skew focus and metering regions (to confirm in the docs) (Low). Found 2026-12-22, review cycle 2. | Open |
| 113 | Recording | '4K' clips are upscaled from a stream of at most 1920x1440 (Medium). Found 2026-12-22, review cycle 3. | Fixed 2026-12-22: The pipeline's stream is chosen by the clip's size (LensCatalog.streamLimitFor): at least the old 1920x1440 and up to the clip's long side, so a 3840 clip gets a stream up to 3840 a side above LEGACY; LEGACY stays within 1080p. Once the camera is set up the clip size is known: it is remembered per lens and resolution and the camera is reopened once with the larger stream. When even the largest stream can't fill the clip, Reelmark says so once ('This lens gives WxH for a ... clip here: the picture is scaled up'). To verify: unit tests LensCatalogTest.fourKClipsGetAFourKStream (3840x2880 for a 4K clip, 1920x1440 for 1080p, LEGACY within 1080p) and streamFillsTheClipOrNot. Observed on the emulator 2026-12-22: the emulator only offers 720p: no reopen at start, and in portrait the log says 'clip 1280x720 is cut from 960x540 of the stream' with the message shown once. A real 4K phone is still to check. Known limit: in portrait a landscape clip is cut from the stream's short side, so 4K in portrait would need a stream of 5120 x 3840. Cycle 4: not verified: stream choice tested (fourKClipsGetAFourKStream), but no real 4K phone run; see #133, #134. Cycle 5: not verified: pipeline crops the stream to the clip shape, but only the emulator's 720p stream has been seen; needs a real 4K phone. Cycle 6: not verified: code in; needs a real 4K phone. Cycle 6: not verified: code in; needs a real 4K phone. Cycle 8: not verified: code in; needs a real 4K phone. Cycle 9: not verified: code in; needs a real 4K phone. Cycle 10: not verified: code in; needs a real 4K phone. Cycle 11: not verified: code in; needs a real 4K phone. Cycle 12: not verified: code in; needs a real 4K phone (on the main lens: #240). Cycle 13: not verified: code in; needs a real 4K phone, on the main lens. Real-phone run 2026-12-23 (test phone): every clip was 1080p (the default), so the 4K stream wasn't used (#262); the 1080p clips were cut from a 1080x608 part of the stream and scaled up (#259). |
| 133 | Recording | The 4K pipeline stream isn't checked against what the camera guarantees, and a failed 4K session comes back after every reopen (Medium). Found 2026-12-22, review cycle 4. | Fixed 2026-12-22: Above the 1080p-class default, the pipeline stream stays within the camera's largest recording size (the box LIMITED and better guarantee beside the preview: 2880x2160 of a 4:3 sensor for a 3840x2160 recorder, not 3840x2880), and sizes whose shortest frame time is too long for the frame rate are skipped. If the camera fails with a larger stream stored for a lens and resolution, that pair is marked failed, the person is told, and the camera reopens once with the standard stream (and stays on it). The engine comment says what is guaranteed. To verify: unit tests LensCatalogTest.fourKStreamStaysWithinTheRecordingSize (fails with the uncapped limit, checked 2026-12-22) and streamMustKeepUpWithTheFrameRate. The fallback after a failed 4K session needs a real 4K phone (the emulator offers only 720p, where no larger stream is used). Cycle 5: not verified: engine comment and stream cap verified by read; the fallback after a failed 4K session needs a real 4K phone. Cycle 6: not verified: fallback code in (onCameraFailed); needs a real 4K phone. Cycle 6: not verified: stream cap tests pass; the fallback after a failed 4K session needs a real 4K phone. Cycle 8: not verified: stream cap tested; the fallback needs a real 4K phone, and since #201 a device error after set-up never reaches it (#208). Cycle 9: not verified: stream cap tested and the fallback is CameraRecovery's STANDARD_STREAM step (aLargerStreamFallsBackFirst); needs a 4K phone whose larger-stream session fails. Cycle 10: not verified: fallback is CameraRecovery's STANDARD_STREAM step; needs a 4K phone whose larger-stream session fails. Cycle 11: not verified: stream cap tested; the fallback needs a 4K phone whose larger-stream session fails. Cycle 12: not verified: stream cap tested; the fallback needs a 4K phone whose larger-stream session fails. Cycle 13: not verified: stream cap tested; the fallback needs a 4K phone whose larger-stream session fails. |
| 151 | Feature | Reelmark's own log curve (RM Log) with its gamut handling and a built-in RM Log to Rec.709 LUT (plus three more looks); the camera's own log / 10-bit HDR output where offered, with the right metadata. Asked 2026-12-22. | Fixed in part 2026-12-23: RM Log and the looks are documented in docs/COLOUR.md (`RmLog.kt`, `Looks.kt`); RM Log is made in the camera's tone curve where the lens takes one (engine hook `custom_tonemap_curve`), else on the GPU from sRGB, or from HLG10 for HDR clips (engine hook `dynamic_range_profile`; recorded with the camera's HLG recording profile, which carries the 10-bit and HLG metadata, MediaRecorder.setVideoProfile). Not done: vendor log profiles, because Camera2 exposes none as a standard profile. To verify: ColourTest (documented points, smooth toe, inverse, camera curve, looks' grey/white/black, HLG scaling); emulator: GPU path (the emulator's lenses take no curve and offer no HLG). **Real phone:** the in-camera curve, HLG10 recording and its metadata. **Fixed in part, see #163, #164** (cycle 5). 2026-12-23: #163 and #164 are fixed; HLG clips now take no look or log. Stays fixed in part: no vendor log profile is offered (Camera2 lists none as a standard profile). |
| 154 | Feature | Video formats: H.264, HEVC 8/10-bit, AV1 where an encoder exists; MP4/MOV where Android allows; bitrate and key-frame interval; AAC and PCM where a container allows. Asked 2026-12-22. | Fixed 2026-12-23: `rec/Formats.kt` (pure rules) and the recorder: H.264, HEVC, HEVC 10-bit (Main 10, 10-bit GL surfaces), HEVC HDR (HLG) and AV1, each only where an encoder takes the clip's size; bitrate Auto or 10-200 Mbit/s. Greyed out with the reason: MOV (Android writes MP4, not MOV), PCM (MP4 from Android can't hold it), key-frame interval (Android's recorder sets it). To verify: FormatsCapsTest; emulator 2026-12-23: an AV1 clip recorded (the file's sample entry is `av01`); HEVC greyed out there ("the encoder doesn't take 1280x720", the emulator's software encoder). **Real phone:** HEVC 10-bit, HLG. Cycle 5: not verified: H.264 and AV1 proven (FormatsCapsTest, dated av01 run); HEVC 10-bit and HLG have no device proof; frame rate not checked (#169); HLG problems #163, #164. 2026-12-23: the frame rate is checked now (#169); on the emulator HEVC falls back to H.264 with a message (its encoder stops at 512x512); HLG with a look or log is blocked (#164). **Real phone:** HEVC 10-bit, HLG. Cycle 6: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone; 8-bit GPU surfaces: #187. Cycle 6: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 8: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 9: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 10: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 11: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 12: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 13: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Real-phone run 2026-12-23 (test phone): H.264, HEVC and AV1 recorded as chosen (ffprobe h264 High, hevc Main, av1 Main); HEVC 10-bit and HLG fell back to H.264 because the GPU has no 10-bit surfaces (#260, #261). |
| 155 | Feature | Stills: JPEG, HEIF/HEIC, AVIF, PNG, WebP, DNG (RAW) where offered, JPEG XL; only what the device can produce, others greyed out with the reason. Asked 2026-12-22. | Fixed 2026-12-23: the Still tool grabs the current frame from the pipeline (with the clip's look), also while recording: `Stills.kt`, `rec/StillWriter.kt` (HEIC/AVIF through the phone's HEVC/AV1 encoder in Android's HEIF muxer, 512x512 tiles where the encoder is small); DNG through the engine's photo mode with RAW for that one picture. To verify: self-test `stills` (every offered format decodes back, 43-46 dB; PNG exact); emulator 2026-12-23: the DNG flow ran (photo mode, RAW frame, back to video), but Android's DngCreator refused the emulator's RAW metadata ("Missing metadata fields for tag BaselineExposure") and Reelmark said so. **Real phone:** DNG. Cycle 5: not verified: JPEG, PNG, WebP, HEIC, AVIF and JXL proven only by the self-test's 640x480 grab; full-size stills and stills while recording untested (#176, #178); DNG has no proof (the emulator's DngCreator refused). Emulator 2026-12-23: the self-test's stills step now uses the full stream (1280x960), and all six offered formats decode back (JPEG 47.2 dB, HEIC 46.4, AVIF 44.9, PNG exact, WebP 46.6, JPEG XL 47.8). A still during a take in each of JPEG, HEIC, AVIF, PNG, WebP and JPEG XL (record tests `--ez still true --es still_format X`, 4 s takes): each still was saved, the take kept recording and was saved. Three stills in a 10 s take cost no frames (#178), and a still that runs out of memory leaves the take intact (#176). **Real phone:** DNG, and 4K stills. Cycle 6: not verified: six formats proven at full stream size and during a take; DNG needs a real phone (and #195 on multi-lens phones). Cycle 6: not verified: six formats proven at full stream size and during a take; DNG needs a real phone. Cycle 8: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 9: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 10: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 11: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 12: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 13: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Real-phone run 2026-12-23 (test phone): during a take JPEG, PNG, WebP and JPEG XL saved 3 of 3, HEIC and AVIF 1 of 3 (#263), DNG refused during a take as designed; the self-test's stills step passed (JPEG 46.7 dB, HEIC 44.1, AVIF 44.4, PNG exact, WebP 45.3, JPEG XL 47.0). 0.5.0 (2026-12-23): DNG now comes from the Photo mode's RAW stream, written by Reelmark's own DngWriter (#278); on the emulator a 1280x960 DNG develops upright with the right colours. |
| 157 | Feature | Use the camera's full potential: every capability per lens (all lenses, highest sizes and rates incl. high speed, 10-bit/HDR, RAW, every stabilisation mode, manual controls, AE/AF/AWB locks, peaking/zebra/false colour, zoom ratio, torch, noise reduction and edge modes, tone map and colour correction modes, face detection), with each lens's real limits. Asked 2026-12-22. | Fixed in part 2026-12-23: `LensCaps.kt` reads every capability per lens (pure rules unit-tested) and offers it: Settings > Camera processing (noise reduction, sharpening, colour-fringe correction, tone-curve quality, optical stabilisation: only the lens's own modes), the Stabilisation panel (Off / On / Preview / Optical), the Exposure panel (AE lock, torch), Focus AUTO off holds the distance autofocus found, face boxes, 120/240 fps where a lens lists high-speed rates; manual controls, zoom ratio and the WB lock were there. All through the engine hook `extra_request_keys` (applied at once). To verify: FormatsCapsTest; emulator 2026-12-23: Camera info lists the emulator's lenses (Limited level, RAW, no high speed, no HLG). **Real phone:** high-speed recording, OIS, preview stabilisation, the modes the emulator doesn't list, face boxes. **Fixed in part, see #162, #165, #166, #168, #169** (cycle 5). 2026-12-23: those five are fixed. Stays fixed in part: 120/240 fps are no longer offered (#162) until a constrained high-speed session can carry the pipeline. 0.5.0 (2026-12-23): 120/240 fps are offered again where the lens lists them, recorded as direct takes through a constrained high-speed session (#286); real-phone only. |
| 164 | Recording | HLG clips' colour tagging can't match what the GPU writes (Medium). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: **Choice made: HLG with a look or log is blocked, with the reason.** With the HLG codec the LUT modes are off, and the plan is No LUT whatever the setting says. The LUT tool greys out 'Look in clip' and 'Log in clip' and shows 'Not with HLG'. Settings > LUT use greys them out with 'HDR (HLG) clips are recorded as the camera gives them: no look or log with HLG'. The encoder's surface is created with EGL_GL_COLORSPACE_BT2020_HLG_EXT where `EGL_EXT_gl_colorspace_bt2020_hlg` exists (`FramePipeline.hlgSurfaces`). Without it, HLG is greyed out ('the GPU can't tag its picture as HLG here') and the recorder records H.264 and says so. To verify: FormatsCapsTest.hlgNeedsAGpuThatCanTagIt. Emulator 2026-12-23: `--es codec hlg --es colour_mode look` records with colour 'none'. The LUT tool, upright and in both landscape directions, offers only No LUT with 'Not with HLG'. **Real HLG phone:** ffprobe shows arib-std-b67 / bt2020 for a 'No LUT' clip. The emulator has neither HLG10 nor the EGL extension (2026-12-23: correction, its front camera and lenses do list HLG10, and an HLG10 session there crashes the emulator; see docs/EMULATOR.md). Cycle 6: not verified: EGL colour space, hlgSurfaces probe and greying rules are in (hlgNeedsAGpuThatCanTagIt); ffprobe tagging needs a real HLG phone; 8-bit-surface case: #187. Cycle 6: not verified: code in and hlgNeedsAGpuThatCanTagIt discriminates; ffprobe tagging needs a real HLG phone. Cycle 8: not verified: code in and the greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 9: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 10: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 11: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 12: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 13: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. Real-phone run 2026-12-23 (test phone): the HLG take fell back to H.264 (no 10-bit surfaces, #260, #261), so the HLG tagging is still to see. |
| 165 | Camera | Turning AE lock, the torch or a processing mode off doesn't reach the camera (Medium). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: The engine remembers every key the app has applied (`reelmark_applied_keys`, filled by `Camera2Settings.applyExtraKeys`). `reapplyReelmarkSettings()` gives each dropped key the camera's own value (from a fresh TEMPLATE_RECORD or PREVIEW request, then the engine's `setupBuilder`) and logs which ('Reelmark keys given back to the camera: ...'). To verify: emulator 2026-12-23: Settings > Noise reduction Off, then Camera default: 'request keys for Back 14mm: android.noiseReduction.mode=0', then 'none' and 'given back ... =0' (this lens's own template is Off too); sharpening the same. After a switch to Front W 27mm, the dropped key came back as that camera's template value (1), not the app's 0. **Real phone:** no emulator lens lists AE lock or a torch. Check AE lock on then off (the exposure follows the scene again) and torch on then off (it goes out). Cycle 6: not verified: restore mechanism verified for noise reduction (dated 'given back' log); AE lock and torch off need a real phone; keys wrongly emptied: #184. Cycle 6: not verified: code in, but neither dated run can fail: the noise-reduction run restores Off, which is also the template value, and the Front W case doesn't use the restore path (see #203); AE lock and torch need a real phone. 2026-12-23: a run that fails without the restore is recorded on #203. Cycle 8: not verified: restore mechanism now proven at request level by #203's run; AE lock off and torch off need a real phone. Cycle 9: not verified: restore proven at request level (#203); AE lock off and torch off need a real phone (guided step: #221). Cycle 10: not verified: restore proven at request level (#203); AE lock off and torch off need a real phone (the phone run's log capture is fixed by #231). Cycle 11: not verified: restore proven at request level; the phone run now captures 'given back'; AE lock and torch off need a real phone. Cycle 12: not verified: restore proven at request level; AE lock and torch off need a real phone. Cycle 13: not verified: restore proven at request level; AE lock and torch off need a real phone. |
| 177 | Colour | 10-bit clips with a look use an 8-bit LUT texture (Low). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: On OpenGL ES 3 with 10-bit surfaces the LUT is uploaded as GL_RGB10_A2 (`Lut.packed3d10`, `packedTiled10`); 8-bit clips and OpenGL ES 2 keep RGBA8. To verify: LoaderAndTableTest.tenBitTablesKeepEveryNodeWithinHalfACode (a smooth 65-point table: every packed node within 1/1023 of its value, where 8 bits would be off by more). **Real 10-bit phone:** how the GPU filters the 10-bit texture. The emulator gives 8-bit surfaces, so it never takes this path. Cycle 6: not verified: RGB10_A2 upload and packer read correct; the test checks only the packer (#196); the GL path needs a 10-bit phone. Cycle 6: not verified: upload and packer share lutTenBit and the test discriminates; the GL path needs a 10-bit phone. Cycle 8: not verified: code in, packer test discriminates; the 10-bit GL path needs a 10-bit phone. Cycle 9: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 10: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 11: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 12: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Cycle 13: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. Real-phone run 2026-12-23 (test phone): the test phone's GPU gives no 10-bit surfaces, so the 10-bit LUT path wasn't used. |
| 178 | Stills | A full-size still read back on the GL thread may hold up recording frames (Low). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: On OpenGL ES 3 the still is read through a pixel buffer object: glReadPixels into it returns at once, and the copy out happens in a later GL task. The shader flips the picture (no row flip on the CPU), and the bitmap is made on the still thread. To verify: emulator 2026-12-23, 10 s takes at 24 fps (the emulator camera delivers about 16): with no stills 159 frames, with three JPEG stills 159 frames; grab 16-21 ms each in the log. **Real phone:** a 4K still during a 4K take. **Fixed in part, see #191** (cycle 6). Completed 2026-12-23 by #191 (Fixed, not yet verified). **Fixed in part, see #198** (cycle 7). Completed 2026-12-23 by #198 (Fixed, not yet verified). Cycle 8: not verified: completed by #198, which is not yet verified. Cycle 9: not verified: completed by #198, still unverified. Cycle 10: not verified: completed by #198, still unverified. Cycle 11: not verified: completed by #198, still unverified. Cycle 12: not verified: completed by #198, still unverified. Cycle 13: not verified: completed by #198, still unverified. |
| 187 | Recording | 10-bit and HLG codecs are offered and recorded even when the GPU only gives 8-bit surfaces; an HLG surface EGL refuses leaves no working recorder (Medium). Found 2026-12-23, review cycle 6. | Fixed 2026-12-23: FramePipeline probes once at GL start whether a recordable 10-bit config exists (`tenBitAvailable`) and logs it. Settings greys out HEVC 10-bit and HLG without it ('the GPU has no 10-bit surfaces to record from here'). The recorder's choice uses the pipeline's real surfaces (`surfaces10`) and falls back to H.264 with a message giving the reason. If the HLG-tagged surface is refused, the recorder prepares once more as H.264 and says so. To verify: FormatsCapsTest.tenBitCodecsNeedTenBitSurfaces (fails with the rule removed, checked 2026-12-23). Emulator 2026-12-23: 'GL ready: ... 8-bit surfaces, 10-bit recordable not available, HLG surface tag not available'. `--es codec hevc10` recorded H.264 with the message; the reason shown there is the size one, because the emulator's HEVC encoder stops at 512x512. **Real phone:** a GPU without 10-bit configs, and the HLG surface retry. Cycle 6: not verified: probe and Settings greying in, tenBitCodecsNeedTenBitSurfaces discriminates; the emulator fell back for the size reason, and the HLG-surface retry is proven by nothing (a hook forcing hlgSurfaces true and addTarget(hlg) null would show it); H.264 targets on a 10-bit pipeline: #199. Emulator 2026-12-23, that hook (`--es codec hlg --ez hlg_refused true`, back lens): 'eglCreateWindowSurface (BT.2020 HLG) refused: hlg_refused test hook', 'the HLG recording surface was refused: trying H.264 (AVC)', the message 'HLG can't be recorded here (the GPU refused its surface): recording H.264 (AVC)', and the take recorded a 1280x720 clip. The first run gave that message at every prepare; the recorder now remembers the refusal and says it once (checked in a second run). On a 10-bit pipeline the retry is HEVC 10-bit (#199). **Real phone:** a real EGL refusing the HLG tag. **Fixed in part, see #205, #206** (cycle 8). Completed 2026-12-23 by #205, #206 (Fixed, not yet verified). Cycle 9: not verified: completed by #205 and #206; #206 verified, #205 fixed in part (#213). Cycle 10: not verified: completed by #205 and #206; #205 still awaits its real-phone check. Cycle 11: not verified: completed by #205 and #206; #205 still awaits a real EGL refusing the HLG tag. Cycle 12: not verified: completed by #205 and #206; #205 still awaits a real HLG phone. Cycle 13: not verified: completed by #205 and #206; #205 still awaits a real HLG phone. Real-phone run 2026-12-23 (test phone): 'GL ready: ... 8-bit surfaces, 10-bit recordable not available, HLG surface tag available': the 10-bit codecs fell back as designed (now to HEVC 8-bit, #260). |
| 198 | Speed | A 4K still's 33 MB copy-out is still allocated and copied on the GL thread during a take (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: `grab()` allocates the copy's memory on the still thread before it posts to the GL thread. The GL thread copies out of the mapped pixel buffer in 2 MB slices, one task each, so frames are drawn between them; the buffer is unmapped after the last slice and on any error. `grab()` waits up to 4 s (2 s for the GPU, then the slices). To verify: emulator 2026-12-23: two JPEG stills during a 4 s take: 'still 960x1280 copied out in 3 slices of up to 2 MB, the longest 21 ms on the GL thread', both saved, the take saved. The longest slice is the first, which includes the map; on the emulator the map copies the pixels from the host GPU. **Real phone:** a 10 s 4K30 take with three 4K stills (17 slices each), frames against duration x fps, compared with a take without stills. Cycle 8: not verified: slicing in (output allocated on the still thread, 2 MB slices, unmap after last slice and in catch) and logged; the longest task is still the mapping one (21 ms on the emulator), so the per-task time at 4K needs the real-phone 4K30 take. Cycle 9: not verified: slicing in; the per-slice time at 4K needs the real-phone 4K30 take. Cycle 10: not verified: slicing in; per-slice time at 4K needs the real-phone 4K30 take (and #229). Cycle 11: not verified: slicing and the release unmap in; per-slice time at 4K needs the real-phone 4K30 take. Cycle 12: not verified: slicing and release unmap in; per-slice time at 4K needs the real-phone 4K30 take. Cycle 13: not verified: slicing and release unmap in; per-slice time at 4K needs the real-phone 4K30 take. |
| 199 | Recording | On a 10-bit pipeline, H.264 targets (proxy, the HLG retry, size fallbacks) get 10-bit EGL surfaces (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: **Choice made: on a 10-bit pipeline only 10-bit codecs, rather than a second (8-bit) EGL config.** `Formats.fallbacks`: on a 10-bit pipeline a clip falls back only to HEVC 10-bit (HLG to HEVC 10-bit), and is refused with a reason when no 10-bit codec takes it. The proxy is HEVC 10-bit there (`Formats.proxyCodec`) or left out with a note ('No proxy with 10-bit clips on this phone'). #187's HLG retry takes HEVC 10-bit on 10-bit surfaces and H.264 on 8-bit ones. The other route, an 8-bit config for 8-bit targets through EGL_KHR_no_config_context, can't even be tried on this emulator, which has no 10-bit configs. To verify: Cycle7Test.aTenBitPipelineFeedsOnlyTenBitEncoders (fails with the 10-bit fallback rule, or the proxy rule, reverted, checked 2026-12-23). **Real 10-bit phone:** an HEVC 10-bit take with proxy gives a readable HEVC 10-bit proxy with the right colours; the forced HLG retry records HEVC 10-bit. **Fixed in part, see #204** (cycle 8). Completed 2026-12-23 by #204 (Fixed, not yet verified). Cycle 9: not verified: rules verified (Cycle7Test); its completion #204 is fixed in part (#213, #216, #217); a readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 10: not verified: rules verified; completion #204 fixed in part; readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 11: not verified: rules verified; completion #204 still fixed in part; readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 12: not verified: rules verified and #204 now verified; readable HEVC 10-bit proxy needs a 10-bit phone. Cycle 13: not verified: rules verified and #204 verified; readable HEVC 10-bit proxy needs a 10-bit phone. |
| 202 | Stills | A JPEG XL still during a 4K take may always be refused by the 192 MB recording budget (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: **Behaviour made sensible; the measurement is real-phone only.** A JPEG XL still taken during a take, larger than 4.2 MP, is grabbed at no more than 4.2 MP, keeping its shape (`Stills.stillSize`: 2732x1536 for a 4K frame), and the message says 'smaller while recording'. That size is estimated (about 25 bytes a pixel in libjxl) to fit the 192 MB recording budget. To verify: Cycle7Test.aJpegXlDuringATakeIsMadeSmaller (fails with the rule reverted, checked 2026-12-23). **Real 4K phone only:** a JPEG XL during a 4K take is saved, and whether a full-size one would have exceeded the budget (log the budget used). The emulator's 1280x960 stream is below the limit, so it never makes a still smaller. Cycle 8: not verified: rule wired and Cycle7Test.aJpegXlDuringATakeIsMadeSmaller discriminates; whether a 2732x1536 encode fits the 192 MB budget needs a real 4K phone. Cycle 9: not verified: rule wired and discriminating; the 192 MB budget at 2732x1536 needs a 4K phone. Cycle 10: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone. Cycle 11: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone (the phone run now logs rmjxl, #233). Cycle 12: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone. Cycle 13: not verified: rule discriminates; the 192 MB budget at 2732x1536 needs a 4K phone. |
| 205 | Colour | HLG10 is asked of the camera even when the recorder can't record HLG: fallback clips get HLG pixels on an untagged surface, and the emulator crashes (Low). Found 2026-12-23, review cycle 8. | Fixed 2026-12-23: HLG10 is asked of the camera only when an HLG clip can really be recorded: the codec is HLG, the lens and Android 13+ offer it, the camera has an HLG recording profile, and the GPU tags HLG on 10-bit surfaces and hasn't refused it. Before the pipeline is up that isn't known, so none is asked for; the first prepare asks for it and reopens (`matchRecordedCodec`) if the clip will really be HLG. After an HLG refusal with the camera still sending HLG, the screen sets the camera back to SDR before the fallback clip (`onRecordedCodecChanged`), so no clip gets HLG pixels on an untagged surface. To verify: Cycle8Test.hlgIsOnlyRecordedWhereItCanBe (HLG only with an HLG lens, the HLG tag and 10-bit surfaces). Emulator 2026-12-23, the case that crashed this emulator at every start: a record test on Front UW 13mm with `--es codec hlg`. Log: 'session built from output configurations (physical lens 6, dynamic range wanted 0)', 'session configured ... dynamic range 0'; the clip recorded and the emulator stayed up. Then two cold starts with that saved (HLG codec, front lens 6): 'dynamic range 0' both times, no rebuild, the emulator up. An older build crashed it in the same state (docs/EMULATOR.md). **Real HLG phone:** with the forced refusal, ffprobe of the fallback clip shows bt709 and the picture isn't flat. **Fixed in part, see #213** (cycle 9). Completed 2026-12-23 by #213 (Fixed, not yet verified). Cycle 10: not verified: completed by #213 (verified); ffprobe of the fallback clip on a real HLG phone still owed, and #226 reopens a narrow cold-start window. Cycle 11: not verified: completed by #213 and #226 closes the cold-start window; ffprobe of the fallback clip on a real HLG phone still owed. Cycle 12: not verified: code in, emulator shows no HLG10 session and no crash; ffprobe of the fallback clip on a real HLG phone owed (and #243 affects that run). Cycle 13: not verified: HLG10 gating in; ffprobe of the fallback clip on a real HLG phone owed. |
| 242 | Accessibility | TalkBack can't reach the camera screen's drawn controls (Medium). Found 2026-12-23, review cycle 12. | Fixed 2026-12-23: the readouts, the tool icons, the option and lens chips and the tabs each give TalkBack one virtual node per item (`ui/ItemNodes`, an AccessibilityNodeProvider): its label ('Shutter 1/100, auto', 'Monitoring tools', 'F2 27mm', 'Media'), enabled and selected state, its place on the screen, a click action that does what a tap does, and touch exploration. Icon-only tool chips are named. The ruler is a slider named with its value ('ISO 200') with scroll forward/backward one tick, reported as a settled change. To verify: Emulator 2026-12-23 with TalkBack on (`build/r13_a11y.py`, `build/r13_a11y2.py`): uiautomator dump of the camera screen lists clickable nodes Record, Lens 14mm, Fps 24, Shutter 1/100 auto, Iris f4.0, Iso 200 auto, Wb 6600K auto, Tint 0 auto, the eight tools (Slate, Zoom, Stabilisation, Exposure auto, Focus auto, Monitoring tools, LUT, Still) and Camera (selected), Media, Settings, each at its drawn place. The hook `--ez a11y_click_media true` clicked the Media node: 'accessibility click on the Media tab's node: true, tab now 1', Media shown (screenshot). The ISO ruler is a scrollable SeekBar node 'ISO 200'; `--ez a11y_ruler_step true` clicked the ISO readout's node and scrolled the ruler: "ruler 'ISO 200' scrolled forward true -> 'ISO 250', ISO setting 250". In both landscape directions the side rails' nodes (tabs, tools, readouts) sit where they are drawn. **Real phone with TalkBack:** swiping through the camera screen and double-tapping each control. **Fixed in part, see #250, #253, #255, #257** (cycle 13). Completed 2026-12-23 by #250, #253, #255, #257 (Fixed, not yet verified). |
| 247 | Docs | README still says 'Status: early (0.1)' while the releases are at 0.2.x (Low). Found 2026-12-23, review cycle 12. | Fixed 2026-12-23 (outside the builder, docs only): README says 'early (0.2)' and points to the Releases page; PHONE-TESTING's example uses reelmark-<version>-debug-with-test-hooks.apk. To verify: grep finds no stale 0.1 version in README.md or docs/PHONE-TESTING.md. **Fixed in part, see #249** (cycle 13). Completed 2026-12-23 by #249 (fixed outside the builder, not yet verified). |
| 248 | Tools | The phone run falls back to the ultra-wide when the main lens's list take fails, and can pick a different lens than the app (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23 (outside the builder): phone-test.sh passes --ez main_lens true with the parsed index for the main-lens takes, the manual launch and the reset, so 0.3.0 and later pick by the app's own rule; the parsed index stays as the fallback for older APKs and is logged for comparison. To verify: bash -n and the launch lines read; a fake-adb run with the W lens's list take failing next cycle. |
| 249 | Docs | README's status line names 0.2 while the release is 0.3.0 (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23 (outside the builder): README's status line no longer names a version and points to the Releases page. To verify: grep finds no version number in README's status line. |
| 250 | Accessibility | Inside Media and the Slate card, TalkBack can reach only the clip tiles, which have no names (Medium). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: Media's header (the clip-lists toggle, Import a clip, Select clips, Sort: …; in select mode Share selected clips, Delete selected clips, Done selecting), its sidebar (All clips / Good takes with their counts, the one shown selected) and the Slate card (Close slate, the page dots, Slate for, Lens, each stepper as 'Reel 1, decrease' / 'Reel 1, increase', Interior, Exterior, Day, Night, the good-take key, and page 2's Project, Director, Camera letter, Camera operator) each give TalkBack one node per action through ItemNodes, in the app's own words; the card's taps and nodes go through one list of spots. Each tile is named (name, length, slate, 'good take', 'selected' / 'not selected') and takes TalkBack's click as a tap; the grid is named 'Clips'. While Media, Settings or the Slate card covers the camera screen, the camera controls under it are hidden from TalkBack (`refreshAccessibilityCover`), and an open Settings page hides the rows under it. To verify: Cycle13Test.mediaTilesAreNamed. Emulator 2026-12-23 with TalkBack on (`build/r14_a11y.py`, `build/r14_cover.py`, compressed dumps): Media lists 'Clip lists', 'Import a clip', 'Select clips', 'Sort: Newest first', 'Clips' and named clickable tiles ('RM_20261223_100934, 0:02, R1 S1 T31 INT DAY'); with the sidebar open 'Hide clip lists', 'All clips, 420 clips' (selected), 'Good takes, 0 clips'; in select mode 'Share selected clips', 'Delete selected clips', 'Done selecting' and tiles '…, selected' / '…, not selected'; no camera control is reachable under Media or the Slate card. The hook `--ez a11y_slate_take true` clicked the card's node: "accessibility click on the slate's node 'Take 31, increase': take 31 -> 32" (a first try matched 'Take 32, decrease' first and lowered it; the hook now asks for the increase). The card's nodes follow its landscape layout in both directions (`build/r14_land.py`). **Real phone with TalkBack:** swiping through Media and the slate by hand. |
| 251 | Camera | After Settings > Reset the next start opens a different lens: the lens in use is never saved (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: **Choice made: Reset keeps the lens in use.** The lens in use is saved at once whenever the settings are replaced (Reset, a preset; `keepCurrentLens`), before a bit-depth rebuild can read them, so the screen and the next start open the same lens. The lens a start opens comes from one rule (`LensCatalog.toOpen`). To verify: Cycle13Test.theLensToOpen (the stored lens kept; nothing stored: the main lens). Emulator 2026-12-23 (`build/r14_reset.py`): Front W 27mm chosen, frame rate set to 30 as a marker, Settings > Reset all settings > Reset (the dialog read, the frame rate back to 24): saved camera_id 0 / physical_id 4 (Front W), and the cold start after a force-stop opened 'Front W 27mm (1/4) … <- selected'. |
| 252 | Monitoring | During a take with a proxy, the time-left readout runs well past the point where the storage guard stops it (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: the time-left readout counts from what the storage guard lets a take use, the free space less the reserve and less the proxy bytes still to be written (`ClipRecorder.usableBytes`), and during a take goes by whether it really has a proxy (`recordingWithProxy`). The storage card also tells TalkBack the time left and the free space. To verify: Cycle13Test.theTimeLeftEndsWhereTheGuardStops (700 MB free, 470 MB of pieces, 50 Mbit/s with a proxy: 3 s; fails with all free space counted, checked by reverting 2026-12-23, `build/r14_revert.py`). Emulator 2026-12-23 (`build/r14_full.py`): the disk filled to about 205 MB free, a proxy take: 'time left 6 s … 3 s … 1 s … 0 s' (206 → 204 MB free, 3.7 → 4.4 MB of proxy to write), then 'storage guard: 204 MB free, 4 MB of proxy pieces' stopped the take a second after the readout reached 0; the proxy was written. **Real phone:** a long 4K proxy take. |
| 253 | Accessibility | Settings rows, choice ticks and the panel's LOCK/AUTO keys don't tell TalkBack their state (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: Settings rows read 'title, value' or 'title, on' / 'off' (`SettingsScreen.rowDescription`) and are clickable (TalkBack's click opens or flips them as a tap does); a choice page marks the current option selected; the panel's LOCK / AUTO keys read 'Lock, on' / 'Auto, off' and are selected when on. (A first version read every row's setting as on/off and crashed Settings on the rows that hold text; found by the emulator run below and fixed before the build.) To verify: Cycle13Test.settingsRowsSayTheirValueOrState (fails with the title alone, checked by reverting 2026-12-23). Emulator 2026-12-23 with TalkBack on (`build/r14_settings_a11y.py`): 'Codec, HEVC (H.265)', 'Resolution, 1280x960', 'Also record a small proxy copy, on', 'Record vertical video, off', all clickable; a tap on the proxy row (the click path TalkBack uses) read 'Also record a small proxy copy, off', and back on; the Codec page lists 'H.264 (AVC)' … with 'HEVC (H.265), not available: …' selected, and with it open only the page is reachable. |
| 254 | Camera | A stored lens that can't be found opens the widest lens, not the main one (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: a stored lens that can't be found opens the main lens of the same camera, then the phone's main back lens, never the widest (`LensCatalog.findIn`, used by `find` and the start). To verify: Cycle13Test.theLensToOpen (UW 13 / W 24 / T 77 on camera 0: find(0, 'missing') and find(5, null) give W 24; fails with the old fallbacks, checked by reverting 2026-12-23). **Real phone:** a lens renamed after an update (this emulator's lenses can't be renamed). |
| 255 | Accessibility | TalkBack reads the readouts as 'Wb', 'Iso', 'Fps' (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: the readouts are spoken with the rulers' names: 'Frame rate 24', 'ISO 200, auto', 'White balance 6600K, auto' (`ReadoutStrip.spokenName`). To verify: Cycle13Test.readoutsAreSpokenAsTheRulersAreNamed (fails with the caption as a word, checked by reverting 2026-12-23). Emulator 2026-12-23 with TalkBack on: the dump lists 'Lens 14mm', 'Frame rate 24', 'Shutter 1/100, auto', 'Iris f4.0', 'ISO 200, auto', 'White balance 6600K, auto', 'Tint 0, auto'. |
| 256 | Recording | A take started while the last take's proxy is still being written can fill the storage and lose both proxies (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: the proxy bytes still to be written by ended takes are counted app-wide (added when a write-out is queued, removed when it ends) and included in the guard, the next-part check, the press check (now `storageFull`) and the time-left readout. To verify: Cycle13Test.proxyBytesStillToBeWrittenCount (470 MB queued, 400 MB free: full; fails with only the take recording counted, checked by reverting 2026-12-23). Emulator 2026-12-23 (`build/r14_256.py`): free space faked 1 MB above the reserve, a take with a proxy whose write-out is held 20 s (`proxy_delay_ms`): it ended at its part limit with 0.9 MB of proxy queued; a second press then started a take that the guard stopped after 0.7 s ('storage guard: 201 MB free, 1 MB of proxy pieces to write out'), counting the first take's proxy; without the fix it would have counted only its own empty pieces and run on. **Real phone:** recording again at once after a long 4K proxy take. |
| 257 | Accessibility | In landscape TalkBack finds an unlabelled dead button in the tool rail, over the record button (Low). Found 2026-12-23, review cycle 13. | Fixed 2026-12-23: ItemNodes makes no node for a slot that isn't an item (no icon and no name: the record button's gap in the landscape tool rail), so TalkBack never stops on an unlabelled dead button. To verify: Cycle13Test.theRecordButtonsGapGetsNoNode (eight nodes for the nine slots; fails with every slot an item, checked by reverting 2026-12-23). Emulator 2026-12-23 with TalkBack on, landscape: the tool rail has exactly eight clickable nodes, all labelled (Monitoring tools, Focus auto, Exposure auto, LUT, Still, Stabilisation, Zoom, Slate), and none in the gap where the record button sits. |
| 258 | Camera | Held upright, the camera screen shows only a small landscape 16:9 box: no vertical view at all (High). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: a new setting, Settings > Clip shape, defaults to 'Follow how the phone is held' (ClipShape): held upright the clip is vertical (9:16), sideways landscape (16:9), lying flat or not known yet it follows the screen; 'Always landscape (16:9)' keeps landscape clips while upright and 'Always vertical (9:16)' the old vertical setting (an old 'Record vertical video' is carried over). Upright with a vertical clip the picture fills the screen's width and nearly all its height, showing the whole frame recorded, with the timecode and readouts over its top and the panel, tools and record row over its bottom (or below it where the screen leaves room). A take keeps the shape it started with; a turn between takes lays the screen out again and prepares the next clip. |
| 259 | Recording | Every clip is a small crop of the camera picture blown up: 'clip 1920x1080 is cut from 1080x608 of the stream' on every take (High). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: the clip is the largest 16:9 or 9:16 part of the picture as the phone is held, never larger than that part (ClipShape.size): upright 1080x1920 of a 1920x1080 stream (all of it), sideways 1920x1080; a landscape clip while upright (the setting) is 1080x606, recorded at that size, not scaled up, and says so once. The stream is still chosen for the size wanted (4K asks for a 4K stream); the log names the clip's share of the stream. |
| 260 | Recording | HEVC 10-bit and HLG fell back to H.264 8-bit on a GPU with no 10-bit surfaces (Medium). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: an HEVC codec falls back to HEVC 8-bit before H.264, in the recorder's list and the screen's prediction alike (Formats.fallbacks, Formats.recorded). |
| 261 | Recording | No direct camera-to-encoder path: with no look needed, 10-bit HEVC and HLG could be recorded without the GL pipeline (Medium). Found 2026-12-23, real-phone run. | Fixed 2026-12-23 (0.5.0): a direct take: where the GPU can't record HEVC 10-bit or HLG (no 10-bit recordable surfaces, or no HLG tag) and no look or log is wanted, the take's own MediaRecorder surface becomes the camera session's extra output in place of the pipeline (the session is rebuilt when the take is prepared, without reopening the camera), and the camera feeds it only while it records (one repeating-request change at the press). HLG asks the camera for HLG10 where the lens has it. Settings > '10-bit and HLG straight from the camera' (on). What a direct take can't have: a look, a proxy, stills during the take; the clip is the camera's full frame with an orientation tag, and its frames aren't counted (no dropped-frame warning). Engine hooks (marked 'Reelmark', ATTRIBUTION.md): extra_surface_live / setExtraSurfaceLive, extra_is_direct, rebuildSessionForReelmark. To verify: Release050Test.tenBitAndHlgGoStraightFromTheCameraWhereTheGpuCant (fails with the HEVC 10-bit rule reverted, build/r16_revert.py). Emulator 2026-12-23, the path forced with H.264 (`--ez direct true`; the emulator has neither 10-bit nor HLG): 'session rebuilt for a direct take', 'extra surface fed from now' at the press (55 ms press to start), 'not fed' at the stop, the next take prepared with a new surface; the clip 1280x960 tagged to play upright (960x1280) held upright, and landscape and upright held sideways. **Real phone:** phone-test's hevc10 and hlg takes: ffprobe hevc Main 10, yuv420p10le, and for hlg arib-std-b67 / bt2020. |
| 262 | Recording | The clips were all 1080p: 4K was never used on a 4K phone, the choice sat only in Settings and 'Best available' meant 1080p (Medium). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: the frame-rate panel shows the resolutions this lens records at that rate as chips (4K, 1080p, 720p ...); a tap changes it and reopens the camera. Settings' first choice is named for what it is, 'Default (1080p where offered)'. A test extra `--es resolution 2160` picks the size by its short side (phone-test's 4K take). |
| 263 | Stills | Stills during a take: HEIC and AVIF saved 1 of 3 (DNG 0 of 3) (Medium). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: only the frame grab (10-90 ms) holds the Still tool now; encoding waits in a queue of up to three and runs on its own thread, so a slow HEIC or AVIF no longer turns the next still away; a fourth still while three wait is refused and says so. The record test waits for the queue before writing its summary. DNG during a take stays refused ('Stop recording to take a DNG'): a DNG comes from the camera's RAW stream in the photo mode (#273). 0.5.0 (2026-12-23): a DNG is taken in the Photo mode (RAW or RAW + JPEG, #278); the Still tool's DNG uses the same writer. |
| 264 | Tests | The self-test's colour step failed on the test phone's GPU: 65-point LUT identity off by 4.04 (Low). Found 2026-12-23, real-phone run. | Fixed 2026-12-23: the identity check compares the same camera frame drawn twice in one GL task, without and with the LUT (FramePipeline.grabPairForTest), so it measures the LUT's precision alone. It used to compare two separate grabs of the live picture, which also differ by the camera's noise and exposure from frame to frame: on the phone's dark test picture (mean 54.8) even the 17-point LUT measured 3.06 when repeated, against 0.21 the first time. The limit (4 levels) stays. |
| 265 | Camera | Changing the frame rate briefly snaps back to 24 fps (Medium). Found 2026-12-23, the person's request. | Fixed 2026-12-23: while the camera reopens for a new rate (no camera for a moment), the panel offers the rates this lens offered when open (ControlPanel.fpsWhileReopening), so the ruler no longer falls back to the safe list (30 fps and below) and shows 24. |
| 266 | Layout | In landscape the controls overlap near the record button (Low). Found 2026-12-23, the person's request. | Fixed 2026-12-23: the record button has the two middle slots of the landscape rail and is never taller than they are (CineActivity.landscapeRecordSize). |
| 267 | Camera | 'Keep the current orientation' doesn't hold (Medium). Found 2026-12-23, the person's request. | Fixed 2026-12-23: turning the lock on saves the screen's rotation then, and the lock requests exactly that orientation, also after a restart (SettingsScreen.lockedOrientation); it used to request 'locked', which locks whatever orientation the app happens to start in. |
| 268 | Navigation | The Android back gesture doesn't work (Medium). Found 2026-12-23, the person's request. | Fixed 2026-12-23: back is delivered through OnBackInvokedCallback on Android 13 and later (the manifest opts in; newer Android may not call onBackPressed at all) and keeps onBackPressed for Android 11-12. It closes the slate, then a Settings page, then leaves Media or Settings for the camera, then closes the open panel, and only then leaves the app. |
| 269 | Layout | Too much empty space on the main screen: a bigger picture and denser controls wanted (Low). Found 2026-12-23, the person's request. | Fixed 2026-12-23 with #258: upright, the picture fills the width and the controls lie over it instead of below a small box; sideways the layout was already edge to edge. |
| 270 | Feature | Tap to focus and tap-and-hold aren't visible; what they do should be a setting. Found 2026-12-23, the person's request. | Fixed 2026-12-23: a tap draws a focus marker where the finger touched (its colour follows the focus); a long press locks focus and exposure and shows 'AE/AF lock' on the picture until a tap or another long press releases it. Settings: 'Touch on the picture' (on/off), 'A tap on the picture' (Nothing / Focus there / Focus and expose there), 'A long press on the picture' (Nothing / AE/AF lock). Without a tap, continuous autofocus follows the subject. Two engine changes (marked 'Reelmark', ATTRIBUTION.md): the app can take a touch for itself, and a tap may focus without metering. |
| 271 | Feature | A level: horizon and tilt, a few styles, in both modes, in the accent colour when level. Found 2026-12-23, the person's request. | Fixed 2026-12-23: Settings > Level: Off / Horizon line (default) / Horizon line and tilt / Bubble / Edge marks, from the gravity sensor, as the screen is turned (Level); in the accent colour within 1 degree; lying flat it shows tilt only. |
| 272 | Feature | More focus-peaking colours; UI customisation: accent colour, readouts shown, grid types, overlay opacity, histogram style, left-handed layout. Found 2026-12-23, the person's request. | Fixed 2026-12-23: peaking in ten colours (white, red, green, blue, yellow, cyan, magenta, orange, the accent, black); a Settings section SCREEN: Accent colour (amber, coral, lime, cyan, blue, violet, white; the text on it dark or white by brightness), Overlay opacity (40-100%), Histogram (colour, brightness, outlines), Readouts shown (all seven, exposure, minimal; a hidden cell takes no room and has no TalkBack node), Left-handed (sideways, the screen laid out mirrored, the controls on the left); grids: thirds, 4x4, golden, diagonal, cross, dot. Changing the accent or the opacity rebuilds the screen. |
| 273 | Feature | A photo mode and a video mode: full manual, RAW/JPEG/RAW+JPEG, bracketing, timer, burst, long exposure, interval, aspect ratios, photo-sized output; 4K/60/slow motion and timelapse video. Found 2026-12-23, the person's request. | Fixed 2026-12-23 (0.5.0): the Photo mode and the video extras, one row each: #276-#285 (Photo), #286 slow motion, #287 timelapse; 4K and 60 fps were done in 0.4.0 (#262). To verify: the rows named. |
| 274 | Feature | Free looks and presets: at least 12 LUTs, picture styles, shipped presets for both modes. Found 2026-12-23, the person's request. | Fixed 2026-12-23 for video: 18 built-in looks, all Reelmark's own (RM Log to Rec.709, Soft, Rich, Mono, and new: Film, Cine Warm, Cine Cool, Bleach, Teal and Orange, Mono Contrast, Mono Warm, Pastel, High Contrast, Faded, Day for Night, Vivid, Portrait, Landscape; Looks.kt gains warmth, shadow and highlight tints and lifted blacks, docs/COLOUR.md), shown four at a time in the LUT tool; Settings > Picture style (Standard, Neutral, Vivid, Portrait, Landscape, Monochrome, Flat, RM Log, RM Log with Film on screen, HLG where it records); shipped presets Cinema 24p log, Film look 24p, Vlog 30p, Sports 60p, added once, deletable (Settings > Delete a preset) and restorable (Restore the shipped presets). The photo presets come with the photo mode (#273). |
| 275 | Accessibility | The camera screen sends accessibility content-change events about twice a second while the camera runs, so uiautomator can't dump it after the first seconds (Low). Found 2026-12-23, 0.4.0 work. | Open: two of the causes are fixed (the bars announce only a real change; the storage card's description changes once a minute, not every second); a plain View and the preview's FrameLayout still report a subtree change about once a second. To find: which view's change it is. |
| 276 | Feature | A dedicated Photo mode: a clear Photo / Video switch, each mode with its own settings, pictures from the camera's still and RAW streams (not video-frame grabs). Asked 2026-12-23. | Fixed 2026-12-23: the tab bar is Photo | Video | Media | Settings; Photo runs the engine's photo session (preview + JPEG, + RAW for the RAW formats) with no recording pipeline and no microphone, and the full picture size of the chosen shape; Photo and Video each keep their exposure, white balance, focus, monitoring tools and level (ModeSettings); the big button is a shutter; Photo's tools are Drive, Timer, Format and shape, Zoom, Exposure, Focus, Monitoring; the picture box takes the photo's shape (3:4 upright for 4:3). To verify: Release050Test.photoAndVideoKeepTheirOwnSettings, aFocusDistanceOfZeroSurvivesTheModeSwitch, theTabBarHasPhotoAndVideo, eachModeHasItsOwnTools. Emulator 2026-12-23 (build/r16_photo.py, build/r16_ui.py): a JPEG of 1280x960, this emulator's full sensor size, 397 ms from press to capture; screenshots upright and in both landscape directions. **Real phone:** full-size pictures (12 MP and more), shutter lag. |
| 277 | Feature | Photo: full manual control (ISO, shutter, white balance in Kelvin, manual focus, EV). Asked 2026-12-23. | Fixed 2026-12-23: the readouts and rulers of Video work in Photo; the shutter ruler runs from 30 s to 1/16000 within the lens (no longer one frame at most in Photo); the frame-rate readout shows exposure compensation (EV) and opens its ruler. To verify: emulator 2026-12-23: the EV readout and ruler (screenshots); the emulator's lens stops at 0.3 s. **Real phone:** a 1 s and longer manual exposure. |
| 278 | Feature | Photo: JPEG, RAW (DNG), RAW + JPEG and the other still formats; the DNG from RAW16 with the camera's black/white levels, colour matrices and orientation (the test phone saved 0 of 3 DNGs, #263). Asked 2026-12-23. | Fixed 2026-12-23: Reelmark's own DngWriter (uncompressed CFA DNG 1.4 from the RAW16 rows): this frame's dynamic black and white levels (else the camera's pattern), ColorMatrix1/2, ForwardMatrix1/2, CameraCalibration1/2, the illuminants, the as-shot neutral (green scaled to 1), the engine's EXIF orientation, exposure, ISO, aperture, focal length, the active area and the shape's crop as DefaultCrop; HEIC, AVIF, PNG, WebP and JPEG XL from the camera's JPEG (cropped to the shape where needed). To verify: Release050Test.theDngCarriesTheCamerasLevelsMatricesAndOrientation, dngOrientationFollowsTheTurnAndTheMirror. Emulator 2026-12-23: RAW, RAW + JPEG (2 files), a 1280x960 DNG developed by build/r16_dngcheck.py: upright, right colours; the emulator reported a neutral point of 1023/1023/1023, now scaled. **Real phone:** the DNG in a RAW editor. |
| 279 | Feature | Photo: exposure bracketing, and HDR by exposure fusion of 3-6 frames. Asked 2026-12-23. | Fixed 2026-12-23: brackets of 3, 5 or 7 frames 0.7-2 EV apart, HDR of 3-6 (an even count takes one more darker frame; engine change, ATTRIBUTION.md); HDR fuses them in bands (ExposureFusion, two bands: the broad brightness blended with smooth weights, the detail with each pixel's own), optionally keeping the frames. The first, single-band fusion (as in the person's other app) left a bright halo around the emulator scene's TV; two bands remove it (build/r16_hdrproto.py tried the variants on the same four frames). To verify: Release050Test.bracketsTakeExactlyTheFramesAskedFor, exposureFusionTakesEachPartFromTheFrameExposedBestThere, exposureFusionLeavesNoHaloAroundAHighContrastObject (each fails with its rule reverted, build/r16_revert.py). Emulator 2026-12-23: a bracket of 3 saved, an HDR of exactly 4 exposures fused in 341 ms. **Real phone:** the fusion time at 12 MP; frames aren't aligned, so hand-held HDR may ghost. |
| 280 | Feature | Photo: self-timer with a countdown. Asked 2026-12-23. | Fixed 2026-12-23: off / 2 / 5 / 10 s (the Timer tool, Settings); the countdown shows large on the picture and in the shutter, which cancels it. To verify: Release050Test.timerIntervalAndLongExposureRules; emulator 2026-12-23: the 2 s timer take, and a 5 s countdown screenshot. |
| 281 | Feature | Photo: burst. Asked 2026-12-23. | Fixed 2026-12-23: 5 / 10 / 20 / 30 pictures through the engine's burst. To verify: emulator 2026-12-23: a burst of 5 saved. **Real phone:** how fast. |
| 282 | Feature | Photo: long exposure (light trails and stars keep the brightest pixel; water averages; bulb adds the light up). Asked 2026-12-23. | Fixed 2026-12-23: the video stream's frames stacked on the GPU in a half-float framebuffer where the GPU has one (brightest pixel, running average, or added up), shown live in place of the picture, for 5-60 s or until pressed again, with auto exposure locked where the lens can; saved as JPEG (or the chosen processed format) at the stream's size, not the sensor's: a stack can't come from the still stream. To verify: emulator 2026-12-23: 48 frames in 3 s for light and for water, half float, the picture upright. **Real phone:** light trails at night. |
| 283 | Feature | Photo: interval pictures. Asked 2026-12-23. | Fixed 2026-12-23: every 2-60 s, 10 / 30 / 100 pictures or until stopped. To verify: Release050Test.timerIntervalAndLongExposureRules; emulator 2026-12-23: pictures 2 s apart until the test stopped the run. |
| 284 | Feature | Photo: shapes 4:3, 16:9, 1:1, 3:2, 2.39:1. Asked 2026-12-23. | Fixed 2026-12-23: the largest camera picture of the shape (1 % tolerance), else the one keeping the most pixels, cropped; a DNG keeps every pixel with the crop as DefaultCrop. To verify: Release050Test.picturesAreTheLargestOfTheirShapeElseCropped (fails with an exact-shape rule, build/r16_revert.py); emulator 2026-12-23: a 16:9 HEIC from a 1280x720 picture, a 2.39:1 JPEG of 536x1280 upright. |
| 285 | Feature | Photo presets ('Night photo', 'Landscape RAW', 'Portrait' and so on). Asked 2026-12-23. | Fixed 2026-12-23: Night photo (HDR of 5, 2 s timer), Landscape RAW (RAW + JPEG, 3:2, 2 s timer), Portrait, Action burst, Light trails, Smooth water; each preset holds its mode and loading it switches to it; an upgrade adds the photo set once (deleted video presets stay deleted). To verify: Release050Test.photoPresetsShipWithTheirModeAndComeOnceOnUpgrade (fails with every shipped preset re-added, build/r16_revert.py). |
| 286 | Feature | Slow motion: 120/240 fps through a constrained high-speed session where the phone offers it (re-opens #162). Asked 2026-12-23. | Fixed 2026-12-23: the lens's high-speed rates are offered on the frame-rate ruler again; such a take is a direct take (#261) whose encoder surface is the recording output of the high-speed session (engine change, ATTRIBUTION.md), captured at 120/240 and played at 30 or 24 fps (slowed) or its own rate (Settings > Slow motion plays at); no sound when slowed. To verify: Release050Test.slowMotionAndTimelapseRates; the emulator lists no high-speed rates, so only the direct-take path is shown there (#261's run). **Real phone:** phone-test's slowmo120 and slowmo240 takes. |
| 287 | Feature | Timelapse video. Asked 2026-12-23. | Fixed 2026-12-23: a frame every 0.5-30 s played at the frame rate, through the pipeline (so looks still apply), no sound; chosen in the frame-rate panel or Settings. To verify: Release050Test.slowMotionAndTimelapseRates; emulator 2026-12-23: a 6 s take with a frame every 0.5 s gave a 500 ms clip (12 frames at 24 fps). |
| 288 | Feature | Camera modes A / P / M / C1 / C2 from the person's other app (ISO or shutter by hand: M; all automatic: A; C1/C2 keep settings). Asked 2026-12-23. | Fixed 2026-12-23: the Exposure panel's second row: A (everything automatic), P (auto exposure, the rest kept), M (manual exposure at what the camera measures), C1, C2, Save C1, Save C2; the lit one follows what is set by hand. In Reelmark a manual ISO is a manual exposure (the camera's AE is all or nothing), so ISO by hand gives M. To verify: Release050Test.exposureModesFollowWhatIsSetByHand; emulator 2026-12-23: the row (screenshot). |
| 289 | Feature | More tap and long-press actions (shutter, hide the controls, exposure up/down by half stops; focus, reset), a settable hold time (250-1500 ms) with the lock shown at the marker, and a clean screen. Asked 2026-12-23. | Fixed 2026-12-23: Settings > A tap / A long press offer them; the long press is timed by Settings > Long press takes; 'Hide or show the controls' leaves the picture, the button and the tabs; the AE/AF lock label sits at the marker (0.4.0). To verify: Release050Test.theNewTapAndLongPressActions. **Not run by hand on the emulator**; a real phone by hand. |
| 290 | Feature | Volume keys: shutter, zoom, exposure, ISO, focus. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Volume keys: nothing, the phone's volume (default), record / take a picture, zoom, exposure, ISO, focus (up +1, down -1, held repeats); the old record toggle carries over. To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine. **Real phone:** the keys by hand. |
| 291 | Feature | The clip's size line (Mb/s, MB/min, GB/h) and a bitrate from bits per pixel. Asked 2026-12-23. | Fixed 2026-12-23: the frame-rate panel's resolution row ends with MB a minute (TalkBack reads the whole line); Settings > Bitrate 'Auto (from the picture size and codec)'. To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine; emulator 2026-12-23: the panel (screenshot). |
| 292 | Feature | Sound input choice: auto, built-in, camcorder, unprocessed, voice. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Input adds Automatic and Voice (noise and echo reduced). **Real phone:** each input recorded. |
| 293 | Feature | 20 accent swatches and the phone's own colour. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Accent colour: Reelmark's 7 and the 17 colours of the person's other app, and 'The phone's own colour' (Android 12+ wallpaper accent). To verify: the list in Settings; not screenshotted this round. |
| 294 | Feature | Monitoring from the person's other apps: a 120 Hz level, grids and frame shapes. Asked 2026-12-23. | Fixed 2026-12-23: the level's sensor at 120 Hz; frame guides add 16:9 and 3:2 (2.39, 1.85, 4:3, 1:1, 9:16 were there); thirds, 4x4, golden, diagonals and centre grids, three histogram styles, zebras with a level and false colour were there (0.4.0 and before). Open parts: #298. |
| 295 | Feature | Back twice to leave. Asked 2026-12-23. | Fixed 2026-12-23: on the bare camera screen the first back says 'Back again to leave Reelmark'; a second within 2 s leaves (Settings > Back twice to leave). 'First tap closes menus' was there (a tap on the picture with a panel open only closes it). To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine; emulator 2026-12-23 (build/r16_panels.py): 'back: CLOSE_PANEL', 'back: once more to leave', 'back: leaving'. |
| 296 | Camera | After a switch between Photo and Video a focus distance of 0 was saved as an integer, and the next camera start crashed (High). Found 2026-12-23, 0.5.0 work. | Fixed 2026-12-23: each mode's settings go back with their own types, and a value saved wrongly by an earlier build is repaired at start. To verify: Release050Test.aFocusDistanceOfZeroSurvivesTheModeSwitch (fails with the old restore, build/r16_revert.py). |
| 297 | Feature | Track mode for VFX: video with the phone's motion (poses CSV) and the lens intrinsics (JSON). Asked 2026-12-23. | Open: not built this round. |
| 298 | Feature | Noise-robust focus peaking (blur, Laplacian, noise floor) with adjustable sensitivity, from the person's other app. Asked 2026-12-23. | Open: Reelmark's peaking is the engine's, with ten colours and two styles but no sensitivity; needs Reelmark's own edge filter. |
| 299 | Feature | Fractional rates 23.976 and 29.97 (timestamps rewritten), and VP9 in WebM. Asked 2026-12-23. | Open: MediaRecorder takes whole frame rates only and Reelmark records MP4; both need a muxer of Reelmark's own. |
| 300 | Feature | Preview layouts (between bars, full screen, full screen with surroundings) and modern / retro styles. Asked 2026-12-23. | Open: not built this round. |
| 301 | Feature | Colour profiles through the camera's tone curve (Standard, Flat, Log low, Log, Log strong) with a matching view LUT. Asked 2026-12-23. | Open: RM Log (camera curve or GPU) and Flat exist as picture styles (#274); the low and strong log variants and their view LUTs are not built. |
| 302 | Media | Photos aren't listed in Media (Low). Found 2026-12-23, 0.5.0 work. | Open: photos go to Pictures/Reelmark and show in the phone's gallery; Media lists clips only. |
| 303 | Privacy | The published 0.4.0 commit names the test phone's GPU family in the issue list and one code comment (Low). Found 2026-12-23, 0.5.0 work (the new privacy rule). | Open: both are fixed in the files now; whether to rewrite the published history is the person's decision. |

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

### - [x] 113. '4K' clips are upscaled from a stream of at most 1920x1440 (Medium)

- **Status:** Fixed 2026-12-22. The pipeline's stream is chosen by the clip's size (LensCatalog.streamLimitFor): at least the old 1920x1440 and up to the clip's long side, so a 3840 clip gets a stream up to 3840 a side above LEGACY; LEGACY stays within 1080p. Once the camera is set up the clip size is known: it is remembered per lens and resolution and the camera is reopened once with the larger stream. When even the largest stream can't fill the clip, Reelmark says so once ('This lens gives WxH for a ... clip here: the picture is scaled up').
- **Found:** 2026-12-22, review cycle 3

`LensCatalog.kt:313-357; CineActivity.kt:838-863` (recordSpec) (found in LensCatalog.java:356-357, CineActivity.recordSpec 889-895): The pipeline input is capped at 1920 wide (1080p on LEGACY), so a 3840x2160 clip has about 1080p detail; in portrait the 16:9 crop is 1440x810 scaled up ~2.7x.

**Fix:** Derive the stream limit from the chosen recording size (PRIV preview + PRIV at max recording size is guaranteed on LIMITED and above); keep the cap on LEGACY only, or offer only sizes the pipeline can fill. **Test:** LensCatalogTest: a 4K spec on non-LEGACY picks a stream at least 3840 wide; at 4K the 'recording stream WxH' log is at least the clip size.

**To verify:** unit tests LensCatalogTest.fourKClipsGetAFourKStream (3840x2880 for a 4K clip, 1920x1440 for 1080p, LEGACY within 1080p) and streamFillsTheClipOrNot. Observed on the emulator 2026-12-22: the emulator only offers 720p: no reopen at start, and in portrait the log says 'clip 1280x720 is cut from 960x540 of the stream' with the message shown once. A real 4K phone is still to check. Known limit: in portrait a landscape clip is cut from the stream's short side, so 4K in portrait would need a stream of 5120 x 3840.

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

### - [x] 165. Turning AE lock, the torch or a processing mode off doesn't reach the camera (Medium)

- **Status:** Fixed 2026-12-23. The engine remembers every key the app has applied (`reelmark_applied_keys`, filled by `Camera2Settings.applyExtraKeys`). `reapplyReelmarkSettings()` gives each dropped key the camera's own value (from a fresh TEMPLATE_RECORD or PREVIEW request, then the engine's `setupBuilder`) and logs which ('Reelmark keys given back to the camera: ...').
- **Found:** 2026-12-23, review cycle 5

`CameraController2.java:444-455; Camera2Settings.java:134-143; CineActivity.kt:280-301; ControlPanel.kt:483-486`: applyRequestKeys rebuilds extra_request_keys with only the keys that are on, and reapplyReelmarkSettings sets only those on previewBuilder; a dropped key keeps its old value. AE lock on then off leaves exposure locked while the chip shows unlocked; the torch stays lit after Torch off; going back to the camera's own noise reduction, sharpening, fringe or tone-curve quality does nothing, until the camera reopens.

**Fix:** Remember the keys applied last time; for each key that is gone restore the engine's value (setupBuilder or a fresh template plus setAEMode/setAutoExposureLock/setTonemapProfile), then apply the current keys. **Test:** Emulator (lists AE lock): lock, change scene, unlock: captureResult exposure changes again. Code read that no key survives once out of the map. Real phone: torch on then off goes out.

**To verify:** emulator 2026-12-23: Settings > Noise reduction Off, then Camera default: 'request keys for Back 14mm: android.noiseReduction.mode=0', then 'none' and 'given back ... =0' (this lens's own template is Off too); sharpening the same. After a switch to Front W 27mm, the dropped key came back as that camera's template value (1), not the app's 0. **Real phone:** no emulator lens lists AE lock or a torch. Check AE lock on then off (the exposure follows the scene again) and torch on then off (it goes out).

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

### - [x] 242. TalkBack can't reach the camera screen's drawn controls (Medium)

- **Status:** Fixed 2026-12-23: the readouts, the tool icons, the option and lens chips and the tabs each give TalkBack one virtual node per item (`ui/ItemNodes`, an AccessibilityNodeProvider): its label ('Shutter 1/100, auto', 'Monitoring tools', 'F2 27mm', 'Media'), enabled and selected state, its place on the screen, a click action that does what a tap does, and touch exploration. Icon-only tool chips are named. The ruler is a slider named with its value ('ISO 200') with scroll forward/backward one tick, reported as a settled change.
- **Found:** 2026-12-23, review cycle 12

`ui/Hud.kt:340, 454, 549, 554, 697; ui/RulerView.kt:25`: ReadoutStrip, IconBar, ChipRow, TabBar and RulerView draw several items each and pick by touch position, with no content description, focus or node provider (IconBar's descriptions are never used); only the record button is described. With TalkBack a person can record but can't reach the Media and Settings tabs, the readouts, tools, lens chips or any ruler.

**Fix:** Give each multi-item view an AccessibilityNodeProvider with one virtual node per item (label, enabled/selected, ACTION_CLICK → onItem); RulerView gets a description with its value and ACTION_SCROLL_FORWARD/BACKWARD one tick. **Test:** Emulator with TalkBack: uiautomator dump lists clickable 'Camera', 'Media', 'Settings', the tool icons and readout cells; a hook performing ACTION_CLICK on Media opens it; ACTION_SCROLL_FORWARD on the ISO ruler moves one tick.

**To verify:** Emulator 2026-12-23 with TalkBack on (`build/r13_a11y.py`, `build/r13_a11y2.py`): uiautomator dump of the camera screen lists clickable nodes Record, Lens 14mm, Fps 24, Shutter 1/100 auto, Iris f4.0, Iso 200 auto, Wb 6600K auto, Tint 0 auto, the eight tools (Slate, Zoom, Stabilisation, Exposure auto, Focus auto, Monitoring tools, LUT, Still) and Camera (selected), Media, Settings, each at its drawn place. The hook `--ez a11y_click_media true` clicked the Media node: 'accessibility click on the Media tab's node: true, tab now 1', Media shown (screenshot). The ISO ruler is a scrollable SeekBar node 'ISO 200'; `--ez a11y_ruler_step true` clicked the ISO readout's node and scrolled the ruler: "ruler 'ISO 200' scrolled forward true -> 'ISO 250', ISO setting 250". In both landscape directions the side rails' nodes (tabs, tools, readouts) sit where they are drawn. **Real phone with TalkBack:** swiping through the camera screen and double-tapping each control.

### - [x] 247. README still says 'Status: early (0.1)' while the releases are at 0.2.x (Low)

- **Status:** Fixed 2026-12-23: README says 'early (0.2)' and points to the Releases page; PHONE-TESTING's example uses reelmark-<version>-debug-with-test-hooks.apk.
- **Found:** 2026-12-23, review cycle 12

`README.md:17; docs/PHONE-TESTING.md`: The status line hasn't changed since 0.1.0, and PHONE-TESTING's example names the 0.1.0 APK, so a newcomer sees two versions.

**Fix:** Say 'early (0.2)' or point to the Releases page; use reelmark-<version>-debug-with-test-hooks.apk in the example. **Test:** grep finds no stale 0.1 version in README.md or docs/PHONE-TESTING.md.

**To verify:** grep finds no stale 0.1 version in README.md or docs/PHONE-TESTING.md.

## Review cycle 13 findings in full

### - [x] 248. The phone run falls back to the ultra-wide when the main lens's list take fails, and can pick a different lens than the app (Low)

- **Status:** Fixed 2026-12-23: phone-test.sh passes --ez main_lens true with the parsed index for the main-lens takes, the manual launch and the reset, so 0.3.0 and later pick by the app's own rule; the parsed index stays as the fallback for older APKs and is logged for comparison.
- **Found:** 2026-12-23, review cycle 13

`tools/phone-test.sh:175, 182-192`: MAIN is guessed from the names the lens list returned; when the W lens's list take fails (the #232 case) the nearest-26 mm rule picks the ultra-wide, and with two back lenses between 20 and 45 mm the script takes the first W while LensCatalog.mainBack takes the one nearest 26 mm.

**Fix:** Pass --ez main_lens true (0.3.0 and later) for the main-lens takes, the manual launch and the reset, keeping --ei lens as the fallback for older APKs and logging the parsed index only for comparison. **Test:** Fake-adb run with the W lens's list take failing: the later launches carry main_lens true and record on 'Back W 24mm'; on a phone the 'main lens for the test' log line matches rec-hevc.json.

**To verify:** bash -n and the launch lines read; a fake-adb run with the W lens's list take failing next cycle.

### - [x] 249. README's status line names 0.2 while the release is 0.3.0 (Low)

- **Status:** Fixed 2026-12-23: README's status line no longer names a version and points to the Releases page.
- **Found:** 2026-12-23, review cycle 13

`README.md:17`: #247's fix wrote another fixed version the same day the version became 0.3.0, so the mismatch comes back with every minor version.

**Fix:** Drop the number and point to the Releases page. **Test:** grep finds no version in README.md that differs from build.gradle's versionName.

**To verify:** grep finds no version number in README's status line.

### - [x] 250. Inside Media and the Slate card, TalkBack can reach only the clip tiles, which have no names (Medium)

- **Status:** Fixed 2026-12-23: Media's header (the clip-lists toggle, Import a clip, Select clips, Sort: …; in select mode Share selected clips, Delete selected clips, Done selecting), its sidebar (All clips / Good takes with their counts, the one shown selected) and the Slate card (Close slate, the page dots, Slate for, Lens, each stepper as 'Reel 1, decrease' / 'Reel 1, increase', Interior, Exterior, Day, Night, the good-take key, and page 2's Project, Director, Camera letter, Camera operator) each give TalkBack one node per action through ItemNodes, in the app's own words; the card's taps and nodes go through one list of spots. Each tile is named (name, length, slate, 'good take', 'selected' / 'not selected') and takes TalkBack's click as a tap; the grid is named 'Clips'. While Media, Settings or the Slate card covers the camera screen, the camera controls under it are hidden from TalkBack (`refreshAccessibilityCover`), and an open Settings page hides the rows under it.
- **Found:** 2026-12-23, review cycle 13

`MediaScreen.kt:318-393, 396-432, 444-525; SlateScreen.kt:49-83, 210-253`: Media's header (sidebar toggle, Import, Select, Sort; Share, Delete, Done in select mode) and sidebar are single self-drawn Views with no description, click or node provider, and tiles have no description; the Slate card is clickable with no label and no nodes, so its steppers, INT/EXT, DAY/NIGHT, 'Mark last clip as good take' and page 2 can't be used. A TalkBack user reaches Media through #242's tab and can select a tile but not delete, share, import, sort or filter.

**Fix:** Give Header, Sidebar and Card ItemNodes providers (one node per action or stepper, named in the app's words), and each tile a description (name, length, slate, good take, selected). **Test:** Emulator with TalkBack: the Media dump lists the sidebar, Import, Select, Sort (and Share/Delete/Done in select mode) and named tiles; a hook clicking the Slate's 'Take, increase' node raises the take.

**To verify:** Cycle13Test.mediaTilesAreNamed. Emulator 2026-12-23 with TalkBack on (`build/r14_a11y.py`, `build/r14_cover.py`, compressed dumps): Media lists 'Clip lists', 'Import a clip', 'Select clips', 'Sort: Newest first', 'Clips' and named clickable tiles ('RM_20261223_100934, 0:02, R1 S1 T31 INT DAY'); with the sidebar open 'Hide clip lists', 'All clips, 420 clips' (selected), 'Good takes, 0 clips'; in select mode 'Share selected clips', 'Delete selected clips', 'Done selecting' and tiles '…, selected' / '…, not selected'; no camera control is reachable under Media or the Slate card. The hook `--ez a11y_slate_take true` clicked the card's node: "accessibility click on the slate's node 'Take 31, increase': take 31 -> 32" (a first try matched 'Take 32, decrease' first and lowered it; the hook now asks for the increase). The card's nodes follow its landscape layout in both directions (`build/r14_land.py`). **Real phone with TalkBack:** swiping through Media and the slate by hand.

### - [x] 251. After Settings > Reset the next start opens a different lens: the lens in use is never saved (Low)

- **Status:** Fixed 2026-12-23: **Choice made: Reset keeps the lens in use.** The lens in use is saved at once whenever the settings are replaced (Reset, a preset; `keepCurrentLens`), before a bit-depth rebuild can read them, so the screen and the next start open the same lens. The lens a start opens comes from one rule (`LensCatalog.toOpen`).
- **Found:** 2026-12-23, review cycle 13

`CineActivity.kt:153, 166-167, 248-250; Prefs.kt:208-226; SettingsScreen.kt:647-651, 670-673`: saveLensId returns an editor that settingsReplaced never applies, so after Reset (which clears camera_id) the screen stays on the front or tele lens but the next cold start opens the main back lens; with HEVC 10-bit chosen, Reset's bit-depth rebuild jumps to the main lens at once.

**Fix:** Apply the editor in settingsReplaced (or decide that Reset goes back to the main lens and set it at once in reapply). **Test:** Unit test of a pure 'lens to open' rule; emulator: select Front W, Reset, force-stop, cold start: the front lens opens (or the main lens immediately, if that rule is chosen).

**To verify:** Cycle13Test.theLensToOpen (the stored lens kept; nothing stored: the main lens). Emulator 2026-12-23 (`build/r14_reset.py`): Front W 27mm chosen, frame rate set to 30 as a marker, Settings > Reset all settings > Reset (the dialog read, the frame rate back to 24): saved camera_id 0 / physical_id 4 (Front W), and the cold start after a force-stop opened 'Front W 27mm (1/4) … <- selected'.

### - [x] 252. During a take with a proxy, the time-left readout runs well past the point where the storage guard stops it (Low)

- **Status:** Fixed 2026-12-23: the time-left readout counts from what the storage guard lets a take use, the free space less the reserve and less the proxy bytes still to be written (`ClipRecorder.usableBytes`), and during a take goes by whether it really has a proxy (`recordingWithProxy`). The storage card also tells TalkBack the time left and the free space.
- **Found:** 2026-12-23, review cycle 13

`CineActivity.kt:1613-1625; Formats.secondsLeft`: The readout divides all free space by (video + audio + 2 × proxy), but the guard stops at reserve + proxy pieces already recorded, so the gap (R + P)/(v+a+2p) grows with the take: a 4K 50 Mbit/s proxy take still shows ~1:25 left when 'storage is full' ends it after 10 minutes. lastSpec.proxy is also the setting, not the take's real proxy.

**Fix:** While recording pass free − reserve − pendingProxyBytes (and minus the reserve when idle) to secondsLeft through a pure helper, and use startedWithProxy during a take. **Test:** Unit test: 700 MB free, 470 MB of pieces, 50 Mbit/s + proxy → ~3 s; emulator: ~260 MB free, proxy take: the readout reaches 0:00 within a second or two of the guard's stop.

**To verify:** Cycle13Test.theTimeLeftEndsWhereTheGuardStops (700 MB free, 470 MB of pieces, 50 Mbit/s with a proxy: 3 s; fails with all free space counted, checked by reverting 2026-12-23, `build/r14_revert.py`). Emulator 2026-12-23 (`build/r14_full.py`): the disk filled to about 205 MB free, a proxy take: 'time left 6 s … 3 s … 1 s … 0 s' (206 → 204 MB free, 3.7 → 4.4 MB of proxy to write), then 'storage guard: 204 MB free, 4 MB of proxy pieces' stopped the take a second after the readout reached 0; the proxy was written. **Real phone:** a long 4K proxy take.

### - [x] 253. Settings rows, choice ticks and the panel's LOCK/AUTO keys don't tell TalkBack their state (Low)

- **Status:** Fixed 2026-12-23: Settings rows read 'title, value' or 'title, on' / 'off' (`SettingsScreen.rowDescription`) and are clickable (TalkBack's click opens or flips them as a tap does); a choice page marks the current option selected; the panel's LOCK / AUTO keys read 'Lock, on' / 'Auto, off' and are selected when on. (A first version read every row's setting as on/off and crashed Settings on the rows that hold text; found by the emulator run below and fixed before the build.)
- **Found:** 2026-12-23, review cycle 13

`SettingsScreen.kt:690-692, 730-740, 752-754; ControlPanel.kt:728-730`: Rows are described by title only ('Also record a small proxy copy' on or off, 'Codec' without its value) and aren't clickable, so ACTION_CLICK does nothing; Choice doesn't say which option is current; SideKey reads 'Lock'/'Auto' either way.

**Fix:** Describe rows as 'title, value' or 'title, on/off' (stateDescription for switches) and make them clickable; Choice isSelected; SideKey isSelected or 'Lock, on'. **Test:** Emulator dump with TalkBack reads 'Also record a small proxy copy, off' and 'Codec, H.264 (AVC)', rows clickable; a hook clicking the proxy row flips the setting.

**To verify:** Cycle13Test.settingsRowsSayTheirValueOrState (fails with the title alone, checked by reverting 2026-12-23). Emulator 2026-12-23 with TalkBack on (`build/r14_settings_a11y.py`): 'Codec, HEVC (H.265)', 'Resolution, 1280x960', 'Also record a small proxy copy, on', 'Record vertical video, off', all clickable; a tap on the proxy row (the click path TalkBack uses) read 'Also record a small proxy copy, off', and back on; the Codec page lists 'H.264 (AVC)' … with 'HEVC (H.265), not available: …' selected, and with it open only the page is reachable.

### - [x] 254. A stored lens that can't be found opens the widest lens, not the main one (Low)

- **Status:** Fixed 2026-12-23: a stored lens that can't be found opens the main lens of the same camera, then the phone's main back lens, never the widest (`LensCatalog.findIn`, used by `find` and the start).
- **Found:** 2026-12-23, review cycle 13

`LensCatalog.kt:215-219; CineActivity.kt:248-250`: find() falls back to the first lens with the same camera index (the logical camera's widest) and then to the first lens, so the 'not found → firstBack()' branch never runs: a renamed or unreadable physical lens after an update opens the ultra-wide.

**Fix:** Use mainBack for find's fallbacks (same camera index, then all), or return null when there is no exact match. **Test:** Unit test with UW 13 / W 24 / T 77 on camera 0: find(0, 'missing') and find(5, null) return W 24.

**To verify:** Cycle13Test.theLensToOpen (UW 13 / W 24 / T 77 on camera 0: find(0, 'missing') and find(5, null) give W 24; fails with the old fallbacks, checked by reverting 2026-12-23). **Real phone:** a lens renamed after an update (this emulator's lenses can't be renamed).

### - [x] 255. TalkBack reads the readouts as 'Wb', 'Iso', 'Fps' (Low)

- **Status:** Fixed 2026-12-23: the readouts are spoken with the rulers' names: 'Frame rate 24', 'ISO 200, auto', 'White balance 6600K, auto' (`ReadoutStrip.spokenName`).
- **Found:** 2026-12-23, review cycle 13

`ui/Hud.kt:379-381; CineActivity.CELL_LABELS; ControlPanel.kt:878-893`: Node labels lowercase the caption and capitalise its first letter, so TalkBack says 'Iso' as a word and 'Wb' as letters, while the ruler for the same control is named 'ISO', 'White balance', 'Frame rate'.

**Fix:** Give each cell a spoken name (reuse the ruler names). **Test:** Emulator dump lists 'White balance 6600K, auto', 'ISO 200, auto', 'Frame rate 24'.

**To verify:** Cycle13Test.readoutsAreSpokenAsTheRulersAreNamed (fails with the caption as a word, checked by reverting 2026-12-23). Emulator 2026-12-23 with TalkBack on: the dump lists 'Lens 14mm', 'Frame rate 24', 'Shutter 1/100, auto', 'Iris f4.0', 'ISO 200, auto', 'White balance 6600K, auto', 'Tint 0, auto'.

### - [x] 256. A take started while the last take's proxy is still being written can fill the storage and lose both proxies (Low)

- **Status:** Fixed 2026-12-23: the proxy bytes still to be written by ended takes are counted app-wide (added when a write-out is queued, removed when it ends) and included in the guard, the next-part check, the press check (now `storageFull`) and the time-left readout.
- **Found:** 2026-12-23, review cycle 13

`rec/ClipRecorder.kt:186, 372-386, 1024; CineActivity.kt:1299, 1592-1600`: pendingProxyBytes counts only the current take's pieces; after a long proxy take finish() queues makeProxies and clears the list, so neither the press check nor the next take's guard counts the bytes still to be written. Recording again at once after a 60-minute 4K take (5.6 GB of pieces) trips B's guard only after ~13 s while the first write-out still needs far more than the reserve: the disk reaches zero and both proxies are lost.

**Fix:** Keep a recorder-wide count of proxy bytes still to be written (added when makeProxies is queued, removed in its finally); include it in pendingProxyBytes and use storageFull for the press check. **Test:** Unit test of the sum rule (queued 470 MB, current 0, 400 MB free → full); emulator hook holding makeProxies, then a second press with free_bytes just above reserve + the first pieces is refused or stops at once.

**To verify:** Cycle13Test.proxyBytesStillToBeWrittenCount (470 MB queued, 400 MB free: full; fails with only the take recording counted, checked by reverting 2026-12-23). Emulator 2026-12-23 (`build/r14_256.py`): free space faked 1 MB above the reserve, a take with a proxy whose write-out is held 20 s (`proxy_delay_ms`): it ended at its part limit with 0.9 MB of proxy queued; a second press then started a take that the guard stopped after 0.7 s ('storage guard: 201 MB free, 1 MB of proxy pieces to write out'), counting the first take's proxy; without the fix it would have counted only its own empty pieces and run on. **Real phone:** recording again at once after a long 4K proxy take.

### - [x] 257. In landscape TalkBack finds an unlabelled dead button in the tool rail, over the record button (Low)

- **Status:** Fixed 2026-12-23: ItemNodes makes no node for a slot that isn't an item (no icon and no name: the record button's gap in the landscape tool rail), so TalkBack never stops on an unlabelled dead button.
- **Found:** 2026-12-23, review cycle 13

`CineActivity.kt:639-640, 2154; ui/Hud.kt:517-530; ui/ItemNodes.kt:46-64`: TOOL_ORDER_LANDSCAPE's fifth entry is -1 (the record button's gap); its description is '' (not null), so ItemNodes still makes a focusable clickable node with no label over the record button: TalkBack stops on 'Unlabelled, button' and a double tap does nothing. The #242 dump script hid it by printing only labelled nodes.

**Fix:** Let ItemNodes skip such slots (index only real items) or mark them not focusable and not clickable. **Test:** Landscape dump with TalkBack: the tool rail has exactly eight clickable nodes, all labelled, none inside the record button.

**To verify:** Cycle13Test.theRecordButtonsGapGetsNoNode (eight nodes for the nine slots; fails with every slot an item, checked by reverting 2026-12-23). Emulator 2026-12-23 with TalkBack on, landscape: the tool rail has exactly eight clickable nodes, all labelled (Monitoring tools, Focus auto, Exposure auto, LUT, Still, Stabilisation, Zoom, Slate), and none in the gap where the record button sits.

## Real-phone run (2026-12-23) and the 0.4.0 requests in full

### - [x] 258. Held upright, the camera screen shows only a small landscape 16:9 box: no vertical view at all (High)

- **Status:** Fixed 2026-12-23: a new setting, Settings > Clip shape, defaults to 'Follow how the phone is held' (ClipShape): held upright the clip is vertical (9:16), sideways landscape (16:9), lying flat or not known yet it follows the screen; 'Always landscape (16:9)' keeps landscape clips while upright and 'Always vertical (9:16)' the old vertical setting (an old 'Record vertical video' is carried over). Upright with a vertical clip the picture fills the screen's width and nearly all its height, showing the whole frame recorded, with the timecode and readouts over its top and the panel, tools and record row over its bottom (or below it where the screen leaves room). A take keeps the shape it started with; a turn between takes lays the screen out again and prepares the next clip.
- **Found:** 2026-12-23, real-phone run

The person: 'I can't get a vertical view at all while holding the phone vertically.' Every take of the run was landscape in a 16:9 box upright.

### - [x] 259. Every clip is a small crop of the camera picture blown up: 'clip 1920x1080 is cut from 1080x608 of the stream' on every take (High)

- **Status:** Fixed 2026-12-23: the clip is the largest 16:9 or 9:16 part of the picture as the phone is held, never larger than that part (ClipShape.size): upright 1080x1920 of a 1920x1080 stream (all of it), sideways 1920x1080; a landscape clip while upright (the setting) is 1080x606, recorded at that size, not scaled up, and says so once. The stream is still chosen for the size wanted (4K asks for a 4K stream); the log names the clip's share of the stream.
- **Found:** 2026-12-23, real-phone run

The log said it on every take, the vertical one too; device_orientation was -1 (the phone lay flat), so the screen's portrait orientation decided, and the landscape clip was cut from the upright frame. The preview also showed a heavy crop.

### - [x] 260. HEVC 10-bit and HLG fell back to H.264 8-bit on a GPU with no 10-bit surfaces (Medium)

- **Status:** Fixed 2026-12-23: an HEVC codec falls back to HEVC 8-bit before H.264, in the recorder's list and the screen's prediction alike (Formats.fallbacks, Formats.recorded).
- **Found:** 2026-12-23, real-phone run

'10-bit recordable not available' on the test phone's GPU; ffprobe of rec-hevc10 and rec-hlg: h264 High, yuv420p.

### - [x] 261. No direct camera-to-encoder path: with no look needed, 10-bit HEVC and HLG could be recorded without the GL pipeline (Medium)

- **Status:** Fixed 2026-12-23 (0.5.0): a direct take: where the GPU can't record HEVC 10-bit or HLG (no 10-bit recordable surfaces, or no HLG tag) and no look or log is wanted, the take's own MediaRecorder surface becomes the camera session's extra output in place of the pipeline (the session is rebuilt when the take is prepared, without reopening the camera), and the camera feeds it only while it records (one repeating-request change at the press). HLG asks the camera for HLG10 where the lens has it. Settings > '10-bit and HLG straight from the camera' (on). What a direct take can't have: a look, a proxy, stills during the take; the clip is the camera's full frame with an orientation tag, and its frames aren't counted (no dropped-frame warning). Engine hooks (marked 'Reelmark', ATTRIBUTION.md): extra_surface_live / setExtraSurfaceLive, extra_is_direct, rebuildSessionForReelmark. To verify: Release050Test.tenBitAndHlgGoStraightFromTheCameraWhereTheGpuCant (fails with the HEVC 10-bit rule reverted, build/r16_revert.py). Emulator 2026-12-23, the path forced with H.264 (`--ez direct true`; the emulator has neither 10-bit nor HLG): 'session rebuilt for a direct take', 'extra surface fed from now' at the press (55 ms press to start), 'not fed' at the stop, the next take prepared with a new surface; the clip 1280x960 tagged to play upright (960x1280) held upright, and landscape and upright held sideways. **Real phone:** phone-test's hevc10 and hlg takes: ffprobe hevc Main 10, yuv420p10le, and for hlg arib-std-b67 / bt2020.
- **Found:** 2026-12-23, real-phone run

The camera lists the 10-bit profile maps, but the GPU gives no 10-bit surfaces, so every 10-bit take went 8-bit.

### - [x] 262. The clips were all 1080p: 4K was never used on a 4K phone, the choice sat only in Settings and 'Best available' meant 1080p (Medium)

- **Status:** Fixed 2026-12-23: the frame-rate panel shows the resolutions this lens records at that rate as chips (4K, 1080p, 720p ...); a tap changes it and reopens the camera. Settings' first choice is named for what it is, 'Default (1080p where offered)'. A test extra `--es resolution 2160` picks the size by its short side (phone-test's 4K take).
- **Found:** 2026-12-23, real-phone run

The engine chooses 1080p when nothing is chosen and saves it; the run never set a size.

### - [x] 263. Stills during a take: HEIC and AVIF saved 1 of 3 (DNG 0 of 3) (Medium)

- **Status:** Fixed 2026-12-23: only the frame grab (10-90 ms) holds the Still tool now; encoding waits in a queue of up to three and runs on its own thread, so a slow HEIC or AVIF no longer turns the next still away; a fourth still while three wait is refused and says so. The record test waits for the queue before writing its summary. DNG during a take stays refused ('Stop recording to take a DNG'): a DNG comes from the camera's RAW stream in the photo mode (#273).
- **Found:** 2026-12-23, real-phone run

From the log: a HEIC encode took 5.4 s and an AVIF 5.2 s on the test phone; the next stills came while the first was still encoding and were dropped (no failure counted). DNG was refused during the take, as designed.

### - [x] 264. The self-test's colour step failed on the test phone's GPU: 65-point LUT identity off by 4.04 (Low)

- **Status:** Fixed 2026-12-23: the identity check compares the same camera frame drawn twice in one GL task, without and with the LUT (FramePipeline.grabPairForTest), so it measures the LUT's precision alone. It used to compare two separate grabs of the live picture, which also differ by the camera's noise and exposure from frame to frame: on the phone's dark test picture (mean 54.8) even the 17-point LUT measured 3.06 when repeated, against 0.21 the first time. The limit (4 levels) stays.
- **Found:** 2026-12-23, real-phone run

selftest.json: 17 tetrahedral 0.21, 17 trilinear 3.04, 33 3.87 / 3.66, 65 4.04 (FAILED), 17 again 3.06.

### - [x] 265. Changing the frame rate briefly snaps back to 24 fps (Medium)

- **Status:** Fixed 2026-12-23: while the camera reopens for a new rate (no camera for a moment), the panel offers the rates this lens offered when open (ControlPanel.fpsWhileReopening), so the ruler no longer falls back to the safe list (30 fps and below) and shows 24.
- **Found:** 2026-12-23, the person's request

The ruler rebuilt during the reopen with only 24-30 fps offered, so 60 wasn't found and the first value showed.

### - [x] 266. In landscape the controls overlap near the record button (Low)

- **Status:** Fixed 2026-12-23: the record button has the two middle slots of the landscape rail and is never taller than they are (CineActivity.landscapeRecordSize).
- **Found:** 2026-12-23, the person's request

The button was 1.5 slots tall in one slot, so it pressed on the tools above and below on a 1080x2340 screen.

### - [x] 267. 'Keep the current orientation' doesn't hold (Medium)

- **Status:** Fixed 2026-12-23: turning the lock on saves the screen's rotation then, and the lock requests exactly that orientation, also after a restart (SettingsScreen.lockedOrientation); it used to request 'locked', which locks whatever orientation the app happens to start in.
- **Found:** 2026-12-23, the person's request

### - [x] 268. The Android back gesture doesn't work (Medium)

- **Status:** Fixed 2026-12-23: back is delivered through OnBackInvokedCallback on Android 13 and later (the manifest opts in; newer Android may not call onBackPressed at all) and keeps onBackPressed for Android 11-12. It closes the slate, then a Settings page, then leaves Media or Settings for the camera, then closes the open panel, and only then leaves the app.
- **Found:** 2026-12-23, the person's request

### - [x] 269. Too much empty space on the main screen: a bigger picture and denser controls wanted (Low)

- **Status:** Fixed 2026-12-23 with #258: upright, the picture fills the width and the controls lie over it instead of below a small box; sideways the layout was already edge to edge.
- **Found:** 2026-12-23, the person's request

### - [x] 270. Tap to focus and tap-and-hold aren't visible; what they do should be a setting

- **Status:** Fixed 2026-12-23: a tap draws a focus marker where the finger touched (its colour follows the focus); a long press locks focus and exposure and shows 'AE/AF lock' on the picture until a tap or another long press releases it. Settings: 'Touch on the picture' (on/off), 'A tap on the picture' (Nothing / Focus there / Focus and expose there), 'A long press on the picture' (Nothing / AE/AF lock). Without a tap, continuous autofocus follows the subject. Two engine changes (marked 'Reelmark', ATTRIBUTION.md): the app can take a touch for itself, and a tap may focus without metering.
- **Found:** 2026-12-23, the person's request

### - [x] 271. A level: horizon and tilt, a few styles, in both modes, in the accent colour when level

- **Status:** Fixed 2026-12-23: Settings > Level: Off / Horizon line (default) / Horizon line and tilt / Bubble / Edge marks, from the gravity sensor, as the screen is turned (Level); in the accent colour within 1 degree; lying flat it shows tilt only.
- **Found:** 2026-12-23, the person's request

### - [x] 272. More focus-peaking colours; UI customisation: accent colour, readouts shown, grid types, overlay opacity, histogram style, left-handed layout

- **Status:** Fixed 2026-12-23: peaking in ten colours (white, red, green, blue, yellow, cyan, magenta, orange, the accent, black); a Settings section SCREEN: Accent colour (amber, coral, lime, cyan, blue, violet, white; the text on it dark or white by brightness), Overlay opacity (40-100%), Histogram (colour, brightness, outlines), Readouts shown (all seven, exposure, minimal; a hidden cell takes no room and has no TalkBack node), Left-handed (sideways, the screen laid out mirrored, the controls on the left); grids: thirds, 4x4, golden, diagonal, cross, dot. Changing the accent or the opacity rebuilds the screen.
- **Found:** 2026-12-23, the person's request

### - [x] 273. A photo mode and a video mode: full manual, RAW/JPEG/RAW+JPEG, bracketing, timer, burst, long exposure, interval, aspect ratios, photo-sized output; 4K/60/slow motion and timelapse video

- **Status:** Fixed 2026-12-23 (0.5.0): the Photo mode and the video extras, one row each: #276-#285 (Photo), #286 slow motion, #287 timelapse; 4K and 60 fps were done in 0.4.0 (#262). To verify: the rows named.
- **Found:** 2026-12-23, the person's request

### - [x] 274. Free looks and presets: at least 12 LUTs, picture styles, shipped presets for both modes

- **Status:** Fixed 2026-12-23 for video: 18 built-in looks, all Reelmark's own (RM Log to Rec.709, Soft, Rich, Mono, and new: Film, Cine Warm, Cine Cool, Bleach, Teal and Orange, Mono Contrast, Mono Warm, Pastel, High Contrast, Faded, Day for Night, Vivid, Portrait, Landscape; Looks.kt gains warmth, shadow and highlight tints and lifted blacks, docs/COLOUR.md), shown four at a time in the LUT tool; Settings > Picture style (Standard, Neutral, Vivid, Portrait, Landscape, Monochrome, Flat, RM Log, RM Log with Film on screen, HLG where it records); shipped presets Cinema 24p log, Film look 24p, Vlog 30p, Sports 60p, added once, deletable (Settings > Delete a preset) and restorable (Restore the shipped presets). The photo presets come with the photo mode (#273).
- **Found:** 2026-12-23, the person's request

### - [ ] 275. The camera screen sends accessibility content-change events about twice a second while the camera runs, so uiautomator can't dump it after the first seconds (Low)

- **Status:** Open: two of the causes are fixed (the bars announce only a real change; the storage card's description changes once a minute, not every second); a plain View and the preview's FrameLayout still report a subtree change about once a second. To find: which view's change it is.
- **Found:** 2026-12-23, 0.4.0 work

Found while checking 0.4.0 on the emulator: `uiautomator dump` answers 'could not get idle state' a few seconds after the start (it works in the first second); `uiautomator events` shows TYPE_WINDOW_CONTENT_CHANGED from android.view.View and android.widget.FrameLayout about once a second.

## 0.5.0 requests in full

### - [x] 276. A dedicated Photo mode: a clear Photo / Video switch, each mode with its own settings, pictures from the camera's still and RAW streams (not video-frame grabs)

- **Status:** Fixed 2026-12-23: the tab bar is Photo | Video | Media | Settings; Photo runs the engine's photo session (preview + JPEG, + RAW for the RAW formats) with no recording pipeline and no microphone, and the full picture size of the chosen shape; Photo and Video each keep their exposure, white balance, focus, monitoring tools and level (ModeSettings); the big button is a shutter; Photo's tools are Drive, Timer, Format and shape, Zoom, Exposure, Focus, Monitoring; the picture box takes the photo's shape (3:4 upright for 4:3). To verify: Release050Test.photoAndVideoKeepTheirOwnSettings, aFocusDistanceOfZeroSurvivesTheModeSwitch, theTabBarHasPhotoAndVideo, eachModeHasItsOwnTools. Emulator 2026-12-23 (build/r16_photo.py, build/r16_ui.py): a JPEG of 1280x960, this emulator's full sensor size, 397 ms from press to capture; screenshots upright and in both landscape directions. **Real phone:** full-size pictures (12 MP and more), shutter lag.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 277. Photo: full manual control (ISO, shutter, white balance in Kelvin, manual focus, EV)

- **Status:** Fixed 2026-12-23: the readouts and rulers of Video work in Photo; the shutter ruler runs from 30 s to 1/16000 within the lens (no longer one frame at most in Photo); the frame-rate readout shows exposure compensation (EV) and opens its ruler. To verify: emulator 2026-12-23: the EV readout and ruler (screenshots); the emulator's lens stops at 0.3 s. **Real phone:** a 1 s and longer manual exposure.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 278. Photo: JPEG, RAW (DNG), RAW + JPEG and the other still formats; the DNG from RAW16 with the camera's black/white levels, colour matrices and orientation (the test phone saved 0 of 3 DNGs, #263)

- **Status:** Fixed 2026-12-23: Reelmark's own DngWriter (uncompressed CFA DNG 1.4 from the RAW16 rows): this frame's dynamic black and white levels (else the camera's pattern), ColorMatrix1/2, ForwardMatrix1/2, CameraCalibration1/2, the illuminants, the as-shot neutral (green scaled to 1), the engine's EXIF orientation, exposure, ISO, aperture, focal length, the active area and the shape's crop as DefaultCrop; HEIC, AVIF, PNG, WebP and JPEG XL from the camera's JPEG (cropped to the shape where needed). To verify: Release050Test.theDngCarriesTheCamerasLevelsMatricesAndOrientation, dngOrientationFollowsTheTurnAndTheMirror. Emulator 2026-12-23: RAW, RAW + JPEG (2 files), a 1280x960 DNG developed by build/r16_dngcheck.py: upright, right colours; the emulator reported a neutral point of 1023/1023/1023, now scaled. **Real phone:** the DNG in a RAW editor.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 279. Photo: exposure bracketing, and HDR by exposure fusion of 3-6 frames

- **Status:** Fixed 2026-12-23: brackets of 3, 5 or 7 frames 0.7-2 EV apart, HDR of 3-6 (an even count takes one more darker frame; engine change, ATTRIBUTION.md); HDR fuses them in bands (ExposureFusion, two bands: the broad brightness blended with smooth weights, the detail with each pixel's own), optionally keeping the frames. The first, single-band fusion (as in the person's other app) left a bright halo around the emulator scene's TV; two bands remove it (build/r16_hdrproto.py tried the variants on the same four frames). To verify: Release050Test.bracketsTakeExactlyTheFramesAskedFor, exposureFusionTakesEachPartFromTheFrameExposedBestThere, exposureFusionLeavesNoHaloAroundAHighContrastObject (each fails with its rule reverted, build/r16_revert.py). Emulator 2026-12-23: a bracket of 3 saved, an HDR of exactly 4 exposures fused in 341 ms. **Real phone:** the fusion time at 12 MP; frames aren't aligned, so hand-held HDR may ghost.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 280. Photo: self-timer with a countdown

- **Status:** Fixed 2026-12-23: off / 2 / 5 / 10 s (the Timer tool, Settings); the countdown shows large on the picture and in the shutter, which cancels it. To verify: Release050Test.timerIntervalAndLongExposureRules; emulator 2026-12-23: the 2 s timer take, and a 5 s countdown screenshot.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 281. Photo: burst

- **Status:** Fixed 2026-12-23: 5 / 10 / 20 / 30 pictures through the engine's burst. To verify: emulator 2026-12-23: a burst of 5 saved. **Real phone:** how fast.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 282. Photo: long exposure (light trails and stars keep the brightest pixel; water averages; bulb adds the light up)

- **Status:** Fixed 2026-12-23: the video stream's frames stacked on the GPU in a half-float framebuffer where the GPU has one (brightest pixel, running average, or added up), shown live in place of the picture, for 5-60 s or until pressed again, with auto exposure locked where the lens can; saved as JPEG (or the chosen processed format) at the stream's size, not the sensor's: a stack can't come from the still stream. To verify: emulator 2026-12-23: 48 frames in 3 s for light and for water, half float, the picture upright. **Real phone:** light trails at night.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 283. Photo: interval pictures

- **Status:** Fixed 2026-12-23: every 2-60 s, 10 / 30 / 100 pictures or until stopped. To verify: Release050Test.timerIntervalAndLongExposureRules; emulator 2026-12-23: pictures 2 s apart until the test stopped the run.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 284. Photo: shapes 4:3, 16:9, 1:1, 3:2, 2.39:1

- **Status:** Fixed 2026-12-23: the largest camera picture of the shape (1 % tolerance), else the one keeping the most pixels, cropped; a DNG keeps every pixel with the crop as DefaultCrop. To verify: Release050Test.picturesAreTheLargestOfTheirShapeElseCropped (fails with an exact-shape rule, build/r16_revert.py); emulator 2026-12-23: a 16:9 HEIC from a 1280x720 picture, a 2.39:1 JPEG of 536x1280 upright.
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

### - [x] 291. The clip's size line (Mb/s, MB/min, GB/h) and a bitrate from bits per pixel

- **Status:** Fixed 2026-12-23: the frame-rate panel's resolution row ends with MB a minute (TalkBack reads the whole line); Settings > Bitrate 'Auto (from the picture size and codec)'. To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine; emulator 2026-12-23: the panel (screenshot).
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

### - [x] 295. Back twice to leave

- **Status:** Fixed 2026-12-23: on the bare camera screen the first back says 'Back again to leave Reelmark'; a second within 2 s leaves (Settings > Back twice to leave). 'First tap closes menus' was there (a tap on the picture with a panel open only closes it). To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine; emulator 2026-12-23 (build/r16_panels.py): 'back: CLOSE_PANEL', 'back: once more to leave', 'back: leaving'.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 296. After a switch between Photo and Video a focus distance of 0 was saved as an integer, and the next camera start crashed (High)

- **Status:** Fixed 2026-12-23: each mode's settings go back with their own types, and a value saved wrongly by an earlier build is repaired at start. To verify: Release050Test.aFocusDistanceOfZeroSurvivesTheModeSwitch (fails with the old restore, build/r16_revert.py).
- **Found:** 2026-12-23, 0.5.0 work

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
