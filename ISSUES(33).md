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
| Open | 9 |
| Fixed in part | 9 |
| Fixed, not yet verified by a separate check | 15 |
| Total here | 33 |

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
## Work list

| # | Area | Finding | Status |
|---|---|---|---|
| 3 | Camera | Lens-distortion correction was not offered. Fixed 2026-12-22: "Correct lens distortion" (on by default) requests Android's distortion correction on lenses that offer it. | Fixed. To verify on a phone whose lens lists distortion correction (see 25). Re-checked 2026-12-22: present; see #47, #48. Cycle 2: not verified: needs a real phone (#25). Cycle 3 prep 2026-12-22: still needs a real phone (#25): none of the emulator's lenses lists distortion correction. Cycle 3: not verified: needs a real phone (#25). Cycle 4: not verified: needs a real phone (#25). Cycle 5: not verified: code is in (Camera2Settings sets DISTORTION_CORRECTION_MODE); needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 6: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 8: not verified: code in; needs a phone whose lens lists distortion correction (#25). Cycle 9: not verified: code in; needs a phone whose lens lists distortion correction (#25); the phone test gets a guided step (#221). |
| 25 | Camera | Lens correction (3) cannot be seen on the emulator: none of its lenses lists distortion correction. | Open: needs a real phone. |
| 26 | Recording | The proxy is written video first, then sound (not interleaved). Players handle it; streaming a proxy would start slower. | Open, low. |
| 65 | Speed | Overlay drawing allocates every frame and reads the preview back on the UI thread (Low). Found 2026-12-22, review cycle 1. | Fixed in part 2026-12-22: the overlay reuses its rectangles and caches the focus-assist colour filter (no allocation per frame); false colour grabs into two reused bitmaps and skips a grab while the last is still being processed. Still open: TextureView.getBitmap runs on the UI thread every 150 ms with false colour on, and settings are read per draw (cheap map lookups). To verify: gfxinfo jank with false colour and focus assist on, before and after. |
| 99 | Camera | Lens correction switched off may skew focus and metering regions (to confirm in the docs) (Low). Found 2026-12-22, review cycle 2. | Open |
| 113 | Recording | '4K' clips are upscaled from a stream of at most 1920x1440 (Medium). Found 2026-12-22, review cycle 3. | Fixed 2026-12-22: The pipeline's stream is chosen by the clip's size (LensCatalog.streamLimitFor): at least the old 1920x1440 and up to the clip's long side, so a 3840 clip gets a stream up to 3840 a side above LEGACY; LEGACY stays within 1080p. Once the camera is set up the clip size is known: it is remembered per lens and resolution and the camera is reopened once with the larger stream. When even the largest stream can't fill the clip, Reelmark says so once ('This lens gives WxH for a ... clip here: the picture is scaled up'). To verify: unit tests LensCatalogTest.fourKClipsGetAFourKStream (3840x2880 for a 4K clip, 1920x1440 for 1080p, LEGACY within 1080p) and streamFillsTheClipOrNot. Observed on the emulator 2026-12-22: the emulator only offers 720p: no reopen at start, and in portrait the log says 'clip 1280x720 is cut from 960x540 of the stream' with the message shown once. A real 4K phone is still to check. Known limit: in portrait a landscape clip is cut from the stream's short side, so 4K in portrait would need a stream of 5120 x 3840. Cycle 4: not verified: stream choice tested (fourKClipsGetAFourKStream), but no real 4K phone run; see #133, #134. Cycle 5: not verified: pipeline crops the stream to the clip shape, but only the emulator's 720p stream has been seen; needs a real 4K phone. Cycle 6: not verified: code in; needs a real 4K phone. Cycle 6: not verified: code in; needs a real 4K phone. Cycle 8: not verified: code in; needs a real 4K phone. Cycle 9: not verified: code in; needs a real 4K phone. |
| 133 | Recording | The 4K pipeline stream isn't checked against what the camera guarantees, and a failed 4K session comes back after every reopen (Medium). Found 2026-12-22, review cycle 4. | Fixed 2026-12-22: Above the 1080p-class default, the pipeline stream stays within the camera's largest recording size (the box LIMITED and better guarantee beside the preview: 2880x2160 of a 4:3 sensor for a 3840x2160 recorder, not 3840x2880), and sizes whose shortest frame time is too long for the frame rate are skipped. If the camera fails with a larger stream stored for a lens and resolution, that pair is marked failed, the person is told, and the camera reopens once with the standard stream (and stays on it). The engine comment says what is guaranteed. To verify: unit tests LensCatalogTest.fourKStreamStaysWithinTheRecordingSize (fails with the uncapped limit, checked 2026-12-22) and streamMustKeepUpWithTheFrameRate. The fallback after a failed 4K session needs a real 4K phone (the emulator offers only 720p, where no larger stream is used). Cycle 5: not verified: engine comment and stream cap verified by read; the fallback after a failed 4K session needs a real 4K phone. Cycle 6: not verified: fallback code in (onCameraFailed); needs a real 4K phone. Cycle 6: not verified: stream cap tests pass; the fallback after a failed 4K session needs a real 4K phone. Cycle 8: not verified: stream cap tested; the fallback needs a real 4K phone, and since #201 a device error after set-up never reaches it (#208). Cycle 9: not verified: stream cap tested and the fallback is CameraRecovery's STANDARD_STREAM step (aLargerStreamFallsBackFirst); needs a 4K phone whose larger-stream session fails. |
| 151 | Feature | Reelmark's own log curve (RM Log) with its gamut handling and a built-in RM Log to Rec.709 LUT (plus three more looks); the camera's own log / 10-bit HDR output where offered, with the right metadata. Asked 2026-12-22. | Fixed in part 2026-12-23: RM Log and the looks are documented in docs/COLOUR.md (`RmLog.kt`, `Looks.kt`); RM Log is made in the camera's tone curve where the lens takes one (engine hook `custom_tonemap_curve`), else on the GPU from sRGB, or from HLG10 for HDR clips (engine hook `dynamic_range_profile`; recorded with the camera's HLG recording profile, which carries the 10-bit and HLG metadata, MediaRecorder.setVideoProfile). Not done: vendor log profiles, because Camera2 exposes none as a standard profile. To verify: ColourTest (documented points, smooth toe, inverse, camera curve, looks' grey/white/black, HLG scaling); emulator: GPU path (the emulator's lenses take no curve and offer no HLG). **Real phone:** the in-camera curve, HLG10 recording and its metadata. **Fixed in part, see #163, #164** (cycle 5). 2026-12-23: #163 and #164 are fixed; HLG clips now take no look or log. Stays fixed in part: no vendor log profile is offered (Camera2 lists none as a standard profile). |
| 154 | Feature | Video formats: H.264, HEVC 8/10-bit, AV1 where an encoder exists; MP4/MOV where Android allows; bitrate and key-frame interval; AAC and PCM where a container allows. Asked 2026-12-22. | Fixed 2026-12-23: `rec/Formats.kt` (pure rules) and the recorder: H.264, HEVC, HEVC 10-bit (Main 10, 10-bit GL surfaces), HEVC HDR (HLG) and AV1, each only where an encoder takes the clip's size; bitrate Auto or 10-200 Mbit/s. Greyed out with the reason: MOV (Android writes MP4, not MOV), PCM (MP4 from Android can't hold it), key-frame interval (Android's recorder sets it). To verify: FormatsCapsTest; emulator 2026-12-23: an AV1 clip recorded (the file's sample entry is `av01`); HEVC greyed out there ("the encoder doesn't take 1280x720", the emulator's software encoder). **Real phone:** HEVC 10-bit, HLG. Cycle 5: not verified: H.264 and AV1 proven (FormatsCapsTest, dated av01 run); HEVC 10-bit and HLG have no device proof; frame rate not checked (#169); HLG problems #163, #164. 2026-12-23: the frame rate is checked now (#169); on the emulator HEVC falls back to H.264 with a message (its encoder stops at 512x512); HLG with a look or log is blocked (#164). **Real phone:** HEVC 10-bit, HLG. Cycle 6: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone; 8-bit GPU surfaces: #187. Cycle 6: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 8: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. Cycle 9: not verified: H.264, AV1 and the rate rule proven; HEVC 10-bit and HLG need a real phone. |
| 155 | Feature | Stills: JPEG, HEIF/HEIC, AVIF, PNG, WebP, DNG (RAW) where offered, JPEG XL; only what the device can produce, others greyed out with the reason. Asked 2026-12-22. | Fixed 2026-12-23: the Still tool grabs the current frame from the pipeline (with the clip's look), also while recording: `Stills.kt`, `rec/StillWriter.kt` (HEIC/AVIF through the phone's HEVC/AV1 encoder in Android's HEIF muxer, 512x512 tiles where the encoder is small); DNG through the engine's photo mode with RAW for that one picture. To verify: self-test `stills` (every offered format decodes back, 43-46 dB; PNG exact); emulator 2026-12-23: the DNG flow ran (photo mode, RAW frame, back to video), but Android's DngCreator refused the emulator's RAW metadata ("Missing metadata fields for tag BaselineExposure") and Reelmark said so. **Real phone:** DNG. Cycle 5: not verified: JPEG, PNG, WebP, HEIC, AVIF and JXL proven only by the self-test's 640x480 grab; full-size stills and stills while recording untested (#176, #178); DNG has no proof (the emulator's DngCreator refused). Emulator 2026-12-23: the self-test's stills step now uses the full stream (1280x960), and all six offered formats decode back (JPEG 47.2 dB, HEIC 46.4, AVIF 44.9, PNG exact, WebP 46.6, JPEG XL 47.8). A still during a take in each of JPEG, HEIC, AVIF, PNG, WebP and JPEG XL (record tests `--ez still true --es still_format X`, 4 s takes): each still was saved, the take kept recording and was saved. Three stills in a 10 s take cost no frames (#178), and a still that runs out of memory leaves the take intact (#176). **Real phone:** DNG, and 4K stills. Cycle 6: not verified: six formats proven at full stream size and during a take; DNG needs a real phone (and #195 on multi-lens phones). Cycle 6: not verified: six formats proven at full stream size and during a take; DNG needs a real phone. Cycle 8: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. Cycle 9: not verified: six formats proven at full stream size and during a take; DNG and 4K stills need a real phone. |
| 157 | Feature | Use the camera's full potential: every capability per lens (all lenses, highest sizes and rates incl. high speed, 10-bit/HDR, RAW, every stabilisation mode, manual controls, AE/AF/AWB locks, peaking/zebra/false colour, zoom ratio, torch, noise reduction and edge modes, tone map and colour correction modes, face detection), with each lens's real limits. Asked 2026-12-22. | Fixed in part 2026-12-23: `LensCaps.kt` reads every capability per lens (pure rules unit-tested) and offers it: Settings > Camera processing (noise reduction, sharpening, colour-fringe correction, tone-curve quality, optical stabilisation: only the lens's own modes), the Stabilisation panel (Off / On / Preview / Optical), the Exposure panel (AE lock, torch), Focus AUTO off holds the distance autofocus found, face boxes, 120/240 fps where a lens lists high-speed rates; manual controls, zoom ratio and the WB lock were there. All through the engine hook `extra_request_keys` (applied at once). To verify: FormatsCapsTest; emulator 2026-12-23: Camera info lists the emulator's lenses (Limited level, RAW, no high speed, no HLG). **Real phone:** high-speed recording, OIS, preview stabilisation, the modes the emulator doesn't list, face boxes. **Fixed in part, see #162, #165, #166, #168, #169** (cycle 5). 2026-12-23: those five are fixed. Stays fixed in part: 120/240 fps are no longer offered (#162) until a constrained high-speed session can carry the pipeline. |
| 164 | Recording | HLG clips' colour tagging can't match what the GPU writes (Medium). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: **Choice made: HLG with a look or log is blocked, with the reason.** With the HLG codec the LUT modes are off, and the plan is No LUT whatever the setting says. The LUT tool greys out 'Look in clip' and 'Log in clip' and shows 'Not with HLG'. Settings > LUT use greys them out with 'HDR (HLG) clips are recorded as the camera gives them: no look or log with HLG'. The encoder's surface is created with EGL_GL_COLORSPACE_BT2020_HLG_EXT where `EGL_EXT_gl_colorspace_bt2020_hlg` exists (`FramePipeline.hlgSurfaces`). Without it, HLG is greyed out ('the GPU can't tag its picture as HLG here') and the recorder records H.264 and says so. To verify: FormatsCapsTest.hlgNeedsAGpuThatCanTagIt. Emulator 2026-12-23: `--es codec hlg --es colour_mode look` records with colour 'none'. The LUT tool, upright and in both landscape directions, offers only No LUT with 'Not with HLG'. **Real HLG phone:** ffprobe shows arib-std-b67 / bt2020 for a 'No LUT' clip. The emulator has neither HLG10 nor the EGL extension (2026-12-23: correction, its front camera and lenses do list HLG10, and an HLG10 session there crashes the emulator; see docs/EMULATOR.md). Cycle 6: not verified: EGL colour space, hlgSurfaces probe and greying rules are in (hlgNeedsAGpuThatCanTagIt); ffprobe tagging needs a real HLG phone; 8-bit-surface case: #187. Cycle 6: not verified: code in and hlgNeedsAGpuThatCanTagIt discriminates; ffprobe tagging needs a real HLG phone. Cycle 8: not verified: code in and the greying test discriminates; ffprobe tagging needs a real HLG phone. Cycle 9: not verified: code in, greying test discriminates; ffprobe tagging needs a real HLG phone. |
| 165 | Camera | Turning AE lock, the torch or a processing mode off doesn't reach the camera (Medium). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: The engine remembers every key the app has applied (`reelmark_applied_keys`, filled by `Camera2Settings.applyExtraKeys`). `reapplyReelmarkSettings()` gives each dropped key the camera's own value (from a fresh TEMPLATE_RECORD or PREVIEW request, then the engine's `setupBuilder`) and logs which ('Reelmark keys given back to the camera: ...'). To verify: emulator 2026-12-23: Settings > Noise reduction Off, then Camera default: 'request keys for Back 14mm: android.noiseReduction.mode=0', then 'none' and 'given back ... =0' (this lens's own template is Off too); sharpening the same. After a switch to Front W 27mm, the dropped key came back as that camera's template value (1), not the app's 0. **Real phone:** no emulator lens lists AE lock or a torch. Check AE lock on then off (the exposure follows the scene again) and torch on then off (it goes out). Cycle 6: not verified: restore mechanism verified for noise reduction (dated 'given back' log); AE lock and torch off need a real phone; keys wrongly emptied: #184. Cycle 6: not verified: code in, but neither dated run can fail: the noise-reduction run restores Off, which is also the template value, and the Front W case doesn't use the restore path (see #203); AE lock and torch need a real phone. 2026-12-23: a run that fails without the restore is recorded on #203. Cycle 8: not verified: restore mechanism now proven at request level by #203's run; AE lock off and torch off need a real phone. Cycle 9: not verified: restore proven at request level (#203); AE lock off and torch off need a real phone (guided step: #221). |
| 177 | Colour | 10-bit clips with a look use an 8-bit LUT texture (Low). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: On OpenGL ES 3 with 10-bit surfaces the LUT is uploaded as GL_RGB10_A2 (`Lut.packed3d10`, `packedTiled10`); 8-bit clips and OpenGL ES 2 keep RGBA8. To verify: LoaderAndTableTest.tenBitTablesKeepEveryNodeWithinHalfACode (a smooth 65-point table: every packed node within 1/1023 of its value, where 8 bits would be off by more). **Real 10-bit phone:** how the GPU filters the 10-bit texture. The emulator gives 8-bit surfaces, so it never takes this path. Cycle 6: not verified: RGB10_A2 upload and packer read correct; the test checks only the packer (#196); the GL path needs a 10-bit phone. Cycle 6: not verified: upload and packer share lutTenBit and the test discriminates; the GL path needs a 10-bit phone. Cycle 8: not verified: code in, packer test discriminates; the 10-bit GL path needs a 10-bit phone. Cycle 9: not verified: code in, packer test discriminates; 10-bit GL path needs a 10-bit phone. |
| 178 | Stills | A full-size still read back on the GL thread may hold up recording frames (Low). Found 2026-12-23, review cycle 5. | Fixed 2026-12-23: On OpenGL ES 3 the still is read through a pixel buffer object: glReadPixels into it returns at once, and the copy out happens in a later GL task. The shader flips the picture (no row flip on the CPU), and the bitmap is made on the still thread. To verify: emulator 2026-12-23, 10 s takes at 24 fps (the emulator camera delivers about 16): with no stills 159 frames, with three JPEG stills 159 frames; grab 16-21 ms each in the log. **Real phone:** a 4K still during a 4K take. **Fixed in part, see #191** (cycle 6). Completed 2026-12-23 by #191 (Fixed, not yet verified). **Fixed in part, see #198** (cycle 7). Completed 2026-12-23 by #198 (Fixed, not yet verified). Cycle 8: not verified: completed by #198, which is not yet verified. Cycle 9: not verified: completed by #198, still unverified. |
| 187 | Recording | 10-bit and HLG codecs are offered and recorded even when the GPU only gives 8-bit surfaces; an HLG surface EGL refuses leaves no working recorder (Medium). Found 2026-12-23, review cycle 6. | Fixed 2026-12-23: FramePipeline probes once at GL start whether a recordable 10-bit config exists (`tenBitAvailable`) and logs it. Settings greys out HEVC 10-bit and HLG without it ('the GPU has no 10-bit surfaces to record from here'). The recorder's choice uses the pipeline's real surfaces (`surfaces10`) and falls back to H.264 with a message giving the reason. If the HLG-tagged surface is refused, the recorder prepares once more as H.264 and says so. To verify: FormatsCapsTest.tenBitCodecsNeedTenBitSurfaces (fails with the rule removed, checked 2026-12-23). Emulator 2026-12-23: 'GL ready: ... 8-bit surfaces, 10-bit recordable not available, HLG surface tag not available'. `--es codec hevc10` recorded H.264 with the message; the reason shown there is the size one, because the emulator's HEVC encoder stops at 512x512. **Real phone:** a GPU without 10-bit configs, and the HLG surface retry. Cycle 6: not verified: probe and Settings greying in, tenBitCodecsNeedTenBitSurfaces discriminates; the emulator fell back for the size reason, and the HLG-surface retry is proven by nothing (a hook forcing hlgSurfaces true and addTarget(hlg) null would show it); H.264 targets on a 10-bit pipeline: #199. Emulator 2026-12-23, that hook (`--es codec hlg --ez hlg_refused true`, back lens): 'eglCreateWindowSurface (BT.2020 HLG) refused: hlg_refused test hook', 'the HLG recording surface was refused: trying H.264 (AVC)', the message 'HLG can't be recorded here (the GPU refused its surface): recording H.264 (AVC)', and the take recorded a 1280x720 clip. The first run gave that message at every prepare; the recorder now remembers the refusal and says it once (checked in a second run). On a 10-bit pipeline the retry is HEVC 10-bit (#199). **Real phone:** a real EGL refusing the HLG tag. **Fixed in part, see #205, #206** (cycle 8). Completed 2026-12-23 by #205, #206 (Fixed, not yet verified). Cycle 9: not verified: completed by #205 and #206; #206 verified, #205 fixed in part (#213). |
| 198 | Speed | A 4K still's 33 MB copy-out is still allocated and copied on the GL thread during a take (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: `grab()` allocates the copy's memory on the still thread before it posts to the GL thread. The GL thread copies out of the mapped pixel buffer in 2 MB slices, one task each, so frames are drawn between them; the buffer is unmapped after the last slice and on any error. `grab()` waits up to 4 s (2 s for the GPU, then the slices). To verify: emulator 2026-12-23: two JPEG stills during a 4 s take: 'still 960x1280 copied out in 3 slices of up to 2 MB, the longest 21 ms on the GL thread', both saved, the take saved. The longest slice is the first, which includes the map; on the emulator the map copies the pixels from the host GPU. **Real phone:** a 10 s 4K30 take with three 4K stills (17 slices each), frames against duration x fps, compared with a take without stills. Cycle 8: not verified: slicing in (output allocated on the still thread, 2 MB slices, unmap after last slice and in catch) and logged; the longest task is still the mapping one (21 ms on the emulator), so the per-task time at 4K needs the real-phone 4K30 take. Cycle 9: not verified: slicing in; the per-slice time at 4K needs the real-phone 4K30 take. |
| 199 | Recording | On a 10-bit pipeline, H.264 targets (proxy, the HLG retry, size fallbacks) get 10-bit EGL surfaces (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: **Choice made: on a 10-bit pipeline only 10-bit codecs, rather than a second (8-bit) EGL config.** `Formats.fallbacks`: on a 10-bit pipeline a clip falls back only to HEVC 10-bit (HLG to HEVC 10-bit), and is refused with a reason when no 10-bit codec takes it. The proxy is HEVC 10-bit there (`Formats.proxyCodec`) or left out with a note ('No proxy with 10-bit clips on this phone'). #187's HLG retry takes HEVC 10-bit on 10-bit surfaces and H.264 on 8-bit ones. The other route, an 8-bit config for 8-bit targets through EGL_KHR_no_config_context, can't even be tried on this emulator, which has no 10-bit configs. To verify: Cycle7Test.aTenBitPipelineFeedsOnlyTenBitEncoders (fails with the 10-bit fallback rule, or the proxy rule, reverted, checked 2026-12-23). **Real 10-bit phone:** an HEVC 10-bit take with proxy gives a readable HEVC 10-bit proxy with the right colours; the forced HLG retry records HEVC 10-bit. **Fixed in part, see #204** (cycle 8). Completed 2026-12-23 by #204 (Fixed, not yet verified). Cycle 9: not verified: rules verified (Cycle7Test); its completion #204 is fixed in part (#213, #216, #217); a readable HEVC 10-bit proxy needs a 10-bit phone. |
| 202 | Stills | A JPEG XL still during a 4K take may always be refused by the 192 MB recording budget (Low). Found 2026-12-23, review cycle 7. | Fixed 2026-12-23: **Behaviour made sensible; the measurement is real-phone only.** A JPEG XL still taken during a take, larger than 4.2 MP, is grabbed at no more than 4.2 MP, keeping its shape (`Stills.stillSize`: 2732x1536 for a 4K frame), and the message says 'smaller while recording'. That size is estimated (about 25 bytes a pixel in libjxl) to fit the 192 MB recording budget. To verify: Cycle7Test.aJpegXlDuringATakeIsMadeSmaller (fails with the rule reverted, checked 2026-12-23). **Real 4K phone only:** a JPEG XL during a 4K take is saved, and whether a full-size one would have exceeded the budget (log the budget used). The emulator's 1280x960 stream is below the limit, so it never makes a still smaller. Cycle 8: not verified: rule wired and Cycle7Test.aJpegXlDuringATakeIsMadeSmaller discriminates; whether a 2732x1536 encode fits the 192 MB budget needs a real 4K phone. Cycle 9: not verified: rule wired and discriminating; the 192 MB budget at 2732x1536 needs a 4K phone. |
| 204 | Recording | On a 10-bit pipeline a frame rate or size the 10-bit encoder can't take leaves no recorder, with a false 'no encoder' message (Medium). Found 2026-12-23, review cycle 8. | Fixed 2026-12-23: **The bit depth now follows the codec that will really be recorded** (the reviewers' preferred fix). `Formats.recorded` gives what a clip will really be recorded as, from what the GPU can do (`tenBitAvailable`, HLG tagging), not this screen's surfaces. `rebuildIfBitDepthChanged` (codec choice, preset, Reset, and now every prepare) rebuilds the screen with that bit depth. So HEVC 10-bit at a rate or size its encoder can't take gets 8-bit surfaces and an H.264 clip, with 'HEVC 10-bit can't record 3840x2160 at 60 fps here (the encoder doesn't take 3840x2160 at 60 fps): recording H.264', as before #199. The decision is saved per codec (no rebuild at every start), and a test running at the rebuild goes on in the rebuilt screen. To verify: Cycle8Test.aRateTheTenBitEncoderCantTakeRecordsH264WithTheReason (choose with AVC at 60 fps and Main 10 at most 30 fps at 4K: H.264, with the reason naming the 60 fps limit; with the old bit-depth rule it returns null, checked by reverting 2026-12-23). Emulator 2026-12-23: a record test with `--es codec hevc10`. Log: 'GL ready: ... 8-bit surfaces, 10-bit recordable not available', '8/10-bit change: rebuilding the screen for 8-bit GL surfaces (HEVC 10-bit (Main 10) wanted)', 'test carried into the screen rebuilt', 'HEVC 10-bit (Main 10) can't record 1280x720 at 24 fps here (the encoder doesn't take 1280x720): recording H.264 (AVC)'; the clip recorded, and `pipeline_ten_bit_hevc10=false` was saved. **Real phone:** the rate case itself, a Main 10 encoder that stops at 4K30. **Fixed in part, see #213, #216, #217** (cycle 9). |
| 205 | Colour | HLG10 is asked of the camera even when the recorder can't record HLG: fallback clips get HLG pixels on an untagged surface, and the emulator crashes (Low). Found 2026-12-23, review cycle 8. | Fixed 2026-12-23: HLG10 is asked of the camera only when an HLG clip can really be recorded: the codec is HLG, the lens and Android 13+ offer it, the camera has an HLG recording profile, and the GPU tags HLG on 10-bit surfaces and hasn't refused it. Before the pipeline is up that isn't known, so none is asked for; the first prepare asks for it and reopens (`matchRecordedCodec`) if the clip will really be HLG. After an HLG refusal with the camera still sending HLG, the screen sets the camera back to SDR before the fallback clip (`onRecordedCodecChanged`), so no clip gets HLG pixels on an untagged surface. To verify: Cycle8Test.hlgIsOnlyRecordedWhereItCanBe (HLG only with an HLG lens, the HLG tag and 10-bit surfaces). Emulator 2026-12-23, the case that crashed this emulator at every start: a record test on Front UW 13mm with `--es codec hlg`. Log: 'session built from output configurations (physical lens 6, dynamic range wanted 0)', 'session configured ... dynamic range 0'; the clip recorded and the emulator stayed up. Then two cold starts with that saved (HLG codec, front lens 6): 'dynamic range 0' both times, no rebuild, the emulator up. An older build crashed it in the same state (docs/EMULATOR.md). **Real HLG phone:** with the forced refusal, ffprobe of the fallback clip shows bt709 and the picture isn't flat. **Fixed in part, see #213** (cycle 9). |
| 210 | Tools | On Android 11-13 the record test's lens extra and the self-test's first lens switch are queued and never opened (Low). Found 2026-12-23, review cycle 8. | Fixed 2026-12-23: The record test's lens and the self-test's lens switches are posted (`ui.post { selectLens(...) }`), not made from inside the camera set-up. After every set-up a posted second look (`settleAfterSetup`) opens a tap that waited during the set-up itself, once the engine counts the camera as open. **No Android 11-13 image on this machine** (only API 35), so this is a unit test of the order plus a code read. To verify: Cycle8Test.aTapMadeDuringTheSetUpIsOpenedJustAfter (a lens chosen while the camera counts as opening waits, and the look just after the set-up opens it). Code read: both test entry points now post; the self-test's `move` also waits until each lens is really open before it checks. Emulator 2026-12-23 (API 35): the self-test's `move` passes on both LUT paths. **Real phone or image, Android 11-13:** a record test with `--ei lens 1` records on lens 1 and the self-test's `move` passes. Cycle 9: not verified: both test entry points post their lens switch and settleAfterSetup is in, but Cycle8Test.aTapMadeDuringTheSetUpIsOpenedJustAfter only exercises LensTaps.settled, which existed before (see #222); the Android 11-13 order needs an API 30-33 image or phone. |
| 212 | Feature | A look in the proxy only ('proxy LUT'): the main clip keeps the log while the proxy carries the chosen LUT. Asked 2026-12-23. | Fixed 2026-12-23: **The look in the proxy only.** With 'Log recorded, look on screen' the clip keeps RM Log (or the camera's own log curve) for grading while the proxy copy carries the chosen LUT, as cinema cameras do. UI chosen: a 'Look in proxy' switch in Settings > Colour (on by default; a tap while it has no effect says why: proxy off, No LUT, 'Look recorded', HLG) and a 'Look in proxy' chip in the LUT tool, shown with 'Log in clip' when the proxy is on. The rule is pure (`ColourPlan.proxyLut`, `lutAtPress`). The proxy target gets its own LUT flag (`ClipRecorder.start(..., proxyLut)`). A press waits for the LUT when the proxy needs it (#160), and the proxy's program is among those warmed up (#189). The notes say what the proxy carries ('Clip: RM Log; proxy: look RM Rich', plus `proxy_lut`), and Media now shows the colour note on a line of its own. Presets and Reset include the switch. HLG takes no look, so its proxy has none either (#164). On a 10-bit pipeline the proxy is HEVC 10-bit with the look from the 10-bit LUT texture, or there is no proxy, with a note. To verify: ProxyLookTest (which target gets the LUT in each mode, the press refusal, the note, the warm-up; whichTargetGetsTheLut, aProxyThatNeedsTheLutWaitsForItAtThePress and theNoteSaysWhatTheProxyCarries fail with the proxy's rule set back to 'same as the clip', checked by reverting 2026-12-23). Emulator 2026-12-23: record test `--es codec hevc --es colour_mode log --es lut b:rmmono --ez proxy true`, log 'proxy with the look, clip without'. Both files pulled and a frame of each at 2 s compared (`build/r9_frames.py`): the clip 1280x720 colour spread 23.8, luma contrast 56.5, mean 166 (flat RM Log); the proxy 640x368 colour spread 0.0 (RM Mono), contrast 75.2, mean 98 (graded). The notes read 'Clip: RM Log; proxy: look RM Mono' with proxy_lut b:rmmono, shown in Media. The LUT tool, the Settings row and Media were checked upright and in both landscape directions. Speed unchanged (docs/PERFORMANCE.md). **Real phone:** tools/phone-test.sh's proxy-look take (HEVC, log, RM Rich, proxy on; both files and a frame of each); a 10-bit proxy needs a 10-bit phone. **Fixed in part, see #214, #215** (cycle 9). |
| 213 | Recording | A refused HLG surface on a 10-bit phone rebuilds the screen without end, and nothing records (Medium). Found 2026-12-23, review cycle 9. | Open |
| 214 | Colour | With the proxy on, a LUT that can't be read blocks every 'Log recorded' take, although the clip doesn't use it (Medium). Found 2026-12-23, review cycle 9. | Open |
| 215 | Colour | The press rule and the notes go by the Proxy setting, not by whether the take really has a proxy (Low). Found 2026-12-23, review cycle 9. | Open |
| 216 | Tools | A test carried into the rebuilt screen loses its hold time, stills and hooks (Low). Found 2026-12-23, review cycle 9. | Open |
| 217 | Speed | With a 10-bit codec saved, the first prepare builds the encoder list on the UI thread (Low). Found 2026-12-23, review cycle 9. | Open |
| 218 | Tools | phone-test.sh never finds the self-test result and waits 4 minutes for nothing (Medium). Found 2026-12-23, review cycle 9. | Fixed 2026-12-23 (outside the builder, since the person is about to run the script): each run passes self_test 'selftest_<time>.json' and saves it as selftest.json. To verify: Emulator dry run 2026-12-23 07:01-07:27 (local debug APK, extra offline adb entry present): selftest.json with all 10 steps passed. |
| 219 | Tools | phone-test.sh carries on after a failed install and tests the old app, or nothing (Medium). Found 2026-12-23, review cycle 9. | Fixed 2026-12-23 (outside the builder, since the person is about to run the script): the install's own output must contain Success, otherwise the script stops with the uninstall hint (set -o pipefail as well). To verify: code read; a mismatched-key install on a phone shows the hint. |
| 220 | Tools | phone-test.sh takes leak their settings into later takes (stills and the 60 s take run at 60 fps, vertical, with the proxy) (Medium). Found 2026-12-23, review cycle 9. | Fixed 2026-12-23 (outside the builder, since the person is about to run the script): every take starts from one baseline (codec hevc, colour none, LUT b:rm709, proxy off, look in proxy on, landscape, 24 fps, JPEG) plus its own extras; the end puts the same defaults back, and the doc says so. To verify: Emulator dry run 2026-12-23 07:01-07:27 (local debug APK, extra offline adb entry present): after fps60 and vertical, rec-stills-*.json and rec-long60.json show 1280x720 at 24 fps. |
| 221 | Tools | The phone test can't show AE lock, torch or lens correction, which the issue list waits on (Low). Found 2026-12-23, review cycle 9. | Fixed 2026-12-23 (outside the builder, since the person is about to run the script): a guided by-hand step (torch, AE lock, lens correction) saves by-hand.txt and controls-log.txt; Reelmark's log is captured for the whole run; adb is pinned to the one phone (ANDROID_SERIAL), with time limits on the final calls; the doc notes ffmpeg-free and HEVC. To verify: Emulator dry run 2026-12-23 07:01-07:27 (local debug APK, extra offline adb entry present): by-hand.txt and controls-log.txt written, the run finished and made its archive. The real torch, AE lock and lens-correction answers come with the first phone run. |
| 222 | Tests | #210's unit test can't fail without its fix (Low). Found 2026-12-23, review cycle 9. | Open |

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

### - [x] 204. On a 10-bit pipeline a frame rate or size the 10-bit encoder can't take leaves no recorder, with a false 'no encoder' message (Medium)

- **Status:** Fixed 2026-12-23. **The bit depth now follows the codec that will really be recorded** (the reviewers' preferred fix). `Formats.recorded` gives what a clip will really be recorded as, from what the GPU can do (`tenBitAvailable`, HLG tagging), not this screen's surfaces. `rebuildIfBitDepthChanged` (codec choice, preset, Reset, and now every prepare) rebuilds the screen with that bit depth. So HEVC 10-bit at a rate or size its encoder can't take gets 8-bit surfaces and an H.264 clip, with 'HEVC 10-bit can't record 3840x2160 at 60 fps here (the encoder doesn't take 3840x2160 at 60 fps): recording H.264', as before #199. The decision is saved per codec (no rebuild at every start), and a test running at the rebuild goes on in the rebuilt screen.
- **Found:** 2026-12-23, review cycle 8

`rec/Formats.kt:93-95; rec/ClipRecorder.kt:452-460, 989-992; ControlPanel.kt:537-543; SettingsScreen.kt:269-275`: After #199, choose(..., pipelineTenBit = true) only tries the wanted codec and HEVC 10-bit, but the FPS ruler and Resolution ignore the codec. HEVC 10-bit at 4K30 then 60 fps on a phone whose Main10 encoder stops at 30 while AVC takes 60: build() gets null, says 'No encoder on this phone records 3840x2160 at 60 fps' (false: H.264 would) with an empty log reason, and every press is refused; before #199 it recorded H.264 with a message. HLG falls back the same way. (Found by two reviews.)

**Fix:** Let the 8/10-bit decision follow the codec that will really be recorded (rebuildIfBitDepthChanged uses choose's result, so the pipeline rebuilds 8-bit and falls back to H.264 as before), or grey out the rates/sizes the chosen 10-bit encoder can't take; at least name HEVC 10-bit's limit and suggest an 8-bit codec. **Test:** Unit test choose(HEVC10, [avc 60 fps, hevc10 max 30], 3840x2160, 60, pipelineTenBit = true): a usable outcome, or a message naming HEVC 10-bit (null with 'no encoder' today); emulator hook capping the HEVC10 rate shows the corrected behaviour.

**To verify:** Cycle8Test.aRateTheTenBitEncoderCantTakeRecordsH264WithTheReason (choose with AVC at 60 fps and Main 10 at most 30 fps at 4K: H.264, with the reason naming the 60 fps limit; with the old bit-depth rule it returns null, checked by reverting 2026-12-23). Emulator 2026-12-23: a record test with `--es codec hevc10`. Log: 'GL ready: ... 8-bit surfaces, 10-bit recordable not available', '8/10-bit change: rebuilding the screen for 8-bit GL surfaces (HEVC 10-bit (Main 10) wanted)', 'test carried into the screen rebuilt', 'HEVC 10-bit (Main 10) can't record 1280x720 at 24 fps here (the encoder doesn't take 1280x720): recording H.264 (AVC)'; the clip recorded, and `pipeline_ten_bit_hevc10=false` was saved. **Real phone:** the rate case itself, a Main 10 encoder that stops at 4K30.

### - [x] 205. HLG10 is asked of the camera even when the recorder can't record HLG: fallback clips get HLG pixels on an untagged surface, and the emulator crashes (Low)

- **Status:** Fixed 2026-12-23. HLG10 is asked of the camera only when an HLG clip can really be recorded: the codec is HLG, the lens and Android 13+ offer it, the camera has an HLG recording profile, and the GPU tags HLG on 10-bit surfaces and hasn't refused it. Before the pipeline is up that isn't known, so none is asked for; the first prepare asks for it and reopens (`matchRecordedCodec`) if the clip will really be HLG. After an HLG refusal with the camera still sending HLG, the screen sets the camera back to SDR before the fallback clip (`onRecordedCodecChanged`), so no clip gets HLG pixels on an untagged surface.
- **Found:** 2026-12-23, review cycle 8

`CineActivity.kt:902-903; ColourController.kt:68-71, 88; ClipRecorder.kt:452, 490-501`: dynamic_range_profile = HLG10 follows only the saved codec and l.hlg10, ignoring hlgSurfaces, surfaces10, hlgProfile and hlgSurfaceRefused, while the colour plan passes the camera's HLG picture through unchanged. After #187's refusal (or any fallback) the clip is HEVC 10-bit/H.264 untagged but holds HLG-curve pixels: flat and wrongly coloured, for every take in that run. On the emulator, a saved HLG codec with a front lens (lenses 4-6 list HLG10, no HLG surface tag) crashes the emulator at every start (docs/EMULATOR.md).

**Fix:** Ask for HLG10 only when an HLG clip can really be recorded (codec HLG, l.hlg10, API 33+, hlgProfile != null, and once known hlgSurfaces && surfaces10 && !hlgSurfaceRefused); after a refusal re-run applyLensOutputs and reopen so the fallback gets SDR. **Test:** Emulator: --es codec hlg on a front lens logs 'dynamic range 0', no HLG10 session, and the emulator stays up (crashes today); real HLG phone with the forced refusal: ffprobe of the retried clip shows bt709 and the picture isn't flat.

**To verify:** Cycle8Test.hlgIsOnlyRecordedWhereItCanBe (HLG only with an HLG lens, the HLG tag and 10-bit surfaces). Emulator 2026-12-23, the case that crashed this emulator at every start: a record test on Front UW 13mm with `--es codec hlg`. Log: 'session built from output configurations (physical lens 6, dynamic range wanted 0)', 'session configured ... dynamic range 0'; the clip recorded and the emulator stayed up. Then two cold starts with that saved (HLG codec, front lens 6): 'dynamic range 0' both times, no rebuild, the emulator up. An older build crashed it in the same state (docs/EMULATOR.md). **Real HLG phone:** with the forced refusal, ffprobe of the fallback clip shows bt709 and the picture isn't flat.

### - [x] 210. On Android 11-13 the record test's lens extra and the self-test's first lens switch are queued and never opened (Low)

- **Status:** Fixed 2026-12-23. The record test's lens and the self-test's lens switches are posted (`ui.post { selectLens(...) }`), not made from inside the camera set-up. After every set-up a posted second look (`settleAfterSetup`) opens a tap that waited during the set-up itself, once the engine counts the camera as open. **No Android 11-13 image on this machine** (only API 35), so this is a unit test of the order plus a code read.
- **Found:** 2026-12-23, review cycle 8

`CineActivity.kt:1491, 1496; SelfTest.kt:127; Preview.java:1849-1850; CameraController2.java:5951`: Below API 34 wait_until_started is true, so onCameraSetup runs before camera_open_state = OPENED and isOpeningCamera is still true; selectLens from there (record test --ei lens N, SelfTest.nextLens) lands in lensTaps as a waiting tap that nothing settles. A record test with a lens never records and the self-test's move step fails, on exactly the real phones the 'needs a real phone' rows depend on; the API 35 emulator never shows it.

**Fix:** Call those with ui.post { selectLens(...) } as openWaitingLens already does. **Test:** On an API 33 emulator image or phone: record test with --ei lens 1 records on lens 1 and the self-test move step passes.

**To verify:** Cycle8Test.aTapMadeDuringTheSetUpIsOpenedJustAfter (a lens chosen while the camera counts as opening waits, and the look just after the set-up opens it). Code read: both test entry points now post; the self-test's `move` also waits until each lens is really open before it checks. Emulator 2026-12-23 (API 35): the self-test's `move` passes on both LUT paths. **Real phone or image, Android 11-13:** a record test with `--ei lens 1` records on lens 1 and the self-test's `move` passes.

## Review cycle 9 findings in full

### - [ ] 213. A refused HLG surface on a 10-bit phone rebuilds the screen without end, and nothing records (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 9

`CineActivity.kt:289-316, 375, 2014; ClipRecorder.kt:521-537`: On a phone with an HLG10 lens and 10-bit configs whose EGL refuses the HLG-tagged surface: build() sets hlgSurfaceRefused and posts onRecordedCodecChanged; recordedCodec (Formats.recorded with pipelineTenBit = false) then answers H.264, saves 8-bit and recreates; the new onCreate's resetTestHooks clears hlgSurfaceRefused (release builds too); the 8-bit screen answers HLG again, saves 10-bit and recreates; and so on, reopening the camera and toasting each time with no take ever prepared. A single pass also contradicts #199's rule (HLG retry is HEVC 10-bit on 10-bit surfaces).

**Fix:** Don't clear hlgSurfaceRefused on the app's own rebuilds (only in a fresh debug launch with test extras); make recordedCodec follow the recorder's fallback after a refusal (HLG → HEVC 10-bit when available), so a refusal doesn't flip the bit depth. **Test:** TestHooksTest: a creation with saved state and no extras keeps hlgSurfaceRefused; unit test: HLG wanted, tag refused, 10-bit available, HEVC10 takes the clip → HEVC10; real 10-bit phone with --es codec hlg --ez hlg_refused true: at most one '8/10-bit change' and the take records.

### - [ ] 214. With the proxy on, a LUT that can't be read blocks every 'Log recorded' take, although the clip doesn't use it (Medium)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 9

`colour/LutState.kt:48-52; ColourController.kt:173; CineActivity.kt:1192`: refusal now refuses whenever lutAtPress(proxy) holds, and 'Look in proxy' defaults on, so in Log mode with Proxy on and an unreadable f:mylook.cube every press is refused ('can't be read: choose another, or turn Look in proxy off'). In 0.1.0 the same settings recorded the log clip; a look only the proxy carries now costs the main take.

**Fix:** Refuse a failed LUT only when the clip needs it (recordLut); when only the proxy wanted it, record with proxyLut = false, warn once and let the note say the proxy has no look (keep a short wait while it is still loading if wanted). **Test:** ProxyLookTest: refusal(log, failed, not uploaded, proxy = true) is null (fails today); emulator: --es colour_mode log --es lut f:missing.cube --ez proxy true records a clip and an ungraded proxy, with the warning.

### - [ ] 215. The press rule and the notes go by the Proxy setting, not by whether the take really has a proxy (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 9

`CineActivity.kt:1211, 1223; ColourController.kt:173, 176; rec/ClipRecorder.kt:243-247, 547-566`: The recorder drops the proxy when no HEVC 10-bit encoder takes it on a 10-bit pipeline, when it can't be prepared, or when it fails to start, but notes still say 'Clip: RM Log; proxy: look X' with proxy_lut set (and Media shows it), and the press waits for or refuses on a LUT nothing records. (Found by two reviews.)

**Fix:** Have the recorder publish whether the ready/started slot has a proxy target and use it in pressRefusal, noteForPress, proxy_lut and the proxyLut passed to start (or rewrite the note at onStarted). **Test:** Unit test of refusal/note with no real proxy; emulator: --ez proxy true --ez fail_proxy_start true --es colour_mode log: notes carry no 'proxy: look' and proxy_lut is empty.

### - [ ] 216. A test carried into the rebuilt screen loses its hold time, stills and hooks (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 9

`CineActivity.kt:171-174, 302, 375, 385-394`: carriedTest keeps only the test paths and the lens; the rebuilt screen's readTestExtras resets every hook and returns before reading extras, so hold_ms falls back to 2500, stills and double_press are lost, and hooks like hlg_refused or max_bytes vanish while the run still reports a pass (e.g. phone-test's 4 s HLG take becomes 2.5 s).

**Fix:** Carry the whole extras Bundle and apply it again after resetTestHooks in the rebuilt screen. **Test:** Emulator: clear pipeline_ten_bit_hevc10, record test --es codec hevc10 --el hold_ms 6000 --ei stills 1: 'test carried' logged, clip ~6 s, one still saved.

### - [ ] 217. With a 10-bit codec saved, the first prepare builds the encoder list on the UI thread (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 9

`CineActivity.kt:294-295, 310-325, 1131; ClipRecorder.kt:1006-1026`: Since #204, prepareRecorder → rebuildIfBitDepthChanged → recordedCodec calls encoderList() on the UI thread for HEVC 10-bit or HLG, blocking on codecLock while rm-codecs still builds MediaCodecList at camera-ready, undoing #87/#115 for 10-bit users; not measured with a 10-bit codec saved.

**Fix:** Have rm-codecs build the encoder cache too; while it is null use the saved per-codec decision and check again next prepare (or decide on the recorder thread and post the rebuild). **Test:** Cold starts with --es codec hevc10 vs h264: camera-ready within noise and no 'codec list built on thread main' line.

### - [x] 218. phone-test.sh never finds the self-test result and waits 4 minutes for nothing (Medium)

- **Status:** Fixed 2026-12-23: each run passes self_test 'selftest_<time>.json' and saves it as selftest.json.
- **Found:** 2026-12-23, review cycle 9

`tools/phone-test.sh:84-85; SelfTest.kt:435`: The script passes self_test 'selftest' and waits for selftest.json, but SelfTest writes exactly the name given (no extension), so the archive never has the self-test; a fixed name also lets a second run pull the previous result, and firstRunOf ignores a name used within the last 20 tests.

**Fix:** Use a fresh name with .json per run and save it as selftest.json in the archive. **Test:** Two runs in a row each produce a selftest.json with that run's steps and no '(no result for selftest)'.

**To verify:** Emulator dry run 2026-12-23 07:01-07:27 (local debug APK, extra offline adb entry present): selftest.json with all 10 steps passed.

### - [x] 219. phone-test.sh carries on after a failed install and tests the old app, or nothing (Medium)

- **Status:** Fixed 2026-12-23: the install's own output must contain Success, otherwise the script stops with the uninstall hint (set -o pipefail as well).
- **Found:** 2026-12-23, review cycle 9

`tools/phone-test.sh:42-43`: The install's status comes from tee (no pipefail), so INSTALL_FAILED_UPDATE_INCOMPATIBLE (a locally built Reelmark on the phone) never shows the uninstall hint and the run tests the old build; with no Reelmark at all every step times out for ~30 minutes.

**Fix:** Check the install's own output for Success and stop with the hint otherwise; compare the installed versionName with the APK's. **Test:** Install a build signed with another key, run the script: it stops at once with the uninstall hint.

**To verify:** code read; a mismatched-key install on a phone shows the hint.

### - [x] 220. phone-test.sh takes leak their settings into later takes (stills and the 60 s take run at 60 fps, vertical, with the proxy) (Medium)

- **Status:** Fixed 2026-12-23: every take starts from one baseline (codec hevc, colour none, LUT b:rm709, proxy off, look in proxy on, landscape, 24 fps, JPEG) plus its own extras; the end puts the same defaults back, and the doc says so.
- **Found:** 2026-12-23, review cycle 9

`tools/phone-test.sh:157-174; CineActivity.kt:423-437`: Record-test settings stay saved and each take sets only its own extras, so after fps60, vertical and proxy-look the stills takes and long60 inherit 60 fps, vertical and proxy; the lens-list takes use whatever was saved, and the final reset leaves LUT, colour mode and look-in-proxy changed, while the doc says nothing changes.

**Fix:** Pass the full baseline (codec, colour_mode, lut, proxy, look_in_proxy, vertical, fps, still_format) on every take plus its overrides; reset all of them at the end and say in the doc that Reelmark's own settings are reset to defaults. **Test:** After a run rec-stills-jpeg.json and rec-long60.json show fps 24 and landscape frames.

**To verify:** Emulator dry run 2026-12-23 07:01-07:27 (local debug APK, extra offline adb entry present): after fps60 and vertical, rec-stills-*.json and rec-long60.json show 1280x720 at 24 fps.

### - [x] 221. The phone test can't show AE lock, torch or lens correction, which the issue list waits on (Low)

- **Status:** Fixed 2026-12-23: a guided by-hand step (torch, AE lock, lens correction) saves by-hand.txt and controls-log.txt; Reelmark's log is captured for the whole run; adb is pinned to the one phone (ANDROID_SERIAL), with time limits on the final calls; the doc notes ffmpeg-free and HEVC.
- **Found:** 2026-12-23, review cycle 9

`tools/phone-test.sh; docs/PHONE-TESTING.md:3-5`: There is no step or hook for the torch, AE lock or distortion correction, so #3, #25 and #165 stay unverified after a phone run although the doc lists them; ffmpeg-free may also lack an HEVC decoder for the frame grabs.

**Fix:** Add a guided manual step (torch on/off, AE lock on/off with Enter between) and grep logcat for the keys given back and distortionCorrection; note RPM Fusion's ffmpeg if HEVC decoding is missing. **Test:** A phone run whose logcat-reelmark.txt shows flash.mode and aeLock given back, and the distortion mode on a lens that lists it.

**To verify:** Emulator dry run 2026-12-23 07:01-07:27 (local debug APK, extra offline adb entry present): by-hand.txt and controls-log.txt written, the run finished and made its archive. The real torch, AE lock and lens-correction answers come with the first phone run.

### - [ ] 222. #210's unit test can't fail without its fix (Low)

- **Status:** Open
- **Found:** 2026-12-23, review cycle 9

`Cycle8Test.aTapMadeDuringTheSetUpIsOpenedJustAfter; CineActivity.kt:1638; SelfTest`: The test only exercises LensTaps.settled, which existed before #210; the fix (posting the test lens switches, settleAfterSetup) isn't covered, and the API 35 emulator can't show the Android 11-13 order.

**Fix:** Factor the 'set-up while still opening' decision into a pure function used by onCameraSetup and test it with opening = true; or run on an API 30-33 image. **Test:** The new test fails with the posting reverted (record the revert).
