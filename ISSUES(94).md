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
| Open | 30 |
| Fixed in part | 2 |
| Fixed, not yet verified by a separate check | 62 |
| Total here | 94 |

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

Fix round after review cycle 14 (2026-12-23, 0.5.3): #329-#353 fixed, High first: the RAW reader sized for brackets and bursts (#329), RAW on a lens without it (#330), the direct take's surface left behind in the Photo mode, a pause or a reopen (#331, #332), the direct route's shape, tag, stills, rate and encoder list (#333-#335, #346, #347), lens taps during captures (#336), the DNG's lens shading (#337), Settings' Photo formats (#338), the pause button under a panel (#339), the HEIC/AVIF figures (#340), then #342-#345 and phone-test's #341, #348-#351, #353; #352 is noted in BUILDING.md. #272, #278, #279, #285, #288, #311, #313, #321 and #325, found fixed in part, are completed by those numbers. Every new unit test was checked to fail with its fix reverted (build/r19_revert.py, 16 reverts); the rest have dated emulator runs or offline script checks. The counts are counted from the rows (open; fixed in part with no later 'Completed'; else fixed but not verified): 11 open, 3 fixed in part (#65, #151, #157), 72 fixed but not verified. Version 0.5.3 (code 12). **Test phone only:** RAW groups at full size, the DNG's shading in a RAW editor, the direct route's shape and tag after a turn, lens taps during a burst, the release cold start and the phone-test changes in a real run.

Review cycle 15 (2026-12-23) verified 23 fixes (moved to FIXED.md), found 4 fixed only in part, and added #354-#365: 0 High, 4 Medium, 8 Low.

1.0.0 (2026-12-23, the fix round after review cycle 15 and the 1.0 release): #354-#365 fixed, Medium first: RAW frames copied out of the camera at once (#354) and counted for the press (#355), the JPEG fallback for HDR and long exposures (#356), phone-test's SKIP only when the lens doesn't list what was asked (#357), then the gain maps' coordinates (#358), the direct take's press (#359), slow formats tried again (#360), DNG stills on the direct route (#361), the box before a direct take (#362), the tabs and a side inset (#363), lens taps during saves (#364) and phone-test's message for a pulled cable (#365). Every new unit test was checked to fail with its fix reverted (build/r20_revert.py, 9 reverts); #356 and #354 have dated emulator runs, #357 and #365 offline script checks. The 1.0 release: version 1.0.0 (code 13), a full release with CHANGELOG.md's notes (the workflow), README and the docs brought up to date; the CI actions' bump needs a network and is #366 (open). The counts are counted from the rows (open; fixed in part with no later 'Completed'; else fixed but not verified): 12 open, 3 fixed in part (#65, #151, #157), 61 fixed but not verified. **Test phone only:** RAW at full size and its DNG shading, run 4's checks with the lens lists, the direct route's press after a turn, the tabs under a side inset.

Review cycle 16 (2026-12-23) verified 7 fixes (moved to FIXED.md), found 3 fixed only in part, and added #367-#370: 1 High, 0 Medium, 3 Low.

1.0.1 (2026-12-23, the fix round after review cycle 16): #367 (High) first: the RAW frames held are capped by the free Java heap and copied one at a time, the rest closed if a copy fails; then the direct route's press during a rebuild (#368), its one note (#369) and a take that never became ready (#370). #366 stays open (offline: no commit hash to pin). Every new unit test was checked to fail with its fix reverted (build/r21_revert.py, 5 reverts); #368-#370 have dated emulator runs. The counts are counted from the rows (open; fixed in part with no later 'Completed'; else fixed but not verified): 12 open, 3 fixed in part (#65, #151, #157), 58 fixed but not verified. Version 1.0.1 (code 14). **Test phone only:** a full-size RAW + JPEG bracket of 7, and the direct route's press on a real 10-bit encoder.

Review cycle 16 (2026-12-23) verified 2 fixes (moved to FIXED.md), found 1 fixed only in part, and added #371-#374: 0 High, 1 Medium, 3 Low.

1.1.0 (2026-12-24, the feature requests #297-#302): built in the person's order: photos in Media (#302), noise-robust focus peaking with a sensitivity (#298, which also completes #65), colour profiles with RM Log at three strengths and a view LUT (#301), 23.976 / 29.97 / 59.94 by timestamp pacing in the GPU pipeline and VP9 in WebM by Reelmark's own encoder and muxer (#299), preview layouts and a retro style (#300), and track mode with poses CSV and lens JSON (#297); of the small leftovers #372 is fixed, #26 and #275 stay open. Every rule has a unit test (Release110Test, 16 tests) that was checked to fail with the rule reverted (build/r22_revert.py, 17 reverts); each feature has a dated emulator run on its row. The counts are counted from the rows (open; fixed in part with no later 'Completed'; else fixed but not verified): 5 open, 3 fixed in part (#151, #157, #365), 67 fixed but not verified. Version 1.1.0 (code 15). **Test phone only:** the log curves in the camera's tone curve, 23.976 on a camera that gives 24 fps, VP9 where the encoder exists, 200 Hz poses and the camera's own lens calibration and distortion.

Review cycle 17 (1.1.0 validation) (2026-12-24) verified 4 fixes (moved to FIXED.md), found 4 fixed only in part, and added #375-#396: 3 High, 9 Medium, 10 Low.

1.1.1 (2026-12-24, the fix round after review cycle 17): #375-#396 fixed, High first: the masks drawn through the preview's transform (#382), the direct take's time zero (#375) and the lens geometry (#376); then the Medium and Low ones. #297, #298, #299 and #300 are completed by them. Every rule with logic has a unit test (Release111Test, 20 tests) that was checked to fail with its fix reverted (build/r23_revert.py, 26 reverts); #382, #384, #387, #388, #389, #392, #393 and #395 have dated emulator runs (the paused VP9 run found the sound after a pause lost, fixed in #388). The counts are counted from the rows by their status, as the table has been (Open; 'Fixed in part' in the status; else fixed but not verified): 5 open, 20 fixed in part, 68 fixed but not verified. Version 1.1.1 (code 16). **Test phone only:** a real lens calibration and distortion turned with the clip, VP9 with a microphone held elsewhere, a VP9 clap test, quick 4K VP9 starts and stops, and the masks held sideways.

Review cycle 17 (1.1.1 validation) (2026-12-24) verified 22 fixes (moved to FIXED.md), found 4 fixed only in part, and added #397-#409: 0 High, 4 Medium, 9 Low.

Review cycle 17 (phone feedback) (2026-12-24) verified 0 fixes (moved to FIXED.md), found 0 fixed only in part, and added #410-#414: 0 High, 5 Medium, 0 Low.

1.1.2 (2026-12-24, the fix round after the 1.1.1 validation and the phone feedback): #397-#408 and #410-#414 fixed, Medium first: the paused VP9 take (#397), the lens file's turn (#402), the photo grouping (#403) and Media's own viewer (#408); then the phone feedback (#410-#414) and the Low ones. #297, #299, #388 and #395 are completed by them. Every rule with logic has a unit test (Release112Test, 14 tests) that was checked to fail with its fix reverted (build/r25_revert.py, 15 reverts); #397, #400, #408, #411-#414 have dated emulator runs with screenshots. The counts now follow each row's current status (the last marker in it: an older 'Fixed in part' followed by 'Completed' or a later 'Fixed <date>' counts as fixed): 5 open, 3 fixed in part (#151, #157, #365), 81 fixed but not verified. Version 1.1.2 (code 17). **Test phone only:** the meter during a take, the labels turning with auto-rotate off, HEVC 10-bit and HLG clips in the viewer, a real tablet, and a VP9 clap test.

Review cycle 17 (1.1.2 validation) (2026-12-24) verified 18 fixes (moved to FIXED.md), found 3 fixed only in part, and added #415-#428: 0 High, 4 Medium, 10 Low.

1.1.3 (2026-12-24, the re-fixes of #408, #410 and #413): #415 (the viewer with TalkBack), #416 (each clip opened afresh, WebM's own frame step), #417 (the meter during a take on its own thread with the idle ballistics) and #418 (the rest of the camera screen's text turns) fixed; #408, #410 and #413 are completed by them; #419-#428 are left for the next cycle. Each has a unit test (Release113Test, 5 tests) checked to fail with its fix reverted (build/r26_revert.py, 6 reverts) and a dated emulator run. Counted by each row's latest status: 15 open, 3 fixed in part (#151, #157, #365), 67 fixed but not verified. Version 1.1.3 (code 18). **Test phone only:** TalkBack in the viewer, a clap against the meter during a take, a 24 fps VP9 clip's frame step, and the turned labels with the battery shown.

Review cycle 17 (1.1.3 validation) (2026-12-24) verified 7 fixes (moved to FIXED.md), found 0 fixed only in part, and added #429-#431: 0 High, 0 Medium, 3 Low.

Review cycle 17 (2026-12-24) verified 0 fixes (moved to FIXED.md), found 0 fixed only in part, and added #432-#444: 0 High, 7 Medium, 6 Low.

## Work list

| # | Area | Finding | Status |
|---|---|---|---|
| 3 | Camera | Lens-distortion correction was not offered. Fixed 2026-12-22: "Correct lens distortion" (on by default) requests Android's distortion correction on lenses that offer it. | Fixed. To verify on a phone whose lens lists distortion correction (see 25). Re-checked 2026-12-22: present; see #47, #48. Cycle 2: not verified: needs a real phone (#25). Cycle 3 prep 2026-12-22: still needs a real phone (#25): none of the emulator's lenses lists distortion correction. Cycle 3: not verified: needs a real phone (#25). Cycle 4: not verified: needs a real phone (#25). Cycle 5: not verified: code is in (Camera2Settings sets DISTORTION_CORRECTION_MODE); needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 8: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 9: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone test gets a guided step (#221). Cycle 10: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone run will also log the mode once #231 is done. Cycle 11: not verified: code in, mode now logged; needs a phone whose lens lists distortion correction (#25). Cycle 12: not verified: code in, mode logged; needs a phone whose lens lists distortion correction (#25). Cycle 13: not verified: code in, mode logged; needs a phone whose lens lists distortion correction (#25). Real-phone run 2026-12-23 (test phone): its lenses list distortion correction; the run requested it off in all 42 sessions (the setting was off), so the picture with it on is still to see. Real-phone run 3 2026-12-23 (test phone, 0.5.0): the setting reaches the camera ('fast' and 'off' in the log as set); no visible change on the ultra-wide lens (checked over adb, not by eye on a straight edge). Cycle 14: not verified: code in, run 3 log shows the mode reaching the camera; no visible change judged by a person (#25). |
| 25 | Camera | Lens correction (3) cannot be seen on the emulator: none of its lenses lists distortion correction. | Open: needs a real phone. Real-phone run 3 2026-12-23 (test phone, 0.5.0): the mode reaches the camera; the ultra-wide showed no visible change, so the correction itself is still to see. |
| 26 | Recording | The proxy is written video first, then sound (not interleaved). Players handle it; streaming a proxy would start slower. | Open, low. |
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
| 272 | Feature | More focus-peaking colours; UI customisation: accent colour, readouts shown, grid types, overlay opacity, histogram style, left-handed layout. Found 2026-12-23, the person's request. | Fixed 2026-12-23: peaking in ten colours (white, red, green, blue, yellow, cyan, magenta, orange, the accent, black); a Settings section SCREEN: Accent colour (amber, coral, lime, cyan, blue, violet, white; the text on it dark or white by brightness), Overlay opacity (40-100%), Histogram (colour, brightness, outlines), Readouts shown (all seven, exposure, minimal; a hidden cell takes no room and has no TalkBack node), Left-handed (sideways, the screen laid out mirrored, the controls on the left); grids: thirds, 4x4, golden, diagonal, cross, dot. Changing the accent or the opacity rebuilds the screen. **Fixed in part, see #345** (cycle 14). Completed 2026-12-23 by #345 (Fixed, not yet verified). |
| 273 | Feature | A photo mode and a video mode: full manual, RAW/JPEG/RAW+JPEG, bracketing, timer, burst, long exposure, interval, aspect ratios, photo-sized output; 4K/60/slow motion and timelapse video. Found 2026-12-23, the person's request. | Fixed 2026-12-23 (0.5.0): the Photo mode and the video extras, one row each: #276-#285 (Photo), #286 slow motion, #287 timelapse; 4K and 60 fps were done in 0.4.0 (#262). To verify: the rows named. |
| 275 | Accessibility | The camera screen sends accessibility content-change events about twice a second while the camera runs, so uiautomator can't dump it after the first seconds (Low). Found 2026-12-23, 0.4.0 work. | Open: two of the causes are fixed (the bars announce only a real change; the storage card's description changes once a minute, not every second); a plain View and the preview's FrameLayout still report a subtree change about once a second. To find: which view's change it is. |
| 277 | Feature | Photo: full manual control (ISO, shutter, white balance in Kelvin, manual focus, EV). Asked 2026-12-23. | Fixed 2026-12-23: the readouts and rulers of Video work in Photo; the shutter ruler runs from 30 s to 1/16000 within the lens (no longer one frame at most in Photo); the frame-rate readout shows exposure compensation (EV) and opens its ruler. To verify: emulator 2026-12-23: the EV readout and ruler (screenshots); the emulator's lens stops at 0.3 s. **Real phone:** a 1 s and longer manual exposure. |
| 278 | Feature | Photo: JPEG, RAW (DNG), RAW + JPEG and the other still formats; the DNG from RAW16 with the camera's black/white levels, colour matrices and orientation (the test phone saved 0 of 3 DNGs, #263). Asked 2026-12-23. | Fixed 2026-12-23: Reelmark's own DngWriter (uncompressed CFA DNG 1.4 from the RAW16 rows): this frame's dynamic black and white levels (else the camera's pattern), ColorMatrix1/2, ForwardMatrix1/2, CameraCalibration1/2, the illuminants, the as-shot neutral (green scaled to 1), the engine's EXIF orientation, exposure, ISO, aperture, focal length, the active area and the shape's crop as DefaultCrop; HEIC, AVIF, PNG, WebP and JPEG XL from the camera's JPEG (cropped to the shape where needed). To verify: Release050Test.theDngCarriesTheCamerasLevelsMatricesAndOrientation, dngOrientationFollowsTheTurnAndTheMirror. Emulator 2026-12-23: RAW, RAW + JPEG (2 files), a 1280x960 DNG developed by build/r16_dngcheck.py: upright, right colours; the emulator reported a neutral point of 1023/1023/1023, now scaled. **Real phone:** the DNG in a RAW editor. Real-phone run 3 2026-12-23 (test phone, 0.5.0): RAW (DNG) and RAW + JPEG (two files) saved at 4624x3472. **Fixed in part, see #337** (cycle 14). Completed 2026-12-23 by #337 (Fixed, not yet verified). |
| 279 | Feature | Photo: exposure bracketing, and HDR by exposure fusion of 3-6 frames. Asked 2026-12-23. | Fixed 2026-12-23: brackets of 3, 5 or 7 frames 0.7-2 EV apart, HDR of 3-6 (an even count takes one more darker frame; engine change, ATTRIBUTION.md); HDR fuses them in bands (ExposureFusion, two bands: the broad brightness blended with smooth weights, the detail with each pixel's own), optionally keeping the frames. The first, single-band fusion (as in the person's other app) left a bright halo around the emulator scene's TV; two bands remove it (build/r16_hdrproto.py tried the variants on the same four frames). To verify: Release050Test.bracketsTakeExactlyTheFramesAskedFor, exposureFusionTakesEachPartFromTheFrameExposedBestThere, exposureFusionLeavesNoHaloAroundAHighContrastObject (each fails with its rule reverted, build/r16_revert.py). Emulator 2026-12-23: a bracket of 3 saved, an HDR of exactly 4 exposures fused in 341 ms. **Real phone:** the fusion time at 12 MP; frames aren't aligned, so hand-held HDR may ghost. Real-phone run 3 2026-12-23 (test phone, 0.5.0): a bracket of 3 saved; an HDR of 4 saved nothing within the test's 60 s. **Fixed in part, see #322** (real-phone run 3). Completed 2026-12-23 by #322 (Fixed, not yet verified). **Fixed in part, see #329** (cycle 14). Completed 2026-12-23 by #329 (Fixed, not yet verified). |
| 286 | Feature | Slow motion: 120/240 fps through a constrained high-speed session where the phone offers it (re-opens #162). Asked 2026-12-23. | Fixed 2026-12-23: the lens's high-speed rates are offered on the frame-rate ruler again; such a take is a direct take (#261) whose encoder surface is the recording output of the high-speed session (engine change, ATTRIBUTION.md), captured at 120/240 and played at 30 or 24 fps (slowed) or its own rate (Settings > Slow motion plays at); no sound when slowed. To verify: Release050Test.slowMotionAndTimelapseRates; the emulator lists no high-speed rates, so only the direct-take path is shown there (#261's run). **Real phone:** phone-test's slowmo120 and slowmo240 takes. Real-phone run 3 2026-12-23 (test phone, 0.5.0): slowmo120 and slowmo240 recorded 60 fps (ffprobe about 59.3 fps, log 'high speed false'). **Fixed in part, see #320** (real-phone run 3). Completed 2026-12-23 by #320 (Fixed, not yet verified). |
| 287 | Feature | Timelapse video. Asked 2026-12-23. | Fixed 2026-12-23: a frame every 0.5-30 s played at the frame rate, through the pipeline (so looks still apply), no sound; chosen in the frame-rate panel or Settings. To verify: Release050Test.slowMotionAndTimelapseRates; emulator 2026-12-23: a 6 s take with a frame every 0.5 s gave a 500 ms clip (12 frames at 24 fps). Real-phone run 3 2026-12-23 (test phone, 0.5.0): 235 frames in 0.82 s: every camera frame kept and squeezed. **Fixed in part, see #321** (real-phone run 3). Completed 2026-12-23 by #321 (Fixed, not yet verified). |
| 289 | Feature | More tap and long-press actions (shutter, hide the controls, exposure up/down by half stops; focus, reset), a settable hold time (250-1500 ms) with the lock shown at the marker, and a clean screen. Asked 2026-12-23. | Fixed 2026-12-23: Settings > A tap / A long press offer them; the long press is timed by Settings > Long press takes; 'Hide or show the controls' leaves the picture, the button and the tabs; the AE/AF lock label sits at the marker (0.4.0). To verify: Release050Test.theNewTapAndLongPressActions. **Not run by hand on the emulator**; a real phone by hand. |
| 290 | Feature | Volume keys: shutter, zoom, exposure, ISO, focus. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Volume keys: nothing, the phone's volume (default), record / take a picture, zoom, exposure, ISO, focus (up +1, down -1, held repeats); the old record toggle carries over. To verify: Release050Test.volumeKeysBackTwiceAndTheClipsSizeLine. **Real phone:** the keys by hand. |
| 292 | Feature | Sound input choice: auto, built-in, camcorder, unprocessed, voice. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Input adds Automatic and Voice (noise and echo reduced). **Real phone:** each input recorded. |
| 293 | Feature | 20 accent swatches and the phone's own colour. Asked 2026-12-23. | Fixed 2026-12-23: Settings > Accent colour: Reelmark's 7 and the 17 colours of the person's other app, and 'The phone's own colour' (Android 12+ wallpaper accent). To verify: the list in Settings; not screenshotted this round. |
| 294 | Feature | Monitoring from the person's other apps: a 120 Hz level, grids and frame shapes. Asked 2026-12-23. | Fixed 2026-12-23: the level's sensor at 120 Hz; frame guides add 16:9 and 3:2 (2.39, 1.85, 4:3, 1:1, 9:16 were there); thirds, 4x4, golden, diagonals and centre grids, three histogram styles, zebras with a level and false colour were there (0.4.0 and before). Open parts: #298. |
| 303 | Privacy | The published 0.4.0 commit names the test phone's GPU family in the issue list and one code comment (Low). Found 2026-12-23, 0.5.0 work (the new privacy rule). | Open: both are fixed in the files now; whether to rewrite the published history is the person's decision. |
| 304 | Recording | Recordings came out black (High). Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1) with #314: the person confirmed a low shutter and ISO; run 2's log shows an AE/AF lock from a long press that stayed on across restarts (#314). To verify: #314's checks. Real-phone run 3 2026-12-23 (test phone, 0.5.0): no black takes (every take starts automatic, #314). Cycle 14: not verified: run 3 was 0.5.0; a 0.5.1+ phone run is owed. |
| 305 | Camera | Held sideways with auto-rotate on, the landscape clip still looks cropped as before; vertical is much better now (High). Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1), to be confirmed on the test phone (#316): held sideways the clip is the whole picture of its shape. On the emulator 2026-12-23 (build/r17_takes.py): held sideways by the motion sensor, as if sideways (`--ei test_orientation 90`) and turned by the new rotate button (#313) with the phone upright, each a 1280x720 clip showing 100% of the width of the 1280x960 stream (75% of its 4:3 height: a 16:9 clip of a 4:3 sensor). Run 2 recorded no take held sideways: the crops it logged are #316's. phone-test now records landscape-sideways and landscape-sideways-4k takes (their JSON gives 'held', view_w and view_h). **Test phone:** those takes show view_w 1.0; if the clip still looks cropped by hand, this reopens with that clip. Cycle 14: not verified: no phone take held sideways yet; emulator shows 100% width. |
| 306 | Layout | Overlapping controls; a phone-test screenshot step of Reelmark's own screens upright and both landscape ways, panels open, into the archive only. Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1): a debug screen tour (`--es screen_tour <tag>`) shows 17 screens in turn (Video idle, frame rate, exposure, monitoring tools, LUT, recording, the slate, Media, Settings' three panels, Photo, drive, format, timer, controls hidden) and saves a screenshot of each in the app's own files folder; phone-test.sh runs it with the screen rotation forced to 0, 1 and 3 (given back after) and pulls the PNGs into the run's archive (screens/), never into the repository. The emulator tour 2026-12-23 (build/r17_tour.py: upright and both landscape directions, at 2160x3840 and 1080x2340) found and fixed: sideways the panel column showed at most two of its parts, so the timelapse row, the A/P/M row and a bracket's counts were missing; Settings' Video panel was empty (a 0.5.1 slip, #309). **Test phone:** the archive's screens/. Cycle 14: not verified: emulator tour done; the phone's screens/ archive owed. |
| 310 | Navigation | The back gesture works only on the second try (Medium). Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1), real-phone only: the navigation bar was hidden (immersive): the first swipe from the edge only brought it back. It stays shown now (Settings > Camera and screen > Hide the phone's navigation bar, off), and 0.5.0's 'Back twice to leave' is off by default. **Test phone:** one back gesture from the camera screen leaves; from Media or Settings it goes to the camera. Cycle 14: not verified: real-phone only; no 0.5.1+ run. |
| 312 | Recording | Pause and resume during a recording: one clip, the timecode going on from where it stopped, the proxy and notes in step. Found 2026-12-23, the person. | Fixed 2026-12-23 (0.5.1): while recording, a pause button beside the record button pauses the clip and its proxy together (MediaRecorder.pause) and goes on in the same clip; the timecode and the take's length leave the pauses out; the notes are the take's; no pause in a timelapse. To verify: Release051Test.aPausedTakeKeepsCountingFromWhereItStopped (fails with the pauses counted, build/r17_revert.py); emulator 2026-12-23: a 6 s take with a 2 s pause (`--el pause_ms 2000`) gave one clip of 3.96 s and a timecode of 3.985 s. **Test phone:** a paused take with a proxy. Cycle 14: not verified: plain pause proven on the emulator; the paused take with a proxy on a phone owed. |
| 316 | Recording | Run 2's log: 'clip 1920x1080 (landscape), 25% of the 3840x2160 stream' and 'clip 2160x1214 (landscape), 32% of the 3840x2160 stream': a landscape clip uses only a quarter to a third of the picture (High). Found 2026-12-23, real-phone run 2. | Fixed 2026-12-23 (0.5.1): both lines are from the landscape-while-upright take (Settings > Clip shape > Always landscape with the phone upright), whose 16:9 clip is the full width of the upright picture and a third of its height by its nature; the 25% was a pixel count: 1920x1080 is that part scaled down from 2160x1214. The log now names the field of view and the scale apart ('clip 1280x720 (landscape, held sideways): 100% of the width and 75% of the height of the 1280x960 stream'), and every record test's JSON gives 'held', view_w and view_h. Held sideways (the motion sensor, auto-rotate or the rotate button) the clip is the whole picture: #305. To verify: Release051Test.sidewaysClipsShowTheWholePicture; emulator 2026-12-23 as #305. **Test phone:** run 3's landscape-sideways takes. Cycle 14: not verified: sideways phone takes owed. |
| 318 | Recording | HEVC 10-bit straight from the camera held 8-bit pictures: the file is HEVC Main 10, but ffprobe reads yuvj420p and the log says 'dynamic range 0': the camera was never asked for a 10-bit output (High). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): a direct 10-bit take asks the camera for its recommended 10-bit dynamic range profile (REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE, read per lens in LensCaps, Android 14+) where it is HLG10, HDR10 or HDR10+ and the lens lists it, else the first of those the lens lists (TakeKind.directRange); Dolby Vision profiles are left out, as Android's HEVC encoder doesn't write their metadata. A lens with no 10-bit output records HEVC 8-bit and says why in the camera's terms (Formats.chooseDirect), and an encoder that can't take the 10-bit clip leaves the camera at 8 bits. The log line 'session rebuilt for a direct take ... dynamic range N' names the profile. Camera2 gives 10 bits only through those HDR profiles, so a 10-bit clip straight from the camera carries the profile's HDR tags (HLG or PQ). To verify: Release052Test.aDirectTenBitTakeAsksTheCameraForItsRecommendedProfile (fails with the rule reverted, build/r18_revert.py). **Test phone only** (no emulator lens that records gives 10 bits): phone-test's 'PASS hevc10: pix_fmt yuv420p10le'. Cycle 14: not verified: code and test in; phone pix_fmt yuv420p10le owed. |
| 319 | Recording | HLG straight from the camera was refused with 'can't record HLG ... (the GPU has no 10-bit surfaces)', though a direct take has no GPU in its way (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the direct route required the camera's HLG recording profile (CamcorderProfile), which the test phone doesn't list, and the message named the GPU because the reason was worked out with the pipeline's values. A direct take now needs only the lens's HLG10 (Android 13+): the camera is asked for HLG10, and without an HLG recording profile the recorder takes HEVC Main 10, the HLG / BT.2020 data space coming with each frame from the camera. A direct take's reasons are the camera's and the encoder's (Formats.directCodecs, whyDirect); Settings offers HEVC 10-bit and HLG where the direct route can record them, saying 'straight from the camera'. To verify: Release052Test.hlgGoesStraightFromTheCameraWhereTheLensGivesHlg10 (fails with the GPU's limits applied, build/r18_revert.py). **Test phone only:** 'PASS hlg: pix_fmt yuv420p10le, transfer arib-std-b67, primaries bt2020'. Cycle 14: not verified: phone ffprobe arib-std-b67/bt2020 owed. |
| 320 | Camera | Slow motion: 'slowmo120' and 'slowmo240' recorded 60 fps (ffprobe about 59.3 fps, log 'high speed false') on a lens that lists constrained high-speed video (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the start-up check (LensLimits.clampToLens) brought the stored 120 or 240 down to the lens's highest normal rate before the camera opened, as it knew only the normal ranges; it now keeps a rate the lens lists as high speed (LensLimits.fpsFor), so the engine opens a constrained high-speed session, which records straight to the encoder (#286). The file is written to play slowed: Settings > Slow motion plays at (30 by default: 240 fps plays 8x slower, the recorder stretching the take), or at its own rate (for an editor to slow down); no sound when slowed. To verify: Release052Test.aHighSpeedRateSurvivesTheStartUpCheck (fails with the rule reverted, build/r18_revert.py). **Test phone only** (no emulator lens lists high speed): 'PASS slowmo240: about 960 frames for 4 s', playing at 30. Cycle 14: not verified: phone with high-speed lens owed (also check the direct size matches the high-speed size). |
| 321 | Recording | Timelapse kept every camera frame and squeezed them: a 10 s take at one frame per 0.5 s gave 235 frames in 0.82 s (about 287 fps) (High). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the test phone's recorder ignored its own frame dropping (MediaRecorder's capture rate) but still squeezed the time; the emulator's dropped them. The GPU pipeline now draws one camera frame per interval for each encoder target and stamps the kept frames 1/fps apart (TakeKind.lapseKeep, FramePipeline.Target.stamp), and the recorder takes them at the frame rate (TakeKind.recorderCaptureRate), so no recorder's own time-lapse is relied on; a timelapse never goes straight from the camera, and its pause holds the pipeline's frames and clock instead of pausing the recorder. To verify: Release052Test.aTimelapseKeepsOneFrameAnInterval (fails with either rule reverted, build/r18_revert.py). Emulator 2026-12-23 (build/r18_lapse.py): a 10 s take at 0.5 s gave 20 frames in 0.833 s at 24.0 fps. **Test phone:** 'PASS timelapse: about 20 frames, 0.8 s'. **Fixed in part, see #348** (cycle 14). Completed 2026-12-23 by #348 (Fixed, not yet verified). |
| 322 | Photo | HDR saved nothing and the test waited 60 s ('drive hdr ... saved 0') (High). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): not a hang: the fusion of four 4624x3472 frames was still running when the test stopped waiting and closed the app (no 'saved' or 'failed' line). It was slow: three exp() a pixel and frame, the grid interpolated six times a pixel and frame, one boxed function call per grid sample, and the frames decoded in 128-row bands, each decode skipping down from the top. Now the well-exposedness comes from a 256-entry table, the grid is interpolated once a row, the samples are read from arrays through a non-boxing interface, the bands are about 450 rows (32 MB for the frames together, HdrRules) and each band's rows are fused on up to six threads; each phase is timed in the log ('HDR: N exposures of WxH fused in N ms (small copies, grid, band decode, fusion on N threads, upright)'). The photo test waits up to 180 s, phone-test up to 200 s. To verify: Release052Test.theFasterHdrFusionGivesTheSamePicture (the new fusion within one level of the old one on every pixel). Emulator 2026-12-23, the debug build, `--es bench hdr` (four 4624x3472 frames): 5.6 s with the first changes, 3.6 s with the samples unboxed (the grid 1954 ms to 220 ms). **Test phone:** an HDR of 4 saved, its time in the log. Cycle 14: not verified: an HDR saved on the phone (0.5.2) owed. |
| 323 | Stills | HEIC far too slow on the test phone: a 4032x2268 HEIC photo failed after 54 s ('the encoder took too long'); HEIC stills during a take took 12-14 s each (2 of 3 saved; AVIF the same) (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): StillWriter takes Android's own HEIC image encoder where the phone has one (it tiles the picture itself), else a hardware HEVC or AV1 encoder (before, whatever createEncoderByType gave), with constant quality where the encoder offers it and a frame rate of one per tile (a rate of 1 can make an encoder pace itself); the luma is copied a row at a time; the encoder's name and its times are logged ('HEIC WxH by <encoder> ... in N ms (set-up, encode, mux)'). Each HEIC and AVIF encode's milliseconds per megapixel are kept for this version of the app (StillSpeed): past 400 ms per MP (about 5 s for 12 MP), or an encode stopped at 20 s, the format is greyed out in Settings and in the Photo format chips with the reason ('too slow on this phone (about N s for a 12 MP picture)'), and a picture or still already set to it is saved as JPEG with a note. The still encoder thread is no longer at the lowest priority. To verify: Release052Test.aStillFormatTooSlowHereIsGreyedOutWithTheReason (fails with the speed ignored, build/r18_revert.py). Emulator 2026-12-23 (`--es bench heic` and `avif`, the emulator's software encoders): HEIC 4032x2268 in 1.9 s (211 ms per MP), 1920x1080 in 0.36 s; AVIF 2.5 s and 0.32 s. **Test phone only:** which encoder it takes and its time; if HEIC stays slow there, it is greyed out with the time measured. Cycle 14: not verified: phone timing owed; see #340. |
| 325 | Speed | Cold start about 1.2 s on the test phone (TotalTime 1209-1326 ms) (Medium). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2) in what Reelmark's own start does: the start is traced in the log ('start to first frame: process to onCreate N ms, super, theme N, settings read N, ..., layout and first draw N; N ms after onCreate began'). On the emulator the debug build (the one the phone run measured: test hooks, not optimised) spent its own time mostly on the lens list (60-110 ms, now read on its own thread from the first moment of onCreate and waited for 1-7 ms) and on bringing the settings up to date at every start (about 50 ms, now once per version). Emulator 2026-12-23, median of 5 cold starts (build/r18_coldstart.py): debug 0.5.1 701 ms, 0.5.2 617-641 ms; release 0.5.1 350 ms, 0.5.2 386 ms (no real change: one start of 569 ms; the release build's own work up to the first frame is about 100 ms, the rest is Android starting the process and showing the window). phone-test now measures the release build too (its second APK argument, else downloaded) and keeps the start trace in coldstart.txt. To verify: phone-test's coldstart.txt, debug and release, with the trace. **Test phone only:** where its 1.2 s goes, and the release build's time. **Fixed in part, see #341** (cycle 14). Completed 2026-12-23 by #341 (Fixed, not yet verified). |
| 326 | Recording | The 4K clip is tagged color_primaries bt2020 while its transfer is bt709 and it is 8-bit Main (Low). Found 2026-12-23, real-phone run 3. | Fixed 2026-12-23 (0.5.2): the GPU pipeline's encoder surface carried no colour tag (an EGL window surface leaves its data space 'unknown'), and for a 4K picture the encoder picked BT.2020 by its own default. The clip's and the proxy's surfaces are now tagged BT.709 (ANativeWindow_setBuffersDataSpace right after the EGL surface is made: SurfaceTags, through Reelmark's own small native helper src/main/cpp/rmsurface.cc, NDK only; Android's Java API can't set it); HLG surfaces keep their HLG tag. Emulator 2026-12-23 (build/r18_colr.py reads the clip's colr box): a take tagged BT.709 reads primaries 1, transfer 1, matrix 1; with the test hook `--ei surface_dataspace 281149440` (BT.601 625) the same take reads primaries 5, matrix 6, so the encoder follows the surface's tag. **Test phone only:** 'PASS 4k: 8-bit, primaries bt709' (its hardware encoder at 4K). Cycle 14: not verified: emulator hook shows the tag reaches the encoder; phone PASS 4k primaries bt709 owed. |
| 337 | Photo | Phone DNGs carry no lens-shading gain map, so corners come out dark and tinted (Medium). Found 2026-12-23, review cycle 14. | Fixed 2026-12-23 (0.5.3): the DNG carries the capture's lens shading map as OpcodeList2 (tag 51009): one GainMap opcode per Bayer channel (DngWriter.opcodeList2, from CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP, which the engine asks for with RAW on); the DNG log line says 'lens shading map CxR as gain maps' or 'no lens shading map'. Distortion (WarpRectilinear) is not written. To verify: Release053Test.theDngCarriesTheLensShadingAsFourGainMaps (a 2x2 map gives four GainMaps with the right offsets and gains, and tag 51009 only with a map) (fails with the fix reverted, build/r19_revert.py). **Test phone only** (the emulator's RAW has no shading): an evenly lit wall's DNG has its corners within about 0.3 EV of the centre in a RAW editor. |
| 345 | Layout | Left-handed layout puts the tabs and tool rail under a side cutout or navigation bar (Low). Found 2026-12-23, review cycle 14. | Fixed 2026-12-23 (0.5.3): left-handed, the side insets swap before the layout is mirrored (ControlRules.layoutInsets), so the tabs and the rail keep clear of a left inset. To verify: Release053Test.thePauseButtonStaysClearOfAnOpenPanelAndInsetsSwapWhenMirrored (left inset 120: the rail lands at x >= 120) (fails with the fix reverted, build/r19_revert.py). **Test phone or a 3-button-navigation emulator:** the emulator uses gesture navigation and has no side cutout, so it shows no side inset. **Fixed in part, see #363** (cycle 15). Completed 2026-12-23 by #363 (Fixed, not yet verified). |
| 353 | Docs | PHONE-TESTING says the run takes about 15 minutes; it now takes over 20 (Low). Found 2026-12-23, review cycle 14. | Fixed 2026-12-23 (0.5.3): PHONE-TESTING says about 25-30 minutes. To verify: the next run's log span. Cycle 15: not verified: the doc says 25-30 minutes; run 4's log span owed. |
| 354 | Photo | RAW frames not yet written are lost (or read after free) when the camera closes (Medium). Found 2026-12-23, review cycle 15. | Fixed 2026-12-23 (1.0.0): each RAW frame's rows are copied into the app's own memory the moment it arrives and the camera's Image is closed at once (PhotoSaver.RawFrame, RawRules.copyRows), so a camera closing (Home, a reopen, a Settings change) never takes a frame still to be written with it; the Still tool's DNG does the same. To verify: Release100Test.rawFramesAreCopiedOutAndCountedForThePress (rows copied without the padding, a short last row too) (fails with the fix reverted, build/r20_revert.py). Emulator 2026-12-23 (build/r20_emu.py): a RAW + JPEG bracket of 5, Home 300 ms after the shutter: all 5 DNGs saved, no 'DNG not saved', no crash. **Test phone:** the same at full size (16-bit RAW of the main lens). **Fixed in part, see #367** (cycle 16). Completed 2026-12-23 by #367 (Fixed, not yet verified). |
| 359 | Recording | A press soon after a direct take is prepared fails with 'Recording could not start' (Low). Found 2026-12-23, review cycle 15. | Fixed 2026-12-23 (1.0.0): while takes go straight from the camera, a press waits until the camera's session carries the prepared take's own surface ('Preparing the take: press again'; TakeKind.directStartable, ClipRecorder.preparedDirectSurface); nothing is thrown away. To verify: Release100Test.aDirectTakeStartsOnlyOnceTheSessionCarriesItsSurface (fails with the fix reverted, build/r20_revert.py); emulator 2026-12-23 (build/r20_emu.py, `--ez direct true`, a turn 1 s before the press): the take was prepared again ('its turn 180 is now 0') and started ('direct take started ... direct (turn 0)'), no 'direct start failed' (the new surface was in place in time, so the refusal itself didn't fire). **Test phone:** a press right after a turn. **Fixed in part, see #368** (cycle 16). Completed 2026-12-23 by #368 (Fixed, not yet verified). |
| 361 | Stills | On the direct route the greyed Still tool also blocks DNG stills, which never use the pipeline (Low). Found 2026-12-23, review cycle 15. | Fixed 2026-12-23 (1.0.0): the Still tool greys out on the direct route only when the still format needs the pipeline; a DNG still (its own RAW session) stays (TakeKind.stillRefusal with needsPipeline). To verify: Release100Test.aSlowFormatIsTriedAgainAndDngStillsStayOnTheDirectRoute (fails with the fix reverted, build/r20_revert.py). **Test phone:** HEVC 10-bit (direct there) with DNG stills: a DNG saved. |
| 362 | Layout | 'Always landscape' or 'Always vertical' is ignored by direct takes; the box switches shape at the press (Low). Found 2026-12-23, review cycle 15. | Fixed 2026-12-23 (1.0.0): while takes go straight from the camera the box follows the take's tag before the press too (TakeKind.boxVertical), and a Clip shape other than 'Follow how the phone is held' is said once not to apply ('Straight from the camera the clip follows how the phone is held, not Clip shape'). To verify: Release100Test.theBoxFollowsADirectTakeAndTheTabsKeepOutOfTheInset (the box before the press equals the take's shape under each Clip shape) (fails with the fix reverted, build/r20_revert.py). **Fixed in part, see #369** (cycle 16). Completed 2026-12-23 by #369 (Fixed, not yet verified). |
| 363 | Layout | Sideways, the tab bar still spans the side inset and centres its tabs across it (Low). Found 2026-12-23, review cycle 15. | Fixed 2026-12-23 (1.0.0): sideways the tabs lie within the usable area and the side inset strip gets only the bar's background (ControlRules.tabsRect, a plain view behind), left- or right-handed. To verify: Release100Test.theBoxFollowsADirectTakeAndTheTabsKeepOutOfTheInset (a 120 px inset on either side) (fails with the fix reverted, build/r20_revert.py). **Test phone or a 3-button-navigation emulator:** this emulator uses gesture navigation and has no side inset. |
| 365 | Tools | A pulled cable doesn't give the phone's rotation and settings back, though the doc says it does (Low). Found 2026-12-23, review cycle 15. | Fixed 2026-12-23 (1.0.0): when the restore's adb calls fail (the cable pulled), phone-test prints and logs the exact commands that give the rotation and the settings back once the phone is connected again; PHONE-TESTING says Ctrl-C restores, a pulled cable gets the commands. To verify: build/r20_phonecheck.sh 2026-12-23: with a fake adb that fails every call, run.log names both settings commands and the settings restore command. **Fixed in part, see #372** (cycle 16). |
| 366 | Tools | The CI workflow's pinned actions (checkout, upload-artifact, download-artifact) run on Node 20 and are to be moved to their current major versions, pinned by commit (Low). Found 2026-12-23, review cycle 15's tooling review (1.0 readiness). | Fixed 2026-12-23 (outside the builder): checkout, upload-artifact and download-artifact moved to v7.0.1, v7.0.2 and v8.0.2 (pinned by commit, as Dependabot proposed) in both workflows. To verify: the 1.0.1 Build and Review runs on GitHub pass with them. |
| 367 | Photo | A RAW bracket at full size can run out of memory and crash the app (High). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (1.0.1): the RAW frames a press may count on are capped by the free Java heap, where #354's copies live (RawRules.heapFrames: what is left of the heap after what is used and a 64 MB margin, in frames; RawRules.rawCap = the RAW reader's size, no more than the frames held plus that), used for the format (a longer burst or bracket saves JPEG with the note) and for the press rule; and the frames are copied one at a time in a try that, if a copy fails (OutOfMemoryError included), closes the failing frame and the rest, counts them as failed and says so (RawRules.copyEach), so the camera's frames are always given back and the app keeps running. To verify: Release101Test.rawFramesAreCappedByTheFreeHeap (a 16 MP lens with a 256 MB heap, 40 MB used: fewer than 7 frames, so a RAW + JPEG bracket of 7 saves JPEG) and Release101Test.aCopyThatRunsOutOfMemoryClosesTheRest (the 3rd of 5 throws: 2 copied, the 3rd to 5th closed, 3 counted failed) (fails with the fix reverted, build/r21_revert.py). **Test phone only** (the emulator's RAW frames are small): a RAW + JPEG bracket of 7 at full size saves without a crash, as RAW + JPEG or JPEG with the note. |
| 368 | Recording | A press during a rebuild of the prepared direct take still fails with 'Recording could not start' (Low). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (1.0.1): prepare() clears `ready` before it throws the old slot away, and a build under way is known (ClipRecorder.building), so a press meanwhile is told 'Preparing the take: press again' (TakeKind.directPress gives WAIT_AND_REBUILD) and nothing fails. To verify: Release101Test.thePressOnTheDirectRouteAndItsNote (fails with the fix reverted, build/r21_revert.py); emulator 2026-12-23 (build/r21_emu.py, `--ez direct true`, the build held 2 s by the hook `--el build_delay_ms 2000`, `--ez press_again true`): the press refused with 'Preparing the take: press again', the second press started the take, no 'direct start failed'. **Test phone:** a press on the 30 s re-prepare after moving. |
| 369 | Layout | The 'Clip shape doesn't apply' note for direct takes is never seen (Low). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (1.0.1): the route's note and the Clip shape sentence are one toast (TakeKind.directNote), so nothing hides the second. To verify: Release101Test.thePressOnTheDirectRouteAndItsNote (the Clip shape sentence when Clip shape isn't Auto) (fails with the fix reverted, build/r21_revert.py); emulator 2026-12-23 (`--ez direct true --es clip_shape landscape`): 'note: 10-bit straight from the camera: no look, proxy or stills during the take. The clip follows how the phone is held, not Clip shape'. |
| 370 | Recording | A direct take that will never be ready keeps answering 'Preparing the take: press again' (Low). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (1.0.1): the press on the direct route follows one rule (TakeKind.directPress): START when the prepared take's surface is in the session; WAIT_AND_REBUILD when a take is prepared but its surface isn't there (it is offered to the session again) or a build is under way; REPREPARE when nothing is prepared nor in flight; FAILED after a failed build, which says the real reason (ClipRecorder.lastDirectFailure) and prepares again. To verify: Release101Test.thePressOnTheDirectRouteAndItsNote (fails with the fix reverted, build/r21_revert.py); emulator 2026-12-23 (build/r21_emu.py, hook `--ez direct_fail_once true`, `--ez press_again true`): 'direct prepare failed', the press refused with 'The take couldn't be prepared (direct_fail_once test hook (#370)): press again', the second press started a take. **Test phone:** HEVC 10-bit when the encoder refuses Main 10. |
| 371 | Build | A push during a version's build cancels its release; the version is published from the later commit (Medium). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (outside the builder): build.yml's android job no longer cancels in progress on main. To verify: the next push's Build run and a read of the file. |
| 373 | Docs | README's 1.0 text still had outdated claims (Low). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (outside the builder): README says 18 looks and picture styles, 'else HEVC, then H.264', and about 0.06-0.2 s. To verify: the next push's Build run and a read of the file. |
| 374 | Docs | The release notes pointed at an issue file that is gone, and their #numbers auto-link to GitHub issues (Low). Found 2026-12-23, review cycle 16. | Fixed 2026-12-23 (outside the builder): CHANGELOG names the issue list generically and writes finding numbers in backticks. To verify: the next push's Build run and a read of the file. |
| 409 | Tools | phone-test.sh fails from Git Bash on Windows and when an emulator is also attached (Low). Found 2026-12-24, review cycle 17 (1.1.1 validation). | Fixed 2026-12-24 (commit 039516a, by Claude): MSYS path rewriting turned off and a phone named in ANDROID_SERIAL accepted. To verify: phone run 4 from Git Bash with the emulator attached got past the self-test. |
| 419 | Media | The viewer's redraw loop multiplies with each clip or proxy toggle (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 420 | Media | A huge or HDR picture can crash the viewer (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 421 | Media | The viewer holds its decoder while the app is in the background (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 422 | Media | A multi-part take's track can be deleted while one part remains (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 423 | Onboarding | The Videos and photos row can't recover when only the photos permission is blocked (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 424 | WebM | A late sound-clock correction squeezes the first WebM sound packets (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 425 | Layout | Tablets upright with a 16:9 clip aren't checked, and the spread gaps would be ~140 dp (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 426 | Layout | On very narrow sideways widths the round buttons can still cover the card or meters (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 427 | Tools | Sideways layout sheets are taken with a forced screen rotation, so since #413 they show turned labels (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 428 | WebM | A full disk reported only at the muxer's stop still deletes the WebM take (Low). Found 2026-12-24, review cycle 17 (1.1.2 validation). | Open |
| 429 | Layout | The tool rail's 'A' auto badges don't turn with the phone (Low). Found 2026-12-24, review cycle 17 (1.1.3 validation). | Open |
| 430 | Media | TalkBack isn't told when a RAW + JPEG shot's JPEG/RAW controls appear (Low). Found 2026-12-24, review cycle 17 (1.1.3 validation). | Open |
| 431 | Audio | During a take the VU meter reads hotter than the idle VU for speech (Low). Found 2026-12-24, review cycle 17 (1.1.3 validation). | Open |
| 432 | Layout | Upright with a 16:9 clip, everything jumps ~86 dp when a panel opens or closes, including at the start of a take (Medium). Found 2026-12-24, review cycle 17. | Open |
| 433 | Layout | The label turn also runs with auto-rotate on, so labels swing a quarter turn and back, and lie sideways at ~56-67 degrees (Medium). Found 2026-12-24, review cycle 17. | Open |
| 434 | Layout | Turned toasts run off the screen and the turned battery lands on the readouts (Medium). Found 2026-12-24, review cycle 17. | Open |
| 435 | Overlay | The level never reads level with the phone sideways and the screen locked upright (Medium). Found 2026-12-24, review cycle 17. | Open |
| 436 | Touch | The 'upper half brighter' exposure tap uses the screen's y when the labels are turned (Low). Found 2026-12-24, review cycle 17. | Open |
| 437 | Layout | Icons on screens that don't turn (Slate, first-run screen, panel lock) turn on their own (Low). Found 2026-12-24, review cycle 17. | Open |
| 438 | Audio | The idle meter's ballistics run slow and skip sound when the phone delivers audio in chunks over 10 ms (Medium). Found 2026-12-24, review cycle 17. | Open |
| 439 | Media | Opening a clip waits behind thumbnail loads, and a late open can land on another tab (Low). Found 2026-12-24, review cycle 17. | Open |
| 440 | WebM | After every resume of a VP9 take the requested key frame is dropped, so the picture is damaged for up to 1 s (Medium). Found 2026-12-24, review cycle 17. | Open |
| 441 | Audio | The meter view smooths a second time per call, so during a take it falls slower than idle (Low). Found 2026-12-24, review cycle 17. | Open |
| 442 | Build | A version push can still be skipped or released from a later commit (Medium). Found 2026-12-24, review cycle 17. | Fixed 2026-12-24 (by Claude): each push to main gets its own concurrency group (run id), the release job too, and only the commit that set versionName publishes it (fetch-depth 2, parent compared); a parallel create that loses is tolerated. To verify: push three commits within one build; none is cancelled and each version is released from its own commit. |
| 443 | Docs | BUILDING.md describes the launcher's old device choice and permissions (Low). Found 2026-12-24, review cycle 17. | Open |
| 444 | Docs | README still says three phone runs so far (Low). Found 2026-12-24, review cycle 17. | Open |

## Reference folder

The person asked to move stray home-screen captures out of `reference/` or list them here. The
accidental home-screen captures from the first settings run (`reference/original/s-p1-*`) were
overwritten when that run was redone correctly, so none is left. One home-screen capture stays on
purpose: `reference/original/p17b-after-back.png` (and `.txt`), the evidence that the original's
Back key leaves the app.

## Review cycle 1 findings in full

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

### - [x] 286. Slow motion: 120/240 fps through a constrained high-speed session where the phone offers it (re-opens #162)

- **Status:** Fixed 2026-12-23: the lens's high-speed rates are offered on the frame-rate ruler again; such a take is a direct take (#261) whose encoder surface is the recording output of the high-speed session (engine change, ATTRIBUTION.md), captured at 120/240 and played at 30 or 24 fps (slowed) or its own rate (Settings > Slow motion plays at); no sound when slowed. To verify: Release050Test.slowMotionAndTimelapseRates; the emulator lists no high-speed rates, so only the direct-take path is shown there (#261's run). **Real phone:** phone-test's slowmo120 and slowmo240 takes.
- **Found:** 2026-12-23, the person's request (0.5.0)

### - [x] 287. Timelapse video

- **Status:** Fixed 2026-12-23: a frame every 0.5-30 s played at the frame rate, through the pipeline (so looks still apply), no sound; chosen in the frame-rate panel or Settings. To verify: Release050Test.slowMotionAndTimelapseRates; emulator 2026-12-23: a 6 s take with a frame every 0.5 s gave a 500 ms clip (12 frames at 24 fps).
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

### - [x] 312. Pause and resume during a recording: one clip, the timecode going on from where it stopped, the proxy and notes in step

- **Status:** Fixed 2026-12-23 (0.5.1): while recording, a pause button beside the record button pauses the clip and its proxy together (MediaRecorder.pause) and goes on in the same clip; the timecode and the take's length leave the pauses out; the notes are the take's; no pause in a timelapse. To verify: Release051Test.aPausedTakeKeepsCountingFromWhereItStopped (fails with the pauses counted, build/r17_revert.py); emulator 2026-12-23: a 6 s take with a 2 s pause (`--el pause_ms 2000`) gave one clip of 3.96 s and a timecode of 3.985 s. **Test phone:** a paused take with a proxy.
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

### - [x] 337. Phone DNGs carry no lens-shading gain map, so corners come out dark and tinted (Medium)

- **Status:** Fixed 2026-12-23 (0.5.3): the DNG carries the capture's lens shading map as OpcodeList2 (tag 51009): one GainMap opcode per Bayer channel (DngWriter.opcodeList2, from CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP, which the engine asks for with RAW on); the DNG log line says 'lens shading map CxR as gain maps' or 'no lens shading map'. Distortion (WarpRectilinear) is not written. To verify: Release053Test.theDngCarriesTheLensShadingAsFourGainMaps (a 2x2 map gives four GainMaps with the right offsets and gains, and tag 51009 only with a map) (fails with the fix reverted, build/r19_revert.py). **Test phone only** (the emulator's RAW has no shading): an evenly lit wall's DNG has its corners within about 0.3 EV of the centre in a RAW editor.
- **Found:** 2026-12-23, review cycle 14

`DngWriter.kt:112-158; PhotoSaver.dngMeta; Camera2Settings.java:727-731`: RAW_SENSOR data has no shading correction; the engine requests the shading map but the writer drops it (no OpcodeList2/3), so every phone DNG opens with the lens's uncorrected fall-off (1-2 stops at the corners) and colour shading; the emulator's RAW has none, so it looked right. Distortion (WarpRectilinear) is also left out.

**Fix:** Write OpcodeList2 with one GainMap per Bayer plane from the capture's lens shading map (big-endian opcode lists); optionally WarpRectilinear from LENS_DISTORTION. **Test:** Unit test: a 2x2 shading map gives tag 51009 with four GainMap opcodes; phone: an evenly lit wall's DNG has corners within ~0.3 EV of the centre.

### - [x] 345. Left-handed layout puts the tabs and tool rail under a side cutout or navigation bar (Low)

- **Status:** Fixed 2026-12-23 (0.5.3): left-handed, the side insets swap before the layout is mirrored (ControlRules.layoutInsets), so the tabs and the rail keep clear of a left inset. To verify: Release053Test.thePauseButtonStaysClearOfAnOpenPanelAndInsetsSwapWhenMirrored (left inset 120: the rail lands at x >= 120) (fails with the fix reverted, build/r19_revert.py). **Test phone or a 3-button-navigation emulator:** the emulator uses gesture navigation and has no side cutout, so it shows no side inset.
- **Found:** 2026-12-23, review cycle 14

`CineActivity.kt:3115-3116, 3195, 3266`: Mirroring uses the full width but keeps the unmirrored insets, so with the inset on the left (rotation 3 with 3-button navigation, or a left cutout) the tabs and rail sit under it while the inset space stays empty on the right.

**Fix:** Swap the left and right insets when mirroring (or mirror within the inset area). **Test:** Unit test of the mirrored rectangles with left inset 120 (tabs start at x >= 120); emulator screenshot.

### - [x] 353. PHONE-TESTING says the run takes about 15 minutes; it now takes over 20 (Low)

- **Status:** Fixed 2026-12-23 (0.5.3): PHONE-TESTING says about 25-30 minutes. To verify: the next run's log span.
- **Found:** 2026-12-23, review cycle 14

`docs/PHONE-TESTING.md:64`: Run 3 took over 20 minutes before 0.5.1-0.5.2 added the screen tour, a longer HDR wait and release cold starts.

**Fix:** State about 25-30 minutes, or time the next run. **Test:** The next run's log span matches the doc.

## Review cycle 15 findings in full

### - [x] 354. RAW frames not yet written are lost (or read after free) when the camera closes (Medium)

- **Status:** Fixed 2026-12-23 (1.0.0): each RAW frame's rows are copied into the app's own memory the moment it arrives and the camera's Image is closed at once (PhotoSaver.RawFrame, RawRules.copyRows), so a camera closing (Home, a reopen, a Settings change) never takes a frame still to be written with it; the Still tool's DNG does the same. To verify: Release100Test.rawFramesAreCopiedOutAndCountedForThePress (rows copied without the padding, a short last row too) (fails with the fix reverted, build/r20_revert.py). Emulator 2026-12-23 (build/r20_emu.py): a RAW + JPEG bracket of 5, Home 300 ms after the shutter: all 5 DNGs saved, no 'DNG not saved', no crash. **Test phone:** the same at full size (16-bit RAW of the main lens).
- **Found:** 2026-12-23, review cycle 15

`PhotoMode.kt:262-278; PhotoSaver.kt:97-129; CineActivity.kt:972; CameraController2.java:1716-1726, 4198`: Each RAW frame stays a live Image of the engine's RAW reader until its DNG job runs on rm-photo (~150 ms each); onPause, reopens and several Settings/chip changes close the reader without waiting, so a RAW+JPEG bracket of 5 followed by Home a second later loses the queued DNGs ('IllegalStateException') and the one being written reads freed memory and can crash natively. Open Camera waits for its image queue in onPause.

**Fix:** Copy the RAW plane into app-owned memory in onRaw/onRawBurst and close the Image at once, or make onPause and every reopen wait for pending RAW jobs. **Test:** Emulator RAW+JPEG bracket of 5 then HOME 300 ms later: all 5 DNGs saved, no 'DNG not saved'; unit rule that a reopen waits while RAW jobs are pending.

### - [x] 359. A press soon after a direct take is prepared fails with 'Recording could not start' (Low)

- **Status:** Fixed 2026-12-23 (1.0.0): while takes go straight from the camera, a press waits until the camera's session carries the prepared take's own surface ('Preparing the take: press again'; TakeKind.directStartable, ClipRecorder.preparedDirectSurface); nothing is thrown away. To verify: Release100Test.aDirectTakeStartsOnlyOnceTheSessionCarriesItsSurface (fails with the fix reverted, build/r20_revert.py); emulator 2026-12-23 (build/r20_emu.py, `--ez direct true`, a turn 1 s before the press): the take was prepared again ('its turn 180 is now 0') and started ('direct take started ... direct (turn 0)'), no 'direct start failed' (the new surface was in place in time, so the refusal itself didn't fire). **Test phone:** a press right after a turn.
- **Found:** 2026-12-23, review cycle 15

`ClipRecorder.kt:394-401; CineActivity.kt:342, 1865-1875, 2016, 2844-2850`: After a turn (or a stop) the new direct surface reaches the session only when onDirectSurface runs, but the press check passes and start() runs first: the check last_session_extra === s.surface fails, the take is discarded and the person must press again; #334's 'press again' note almost never fires. (Found by two reviews.)

**Fix:** Refuse the press with 'Preparing the take: press again' while direct and the session's surface isn't the prepared one (without discarding), or hold the start until the session is rebuilt. **Test:** Emulator --ez direct true with a turn just before the press: the refusal is logged, no 'direct start failed', and the next press records.

### - [x] 361. On the direct route the greyed Still tool also blocks DNG stills, which never use the pipeline (Low)

- **Status:** Fixed 2026-12-23 (1.0.0): the Still tool greys out on the direct route only when the still format needs the pipeline; a DNG still (its own RAW session) stays (TakeKind.stillRefusal with needsPipeline). To verify: Release100Test.aSlowFormatIsTriedAgainAndDngStillsStayOnTheDirectRoute (fails with the fix reverted, build/r20_revert.py). **Test phone:** HEVC 10-bit (direct there) with DNG stills: a DNG saved.
- **Found:** 2026-12-23, review cycle 15

`CineActivity.kt:1303; Hud.kt:740; Stills.kt:40-56`: The Still icon is disabled whenever takes go straight from the camera, but a DNG still uses its own RAW photo session and worked in 0.5.2; now on the test phone (10-bit is always direct) a DNG still tap does nothing and says nothing.

**Fix:** Grey the Still tool only when the chosen still format needs the pipeline (not DNG). **Test:** Unit rule: direct with DNG allowed, direct with JPEG refused; emulator --ez direct true with DNG saves a DNG.

### - [x] 362. 'Always landscape' or 'Always vertical' is ignored by direct takes; the box switches shape at the press (Low)

- **Status:** Fixed 2026-12-23 (1.0.0): while takes go straight from the camera the box follows the take's tag before the press too (TakeKind.boxVertical), and a Clip shape other than 'Follow how the phone is held' is said once not to apply ('Straight from the camera the clip follows how the phone is held, not Clip shape'). To verify: Release100Test.theBoxFollowsADirectTakeAndTheTabsKeepOutOfTheInset (the box before the press equals the take's shape under each Clip shape) (fails with the fix reverted, build/r20_revert.py).
- **Found:** 2026-12-23, review cycle 15

`CineActivity.kt:1677-1681, 1735-1752, 2076`: Before the press the box follows the Clip shape setting, but a direct take always records the camera frame turned by its tag, so with 'Always landscape' held upright the box jumps from 16:9 to 9:16 at the press and the clip plays vertical; nothing says Clip shape doesn't apply.

**Fix:** While direct, make the box follow the direct tag before the press and tell the person once (or grey Clip shape while direct). **Test:** Unit rule: frame shape before the press equals the take's for a direct spec under each Clip shape mode; emulator screenshots before and during.

### - [x] 363. Sideways, the tab bar still spans the side inset and centres its tabs across it (Low)

- **Status:** Fixed 2026-12-23 (1.0.0): sideways the tabs lie within the usable area and the side inset strip gets only the bar's background (ControlRules.tabsRect, a plain view behind), left- or right-handed. To verify: Release100Test.theBoxFollowsADirectTakeAndTheTabsKeepOutOfTheInset (a 120 px inset on either side) (fails with the fix reverted, build/r20_revert.py). **Test phone or a 3-button-navigation emulator:** this emulator uses gesture navigation and has no side inset.
- **Found:** 2026-12-23, review cycle 15

`CineActivity.kt:3394-3396; Hud.kt:1017`: The tabs are placed from right - railW to the screen edge, through the navigation-bar inset, and centred across it, so with 3-button navigation the highlight and label edges lie under the bar where touches go to the system, left- or right-handed; #345's test checks only the rail.

**Fix:** Place the tabs within the inset and fill the inset strip with the bar's background only. **Test:** Unit test of the landscape rectangles with a 120 px inset on either side; emulator 3-button-navigation screenshot.

### - [x] 365. A pulled cable doesn't give the phone's rotation and settings back, though the doc says it does (Low)

- **Status:** Fixed 2026-12-23 (1.0.0): when the restore's adb calls fail (the cable pulled), phone-test prints and logs the exact commands that give the rotation and the settings back once the phone is connected again; PHONE-TESTING says Ctrl-C restores, a pulled cable gets the commands. To verify: build/r20_phonecheck.sh 2026-12-23: with a fake adb that fails every call, run.log names both settings commands and the settings restore command.
- **Found:** 2026-12-23, review cycle 15

`docs/PHONE-TESTING.md:89; tools/phone-test.sh:95`: With the cable pulled every later adb call fails, restore included, so the phone can stay with auto-rotate off and a forced rotation; the only message is about Reelmark settings, with no commands to put things back.

**Fix:** Limit the claim to Ctrl-C and stops, and when the restore's adb calls fail print the exact commands to run once the phone is back. **Test:** Fake adb failing after the tour's first settings put: run.log names the rotation and the commands.

## 1.0.0 readiness in full

### - [x] 366. The CI workflow's pinned actions (checkout, upload-artifact, download-artifact) run on Node 20 and are to be moved to their current major versions, pinned by commit (Low)

- **Status:** Fixed 2026-12-23: checkout, upload-artifact and download-artifact moved to v7.0.1, v7.0.2 and v8.0.2 (pinned by commit, as Dependabot proposed) in both workflows.
- **Found:** 2026-12-23, review cycle 15's tooling review

## Review cycle 16 findings in full

### - [x] 367. A RAW bracket at full size can run out of memory and crash the app (High)

- **Status:** Fixed 2026-12-23 (1.0.1): the RAW frames a press may count on are capped by the free Java heap, where #354's copies live (RawRules.heapFrames: what is left of the heap after what is used and a 64 MB margin, in frames; RawRules.rawCap = the RAW reader's size, no more than the frames held plus that), used for the format (a longer burst or bracket saves JPEG with the note) and for the press rule; and the frames are copied one at a time in a try that, if a copy fails (OutOfMemoryError included), closes the failing frame and the rest, counts them as failed and says so (RawRules.copyEach), so the camera's frames are always given back and the app keeps running. To verify: Release101Test.rawFramesAreCappedByTheFreeHeap (a 16 MP lens with a 256 MB heap, 40 MB used: fewer than 7 frames, so a RAW + JPEG bracket of 7 saves JPEG) and Release101Test.aCopyThatRunsOutOfMemoryClosesTheRest (the 3rd of 5 throws: 2 copied, the 3rd to 5th closed, 3 counted failed) (fails with the fix reverted, build/r21_revert.py). **Test phone only** (the emulator's RAW frames are small): a RAW + JPEG bracket of 7 at full size saves without a crash, as RAW + JPEG or JPEG with the note.
- **Found:** 2026-12-23, review cycle 16

`PhotoRules.kt:204; PhotoSaver.kt:56; PhotoMode.kt:305; AndroidManifest.xml:25`: #354 copies every RAW frame into a direct ByteBuffer, which on Android comes from the Java heap (largeHeap is false, ~256 MB), but the number allowed is still maxRawImages (256 MB of 16-bit frames): a RAW+JPEG bracket of 7 at 4624x3472 copies 225 MB on the camera thread, where an OutOfMemoryError is uncaught and the app crashes; uncopied frames are never closed. Eight quick single-RAW presses reach the same. The emulator's small RAW frames can't show it.

**Fix:** Cap the RAW frames held by the free Java heap (maxMemory - used - margin) / frame size, used in effectiveFormat and pressFits; copy and close frames one at a time in a try that closes the rest and catches OutOfMemoryError (logged, counted as failed); or copy to native or file-backed memory. **Test:** Unit test of the cap: a 16 MP lens with a 256 MB heap allows fewer than 7, so a bracket of 7 saves JPEG with the note; a unit test that the copy closes all frames when the 3rd throws; test phone: a RAW+JPEG bracket of 7 at full size saves without a crash.

### - [x] 368. A press during a rebuild of the prepared direct take still fails with 'Recording could not start' (Low)

- **Status:** Fixed 2026-12-23 (1.0.1): prepare() clears `ready` before it throws the old slot away, and a build under way is known (ClipRecorder.building), so a press meanwhile is told 'Preparing the take: press again' (TakeKind.directPress gives WAIT_AND_REBUILD) and nothing fails. To verify: Release101Test.thePressOnTheDirectRouteAndItsNote (fails with the fix reverted, build/r21_revert.py); emulator 2026-12-23 (build/r21_emu.py, `--ez direct true`, the build held 2 s by the hook `--el build_delay_ms 2000`, `--ez press_again true`): the press refused with 'Preparing the take: press again', the second press started the take, no 'direct start failed'. **Test phone:** a press on the 30 s re-prepare after moving.
- **Found:** 2026-12-23, review cycle 16

`rec/ClipRecorder.kt:308-309, 402-414; CineActivity.kt:2041, 2334`: prepare() releases the old direct slot but leaves it in ready until build() returns, so the #359 check sees the old surface still in the session and passes; start() then finds the new slot not yet in the session, discards it and the press fails. Happens on the 30 s tick when location moved, a storage change or a settings change just before a press.

**Fix:** Clear ready before discarding in prepare() (the UI check then says 'press again'), or keep the slot and report 'press again' when startDirect's check fails. **Test:** Emulator --ez direct true with a hook holding build() 500 ms after the discard and a press during it: refused with 'press again' or starts, never 'direct start failed'.

### - [x] 369. The 'Clip shape doesn't apply' note for direct takes is never seen (Low)

- **Status:** Fixed 2026-12-23 (1.0.1): the route's note and the Clip shape sentence are one toast (TakeKind.directNote), so nothing hides the second. To verify: Release101Test.thePressOnTheDirectRouteAndItsNote (the Clip shape sentence when Clip shape isn't Auto) (fails with the fix reverted, build/r21_revert.py); emulator 2026-12-23 (`--ez direct true --es clip_shape landscape`): 'note: 10-bit straight from the camera: no look, proxy or stills during the take. The clip follows how the phone is held, not Clip shape'.
- **Found:** 2026-12-23, review cycle 16

`CineActivity.kt:1808-1811`: Two toasts are shown one after the other and the second replaces the first at once, and the once-per-screen flag is then set, so the explanation #362 added never appears.

**Fix:** Say both in one toast, or show the second after the first hides. **Test:** A pure helper returning the direct-route note text, tested to contain the Clip shape sentence when the mode isn't Auto; emulator --ez direct true with Clip shape landscape logs the shown text.

### - [x] 370. A direct take that will never be ready keeps answering 'Preparing the take: press again' (Low)

- **Status:** Fixed 2026-12-23 (1.0.1): the press on the direct route follows one rule (TakeKind.directPress): START when the prepared take's surface is in the session; WAIT_AND_REBUILD when a take is prepared but its surface isn't there (it is offered to the session again) or a build is under way; REPREPARE when nothing is prepared nor in flight; FAILED after a failed build, which says the real reason (ClipRecorder.lastDirectFailure) and prepares again. To verify: Release101Test.thePressOnTheDirectRouteAndItsNote (fails with the fix reverted, build/r21_revert.py); emulator 2026-12-23 (build/r21_emu.py, hook `--ez direct_fail_once true`, `--ez press_again true`): 'direct prepare failed', the press refused with 'The take couldn't be prepared (direct_fail_once test hook (#370)): press again', the second press started a take. **Test phone:** HEVC 10-bit when the encoder refuses Main 10.
- **Found:** 2026-12-23, review cycle 16

`CineActivity.kt:1882-1891, 2041-2045; rec/ClipRecorder.kt:301, 768-772`: If the direct build fails (insertPending, mr.prepare refusing Main 10, no encoder) ready stays null, or if the session rebuild fails the surface is never offered again (sameAs skips re-prepare), so every press says 'press again' for a take that never comes; only a turn, a settings change or a pause gets out.

**Fix:** At the refusal re-offer a prepared surface to the session, re-prepare when nothing is prepared or in flight, and after a failed build give the real reason. **Test:** A pure TakeKind.directPress rule (START / WAIT_AND_REBUILD / REPREPARE / FAILED) unit-tested; emulator hook failing the direct prepare once: the second press starts a take.

## Review cycle 16 findings in full

### - [x] 371. A push during a version's build cancels its release; the version is published from the later commit (Medium)

- **Status:** Fixed 2026-12-23: build.yml's android job no longer cancels in progress on main.
- **Found:** 2026-12-23, review cycle 16

`.github/workflows/build.yml:17-19`: The android job cancels in progress on main, so 1.0.0's own build (edb7cc5) was cancelled by the next push and v1.0.0 was released from 08e089c; harmless that time (docs only), but a fix commit landing mid-build would ship under the earlier version's name and notes.

**Fix:** Don't cancel builds on main (cancel-in-progress only off main), or release only from the commit that changed versionName. **Test:** Push a version bump then a docs commit two minutes later: both builds finish and the release tag points at the bump commit.

### - [x] 373. README's 1.0 text still had outdated claims (Low)

- **Status:** Fixed 2026-12-23: README says 18 looks and picture styles, 'else HEVC, then H.264', and about 0.06-0.2 s.
- **Found:** 2026-12-23, review cycle 16

`README.md:57-58, 66-67, 81-82`: It said four built-in looks (there are 18 looks and picture styles), that a refused codec falls back to H.264 (HEVC is tried first since 0.4.0), and record start 0.06-0.18 s (PERFORMANCE's 1.0.0 table has up to 196 ms).

**Fix:** Say 18 looks and picture styles, 'else HEVC, then H.264', and about 0.06-0.2 s. **Test:** Read README against Looks.kt, the fallback order and PERFORMANCE's table.

### - [x] 374. The release notes pointed at an issue file that is gone, and their #numbers auto-link to GitHub issues (Low)

- **Status:** Fixed 2026-12-23: CHANGELOG names the issue list generically and writes finding numbers in backticks.
- **Found:** 2026-12-23, review cycle 16

`CHANGELOG.md:65 and the #N references`: 'See ISSUES(76).md' was renamed a commit later, and plain #N in release notes links to the repository's own GitHub issue/PR N (Dependabot PRs and review issues already exist), not Reelmark's list.

**Fix:** Name 'the issue list (ISSUES(N).md, linked from the README)' and write finding numbers in backticks. **Test:** No '#N' outside backticks in CHANGELOG.md, and no ISSUES(76) reference.

## Review cycle 17 (1.1.0 validation) findings in full

## Review cycle 17 (1.1.1 validation) findings in full

### - [x] 409. phone-test.sh fails from Git Bash on Windows and when an emulator is also attached (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.1 validation)

`tools/phone-test.sh:26-31`: Git Bash rewrites /sdcard/... arguments to C:/Program Files/Git/sdcard/..., so every result poll missed and each step waited 5 minutes; and the device count refused to run when an emulator was listed even with ANDROID_SERIAL set.

**Fix:** Export MSYS_NO_PATHCONV=1 and MSYS2_ARG_CONV_EXCL='*'; accept a phone named in ANDROID_SERIAL; documented in PHONE-TESTING.md. **Test:** Phone run 4 from Git Bash with the emulator attached got past the self-test and lens steps (2026-12-24).

## Review cycle 17 (phone feedback) findings in full

## Review cycle 17 (1.1.2 validation) findings in full

### - [ ] 419. The viewer's redraw loop multiplies with each clip or proxy toggle (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`MediaViewer.kt:211, 221-227`: Each startClip posts the ticker again without removing it, and it keeps redrawing while paused, so after N toggles N+1 loops redraw 20 times a second.

**Fix:** removeCallbacks before posting; only re-post while playing, scrubbing or seeking. **Test:** Toggle the proxy 10 times, gfxinfo while paused shows no redraws.

### - [ ] 420. A huge or HDR picture can crash the viewer (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`MediaViewer.kt:332-341`: Only Exception is caught, so an OutOfMemoryError on rm-viewer kills the app; an F16 decode at the size limit exceeds Canvas's 100 MB draw limit.

**Fix:** Catch OOM/Throwable; decode to ARGB_8888 or cap the bytes. **Test:** Emulator: open a 16-bit PNG / 10-bit HEIF at 8000 px.

### - [ ] 421. The viewer holds its decoder while the app is in the background (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`MediaViewer.kt:133-136`: pause() only pauses the MediaPlayer, so the hardware decoder stays held when the app is backgrounded with the viewer open.

**Fix:** Release in onStop, keep the position, restart on resume. **Test:** Open a clip, Home, dumpsys media.player shows no player.

### - [ ] 422. A multi-part take's track can be deleted while one part remains (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`MediaScreen.kt:253-290; TrackRules.kt:262`: Results are judged per clip, not per take: if part 1 fails (or its confirmation is cancelled) and part 2 is deleted, the track goes.

**Fix:** Gather all parts' results and decide the track per take. **Test:** Unit test: part 1 FAILED, part 2 DELETED keeps the track.

### - [ ] 423. The Videos and photos row can't recover when only the photos permission is blocked (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`OnboardingScreen.kt:104-134`: ask and onResult judge only READ_MEDIA_VIDEO, so after two denials of photos the row does nothing (no dialog, no settings offer).

**Fix:** Decide blocked/rationale from the first missing permission. **Test:** Unit test of the first-missing pick; emulator: deny photos twice, tap the row, the settings offer shows.

### - [ ] 424. A late sound-clock correction squeezes the first WebM sound packets (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`rec/WebmWriter.kt:399, 407-408`: Packets written before the anchor have no correction; later ones move back 20-60 ms and land before them, so monotonic() spaces them 1 us apart until they catch up.

**Fix:** Hold the sound until the anchor arrives (about 100 ms), or correct before writing anything. **Test:** Unit test: packets before and after an anchor get evenly spaced times.

### - [ ] 425. Tablets upright with a 16:9 clip aren't checked, and the spread gaps would be ~140 dp (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`build/r25_tablet.py; ControlRules uprightGap`: The tablet sheets show only the tall-clip layout upright; with a 16:9 clip each of the three gaps would be about 140 dp.

**Fix:** Add that layout to the tablet sheets; cap the gaps (grow the picture or controls) on tall screens. **Test:** Tablet contact sheets of the upright 16:9 layout.

### - [ ] 426. On very narrow sideways widths the round buttons can still cover the card or meters (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`ControlRules.barsRoundButtons else branch`: s = max(minS, ...) forces 28 dp even when the gap is smaller (e.g. multi-window).

**Fix:** Under 28 dp fall back or hide the buttons, never over the card. **Test:** Extend the unit test to ~360 dp and check the meters' edge too.

### - [ ] 427. Sideways layout sheets are taken with a forced screen rotation, so since #413 they show turned labels (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`build/r23_layouts.py`: rot forces the screen while the virtual phone stays upright, so the labels turn and the sheets don't show a phone really held sideways.

**Fix:** Take sideways sheets with tools/emu.py turn. **Test:** Re-shot r1/r3 sheets show level labels.

### - [ ] 428. A full disk reported only at the muxer's stop still deletes the WebM take (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.2 validation)

`rec/WebmWriter.kt:196-203, 417-427`: The webm_fail_write hook throws before writeSampleData, so the stop-failure catch was likely never exercised; if MediaMuxer reports a full disk only at stop(), writeFailed is false and the take is deleted (the free-space margin is the real guard).

**Fix:** Keep the file when stop() fails and the file holds data, whatever the cause; exercise it with a hook that makes the muxer itself fail. **Test:** Emulator with a nearly full image: the take is kept and plays.

## Review cycle 17 (1.1.3 validation) findings in full

### - [ ] 429. The tool rail's 'A' auto badges don't turn with the phone (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.3 validation)

`ui/Hud.kt:822`: The badge is drawn outside its icon's GlyphTurn rotation, so in turn_1/turn_3 it stays level while the icon turns.

**Fix:** Draw it inside the icon's rotation, as the round buttons do (Hud.kt:517-526). **Test:** tools/emu.py turn both ways with the screen locked upright; screenshots.

### - [ ] 430. TalkBack isn't told when a RAW + JPEG shot's JPEG/RAW controls appear (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.3 validation)

`MediaViewer.kt:122, 380-389`: show() reports the nodes before loadPhotoInfo sets the indices; the late result never calls nodesChanged().

**Fix:** Call root.nodesChanged() after setting the indices and after the picture loads. **Test:** Emulator: open a RAW + JPEG shot; a content-changed event follows the load.

### - [ ] 431. During a take the VU meter reads hotter than the idle VU for speech (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17 (1.1.3 validation)

`CineActivity.kt:1008; AudioMeter.kt:256`: The take path uses peak/1.414 as the rms, exact only for a sine; speech (12-18 dB crest) reads about 9-15 dB higher in VU during a take.

**Fix:** WebM: expose the real rms since the last read; MediaRecorder (peak only): show Peak during a take or say so in Settings. **Test:** Unit test: the same non-sine blocks through the idle loop and the take path give the same VU (WebM).

## Review cycle 17 findings in full

### - [ ] 432. Upright with a 16:9 clip, everything jumps ~86 dp when a panel opens or closes, including at the start of a take (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`CineActivity.kt:3698-3704, 3733; ControlPanel.kt:111; CineActivity.kt:2431`: uprightGap splits the spare height after subtracting the open panel, so opening a panel moves the picture ~43 dp and the record row, readouts and tools ~86 dp (1080x2340/420). Closing a readout's panel at the same spot hits something else; pressing record with a panel open closes it and the record button drops mid-take, so the stop press misses.

**Fix:** Keep the controls in place: reserve the panel's room in the gaps always, or let the open panel lie over the lower gap. **Test:** Unit test on a pure layout helper (record-row y equal with the panel open and closed); emulator 1080x2340/420, 16:9 clip, screen locked upright: screenshots before/after opening the FPS panel and after pressing record with a panel open; the record button doesn't move.

### - [ ] 433. The label turn also runs with auto-rotate on, so labels swing a quarter turn and back, and lie sideways at ~56-67 degrees (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`CineActivity.kt:352, 1036-1037; ui/GlyphTurn.kt target; OrientationMath.KEEP`: updateGlyphTurn fires when the app's quarter changes (56 degrees) but the system rotates later (~67 degrees plus settle); nothing checks whether the screen will follow, so with auto-rotate on every turn animates -90 then back, and at ~60 degrees the labels stay sideways on a portrait screen.

**Fix:** Turn the labels only when the screen won't follow (ACCELEROMETER_ROTATION == 0, or the orientation locked by the rotate button/lock); otherwise target 0. **Test:** Unit test target(device, display, screenFollows) gives 0 when the screen follows; emulator with auto-rotate on: screenrecord a turn shows no swing; a 60 degree tilt keeps labels level.

### - [ ] 434. Turned toasts run off the screen and the turned battery lands on the readouts (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`CineActivity.kt:1061-1066, 3564-3573, 3678, 3742`: With the screen locked upright and the phone sideways, the toast is measured at the screen width then turned 90 degrees about a centre ~90 dp below the top, so a ~360 dp message runs off the top or under the status bar; the battery's text sits at its box's left end and turns onto the readouts row (or under the status bar).

**Fix:** When turned, measure the toast against the available height and clamp its centre; give the battery and resolution badge centred/square boxes before turning. **Test:** Unit test of a centre-clamp helper; emulator, auto-rotate off, turn 90 and 270: a long toast is fully on screen and the battery clear of the LENS cell (screenshots).

### - [ ] 435. The level never reads level with the phone sideways and the screen locked upright (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`CineActivity.kt:3059-3061; ui/OverlayDrawer.kt:93, 108-109`: Roll is measured against the display rotation (0 when locked upright), so a level sideways phone reads ~90 degrees: isLevel is never true and the end marks stay screen-horizontal, vertical to the person, unlike everything else that now turns.

**Fix:** Measure roll against the quarter the phone is held in (display rotation plus the glyph turn); turn the marks, bubble and ticks by GlyphTurn.deg. **Test:** Unit test: gravity along +x with screen rotation 0 and the phone held at 90 gives roll 0; emulator: auto-rotate off, turn 90, the horizon shows in the accent colour with the marks along the horizon.

### - [ ] 436. The 'upper half brighter' exposure tap uses the screen's y when the labels are turned (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`CineActivity.kt:3241`: With the phone sideways and the screen locked upright, the person's top is the screen's left or right half, so taps give + or - by screen y.

**Fix:** Choose the axis from the turn in TouchRules (-90: x < w/2, +90: x > w/2, 180: y > h/2). **Test:** Unit test TouchRules.upperHalf for all four turns.

### - [ ] 437. Icons on screens that don't turn (Slate, first-run screen, panel lock) turn on their own (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`ui/Icons.kt:68-72; SlateScreen.kt:242, 290-291; OnboardingScreen.kt:198; ControlPanel.kt:1067`: Icons turn by default with GlyphTurn.deg, so on the Slate the steppers point up/down while the text stays level, and onboarding ticks and the panel padlock lie on their side.

**Fix:** Pass turn=false on screens that don't turn, or turn their whole content. **Test:** Emulator: auto-rotate off, turn 270, open the Slate: arrows point left and right.

### - [ ] 438. The idle meter's ballistics run slow and skip sound when the phone delivers audio in chunks over 10 ms (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`AudioMeter.kt:224-258`: After each 10 ms read, readNow drains waiting blocks and keeps the newest, but Ballistics.next is still given 10 ms and partial blocks are discarded unmeasured. With 20 ms audio periods every loop skips a block: VU rises in ~600 ms instead of ~300 ms (the meter trails the sound) and Peak ignores half the audio.

**Fix:** Pass the real length read (skipped and partial included) to Ballistics.next, capped after a backlog; measure peak/rms over every block and partial read. **Test:** Unit test with a fake reader whose readNow returns one more block after every read (20 ms period): VU settles in the same number of samples as a 10 ms reader; a loud sample in the drained block shows in Peak.

### - [ ] 439. Opening a clip waits behind thumbnail loads, and a late open can land on another tab (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`MediaScreen.kt:124-133, 820-830, 856`: The proxy lookup for a tapped clip runs on the 2-thread pool shared with thumbnail loads, so the viewer can take a second or more right after Media opens; showViewer doesn't check the tab, so switching to Camera in that window opens the viewer (and a MediaPlayer) on the hidden Media screen. Also MediaViewer.show() doesn't reset processedIndex/rawIndex (with #430).

**Fix:** Look the proxy up on its own thread or after opening; only show the viewer if Media is still shown and the tap is the latest; reset both indices in show(). **Test:** Emulator: 30+ clips, tap at once, tap-to-viewer under ~150 ms; a hook that taps then switches to Camera 50 ms later leaves the viewer closed and no MediaPlayer.

### - [ ] 440. After every resume of a VP9 take the requested key frame is dropped, so the picture is damaged for up to 1 s (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`rec/ClipRecorder.kt:281-283; rec/FramePipeline.kt:113; rec/WebmWriter.kt:421; TakeKind.kt:95`: resume() asks for a sync frame and closes the pause at R, then unholds the target; the first frames drawn are stamped at exposure start, 30-100 ms before R, so the key frame falls inside the pause and the writer drops it; later inter frames reference a missing key frame until the next natural one. Paced takes can round the first stamp before R too.

**Fix:** Give the target the resume time: skip frames stamped before it and clamp paced stamps to at least it, so the first encoded frame after the sync request is kept (or place a key frame inside an ended pause at its end). **Test:** Unit test StampRule: held then released at R; stamp(R-30ms) = -1, stamp(R+3ms) >= R, also with a pace; emulator: VP9 take with two pauses, ffprobe shows a key packet first after each gap.

### - [ ] 441. The meter view smooths a second time per call, so during a take it falls slower than idle (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`ui/Hud.kt:187`: Meters.set falls 25% per call on top of the ballistics already applied upstream; the take meter calls it at most 25 times a second (fewer on a busy UI thread) against ~33 idle, so tails hang on longer during takes.

**Fix:** Drop the extra fall (ballistics are upstream) or make it time-based. **Test:** Unit test of a pure fall rule: 5x40 ms and 8x25 ms give the same level after 200 ms.

### - [x] 442. A version push can still be skipped or released from a later commit (Medium)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`.github/workflows/build.yml:18-21, ~87`: cancel-in-progress false only protects the running build; GitHub keeps one pending run per group and a newer push cancels the pending one, so a version commit pushed between two others loses its build and the release is made from the later commit (or a version is never released).

**Fix:** No concurrency group for pushes to main (every push builds; the release job already skips existing versions). **Test:** Push three commits within one build: none shows cancelled, and each version is released from its own commit.

### - [ ] 443. BUILDING.md describes the launcher's old device choice and permissions (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`BUILDING.md:144, 148-150; launcher/ReelmarkLauncher.java:152-165`: It says the launcher runs on the connected phone or emulator and that permissions are granted on first start; it now picks emulators only (a phone only via EMU_SERIAL) and installs with -g.

**Fix:** Describe the emulator-only choice, EMU_SERIAL and -g. **Test:** BUILDING.md matches the findDevice() comment.

### - [ ] 444. README still says three phone runs so far (Low)

- **Status:** Open
- **Found:** 2026-12-24, review cycle 17

`README.md:20`: Phone run 4 is cited in the issue list and several runs exist.

**Fix:** Give the current count or drop it. **Test:** grep README against the list.
