# Changelog

Each version's section is also its release notes on the
[Releases page](https://github.com/zolikabakia/Reelmark/releases) (the build takes the section
whose heading starts with the version). Two downloads come with every version:

- `reelmark-<version>.apk`: the app.
- `reelmark-<version>-debug-with-test-hooks.apk`: **for testing only.** The same app with the test
  hooks that `tools/phone-test.sh` drives (see docs/PHONE-TESTING.md); not optimised, and it
  starts slower. Both carry the same signature, so either installs over the other.

## 1.4.10 (2026-12-26)

From the check of 1.4.9:

- **The meter's source check listens to the microphone you chose** (`#603`), as the meter and the
  recording do. With a second built-in microphone chosen, the offset it keeps now belongs to that
  microphone.

## 1.4.9 (2026-12-26)

Fixes from a code review of 1.4.3-1.4.8:

- **Letting go of the shutter while the camera focuses stops a held burst** (`#596`). Before, the burst
  could run on to its most pictures.
- **With a Bluetooth headset or a voice source, the meter reads what the clip records** (`#597`). The
  faster meter source is used only for the built-in microphone.
- **The meter's source check measures the source the meter really uses** (`#598`), and it waits for the
  meter's own microphone to close first (`#599`).
- **After a narrow upright screen, the sideways storage chip shows the full time again** (`#600`).
- **The picture count on the shutter rises during a held burst** (`#601`).
- **Phone test:** the VP9 meter checks now grade the take with the meter's reader on, not the
  reader-off take recorded after it (`#602`).

## 1.4.8 (2026-12-26)

From the check of 1.4.7:

- **Tests** (`#595`): a test now catches it if a refused burst ever fails to free the shutter. The app
  itself behaves as in 1.4.7.

## 1.4.7 (2026-12-26)

Fixes from the check of 1.4.6:

- **A burst the camera turns away frees the shutter at once again** (`#591`). Only when the camera is
  still taking a picture does the shutter wait for its last capture.
- **An error or the camera closing ends that wait** (`#592`), so it can't drop your next picture or
  end your next press.
- **Tests** (`#593`, `#594`): the engine's side of the burst stop is now checked too, and a stale comment
  is updated.

## 1.4.6 (2026-12-26)

Fixes from the check of 1.4.5:

- **A held burst the camera refuses always ends** (`#584`), even when the camera was still focusing or
  metering. A stop asked before the burst has started now cancels it, and a picture that still
  arrives stops it again.
- **After a refused burst the shutter waits for the camera's last capture** (`#585`). That capture is
  not saved as a stray photo, and its completion can no longer end your next press.
- **With the controls turned by Reelmark**, menus open over the readout column every way round
  (`#586`): both turn directions, a vertical clip, and left-handed.
- **The sideways sound meter shows its dB scale again** on a phone, with the channel labels (`#588`).
- **Upright with a landscape clip on a short screen**, the timecode starts after the storage chip
  (`#589`).
- **Tests and tidying** (`#587`, `#590`):
  - The tests now check that the burst refusal, the solid menu backing and the top bar are really
    wired in.
  - The test and build logs are saved.
  - Stale comments are updated, and a constant is renamed.

## 1.4.5 (2026-12-26)

Fixes from the check of 1.4.4:

- **Menus over the readout column are solid** (`#576`): the readouts' values no longer show through.
  Tall menus stop above the rotate and hide buttons (`#577`).
- **With the controls turned by Reelmark**, sideways menus also open beside the picture, not over it
  (`#578`).
- **The zoom pill stays up** when you zoom again while it fades (`#579`).
- **A held burst the camera doesn't start always stops** (`#575`). The camera's own burst is
  stopped too, and a long exposure gets time for its first picture (3 s plus twice the exposure). The
  burst's pictures also keep to their rate better (`#580`).
- **Short screens:**
  - Sideways, a histogram too small to read is left out, and the sound meter drops its labels and
    scale rather than drawing them over each other (`#582`).
  - Upright with a landscape clip, the picture keeps its height; the storage card becomes a short chip
    in the top bar, and the narrow top-bar rule applies there too (`#583`).
- **Phone test:** the meter's source check now fails when no offset could be kept (`#574`). The clock
  pill's sizing has a test that catches the old behaviour (`#581`).

## 1.4.4 (2026-12-26)

Fixes from the check of 1.4.3:

- **Sideways, menus open beside the picture, not over it** (`#561`). On 16:9 and 2.39 frames there
  was no free room beside the picture, so each menu now opens over the left readout column, made a
  little narrower where it must be. The picture and the record button stay clear.
- **Photo sideways: the mode buttons hug the shutter** (`#562`), with Video and Media level with
  it, and the strip has one even backing when Reelmark turns the controls (`#566`).
- **The zoom pill shows at its full size**, at least 40 dp tall, upright too (`#563`).
- **The meter drops to idle at the stop** even when a last level was on its way (`#564`).
- **The meter can be calibrated to the recording** (`#565`). It reads a faster microphone source
  than the recording, so Reelmark can compare the two side by side and keep their difference. The
  phone test now checks that a VP9 clip sounds the same with the meter running as without it.
- **On a narrow screen the top bar fits** (`#568`). The storage chip shows a short time ('3h44') and
  drops its icon before the time is cut, and the timecode gets more room.
- **The clock pill fits the picture** with large system text (`#569`), and so does the resolution
  badge.
- **Narrow readout labels are one size** across the row (`#570`).
- **A burst the camera refuses to start ends cleanly** (`#571`). The shutter is free again and a
  message says so. **After a wait, a burst's pictures stay evenly spaced** (`#572`).
- **Phone test** (`#573`): the held burst's rate (at least 7 a second at 10) and whether the camera's
  continuous burst ran are checked.

## 1.4.3 (2026-12-26)

Fixes from the heavy phone test of 1.4.0:

- **The sound meter follows the sound sooner** (`#551`). The delay came from the microphone source the
  recording uses, which buffers its input. The meter now reads through a low-latency source with the
  smallest buffer, also during VP9 takes, and drops straight to the idle level when you press stop.
- **Sideways, the clock and battery sit in the corner** at the top of the mode strip, clear of the
  picture (`#552`).
- **Sideways, the picture is centred** between the two columns, and a menu opens in the free space
  beside the picture when it fits there. It covers the picture only when there is no room
  (`#553`).
- **Photo sideways is balanced** (`#554`). The mode buttons sit around the shutter, and the histogram
  fills the left column.
- **The zoom shows over the middle of the picture** on a dark pill while you pinch or zoom, no longer
  over the readouts (`#555`).
- **The torch has its own tool button** in Video and Photo, and the focus tool says AF or MF
  (`#556`). A lens without a torch says so when you tap the button.
- **A held burst reaches its rate** (`#557`). It now uses the camera's continuous burst at the rate
  you set; each picture is saved in the background as it arrives. When the burst ends, Reelmark shows
  how many pictures it took and the rate it reached.
- **The frame rate menu's value line** no longer pokes out to the left of its box (`#559`).
- **On a narrow screen the readout labels fit** (`#560`). They get smaller, SHUTTER becomes SHTR and
  the auto mark becomes a dot, so nothing overlaps or is cut.
- **Phone test script** (`#558`): every take starts from the 16:9 frame and the 4:3 photo shape, and
  the script says when ffprobe is missing.

## 1.4.2 (2026-12-25)

Small fixes from the check of 1.4.1:

- **Menus keep their shape when the screen changes under them** (`#546`). An open menu now gets its
  shape before the screen is laid out, also when the window is resized. This was checked by turning
  the phone and switching layouts with menus open.
- **Menus upright** no longer show a stray straight line above their rounded top (`#547`).
- **Messages always have a backing**, also over the readouts, and the stabilisation message goes when
  its menu closes (`#548`).
- **The clock and battery shrink to fit** before anything is cut, for example with large system text
  on a narrow screen (`#549`).
- **The frame rate's value box** no longer touches the menu's left edge (`#550`).

## 1.4.1 (2026-12-25)

Fixes from the check of 1.4.0:

- **The clock and battery are never cut off** (`#538`). Upright, the pill lost the battery level; it now
  sits at the top centre of the picture as it does sideways, as wide as its words, and puts the battery
  under the clock if one line doesn't fit.
- **Menus stand out and stay compact** (`#539`). Popovers now have a solid backing with an edge, so they
  show over the black margins, and they keep clear of the clock. The frame rate menu is about half its
  old size: one column, with the timelapse as a single chip you tap to step through its choices.
- **White balance on A** starts fresh when you change lens or switch back to auto (`#540`), and shows a
  dash until the camera reports its estimate, instead of the manual value (`#541`).
- **The recording direction lock was checked against real takes** on the emulator: its arrow matches the
  clip's up in every hold (`#542`). The final look is for the test phone.
- **The stabilisation menu says why On is off** when the lens can't stabilise video (`#544`).
- Smaller internal fixes: menus decide their shape before the screen is laid out (`#543`), and the notes
  and layout figures now match the code (`#545`).

## 1.4.0 (2026-12-25)

**A calmer camera screen.** After the last phone test, the layout was the main thing to fix. It now
follows a few simple rules (see docs/LAYOUT.md): the picture first, thin edges, few taps and nothing in
the way.

- **The phone's bars are gone from the camera screen** (`#527`). Swipe from an edge to see them for a
  moment. Reelmark shows the clock, the battery and whether it is charging in a small pill that turns
  with the controls (Settings > Show the clock and battery).
- **Even margins, nothing cut off** (`#528`, `#529`, `#530`). The edges keep the same space on opposite
  sides in every direction, clear of the camera cutout and the phone's rounded corners, so no panel,
  label or A badge is clipped.
- **Menus open beside what you tapped** (`#535`). A readout or tool opens a small panel next to it,
  only as big as its contents. The readouts stay in view and nothing moves.
- **The picture holds still when only the controls turn** (`#537`). With auto-rotate off, turning the
  phone turns Reelmark's controls; the picture keeps its size and place instead of shrinking and
  growing back.
- **Auto shows what the camera is using** (`#526`). On A, the white balance now shows the camera's real
  estimate in kelvin with its tint (it said 15000K and 0), smoothed so it doesn't flicker; shutter and
  ISO update five times a second.
- **A taller histogram** sideways, using the room the column has (`#531`).
- **A level you can see** (`#532`): a thicker line with a dark outline, in white, amber, green, red, cyan
  or magenta, thin, normal or bold (Settings > Level line colour and strength).
- **Themes** (`#533`): purple, pink and high contrast (pure black and white with one bright accent and
  heavier lines) beside amber on graphite, everywhere including Settings and the dialogs (Settings >
  Theme).
- **The shutter no longer shows a stop square while taking a photo** (`#534`): a ring runs round it
  instead. The stop square is only for things a press ends, such as a take or a held burst.
- **Recording direction lock** (`#536`): Settings > Recording direction keeps clips and photos upright
  or sideways (either way) however you hold the phone. The controls still turn to face you, and an
  arrow at the picture's edge shows which way is up in the clip.
- Two small fixes for VP9 sound when the encoder is slow: its notes are limited to one a second
  (`#524`), and the end of a take gives up after 2 seconds if the encoder takes nothing more (`#525`).

## 1.3.5 (2026-12-25)

The last small fixes from the check of 1.3.4, all for a VP9 take's sound when its encoder is slow:

- **A long silence no longer jams the sound** (`#521`). While a stretch of silence is put in, or when
  the encoder turns sound away, Reelmark now takes what the encoder has finished first, so it has
  room again. Before, a long silence could fill the encoder up, the sound after it went in as silence
  too, and at the stop the end could be cut.
- **When the encoder falls behind, it is logged** (`#522`): where the sound started to go in as
  silence, where the encoder caught up and how long that lasted (or that it was still behind at the
  end). The phone test reports it as `webm-silence`.
- **A stuck stop gives up after 3 seconds without progress** (`#523`), instead of waiting up to 30
  seconds for sound work that wasn't moving.

## 1.3.4 (2026-12-25)

Fixes from the check of 1.3.3:

- **A VP9 take's sound stays in step even when its encoder lags** (`#517`, which finishes `#513`).
  Every moment of sound the microphone gave goes in, in its place: when the encoder turns some of it
  away, or the reader had to drop some, silence takes its place before the sound that follows, so
  nothing after it comes early. (Corrected in 1.3.5: in 1.3.4 a long silence could fill the encoder
  up, so the sound after it, or the take's end, could still be lost, and nothing said so.)
- **Stopping waits for the sound still to go in** (`#518`): the stop now waits as long as the sound
  left needs, up to 30 seconds, instead of a fixed 3 seconds that could cut off its end. (Corrected in
  1.3.5: in 1.3.4 a stuck sound thread was waited on for the full 30 seconds.)
- **The shutter stops showing a burst** when the camera closes between a held burst's pictures (`#519`).
- **A photo keeps its format and drive from the press too** (`#520`), not only its zoom and shape,
  and a picture that doesn't come from a press no longer takes the last press's settings.

## 1.3.3 (2026-12-25)

Fixes from the check of 1.3.2:

- **A VP9 take's level meter no longer freezes** when the sound's encoder falls behind (`#513`, which
  finishes `#510`). The microphone is read on time whatever the encoder does: if it falls more than a
  second behind, the oldest sound waiting is dropped and its time kept as silence, so the sound after
  it stays in step with the picture. At the stop, the reader is stopped first and only then is
  everything it read put in, so nothing is left out after the end. (Corrected in 1.3.4: in 1.3.3 the
  silence, or a block the encoder turned away, could still be lost while it lagged, so the sound after
  it came early, and the stop waited at most 3 seconds for the rest.)
- **A held burst ends if a picture fails or the camera closes** (`#514`); the next press is an
  ordinary picture with its own name and format, not the burst's. (Corrected in 1.3.4: in 1.3.3 the
  shutter could go on showing the burst if the camera closed between its pictures.)
- **A photo keeps the zoom and shape it had when you pressed the shutter** (`#515`), even if you
  change them while a slow save (an HDR picture) is still running. (Corrected in 1.3.4: in 1.3.3 its
  format and drive were still read when the picture came.)
- **A swipe on a zoomed picture is no longer taken for a tap** (`#516`): a tap is told from a swipe on
  the screen, as when unzoomed, and only where the tap ended is moved onto the whole frame for the
  focus.

## 1.3.2 (2026-12-25)

Fixes from the check of 1.3.0 and 1.3.1:

- **One zoom everywhere** (`#505`, `#506`, `#507`, `#508`). A volume key set to zoom now drives the same
  zoom as a pinch and the zoom panel: the lens's own, else Reelmark's crop (it said "This lens can't
  zoom"). A zoomed HDR picture is cropped like the frames kept beside it. A tap focuses and meters
  where it lands on the zoomed picture, and face boxes sit on the zoomed faces, with Reelmark's crop
  and with a lens's own crop region. In slow motion, whose takes come straight from the camera
  uncropped, Reelmark's crop and a custom video frame are off, so the preview shows what is recorded.
  DNGs keep the sensor's whole frame whatever the zoom. (Corrected in 1.3.3: in 1.3.2 a swipe on a
  zoomed picture counted as a tap more easily, and a photo took the zoom and shape of the moment it
  was saved, not of the press.)
- **A held burst's last picture** is now in the burst's format and saved quietly like the others (`#509`).
  (Corrected in 1.3.3: in 1.3.2 a burst whose last picture failed left its name and format to the next press.)
- **The end of a VP9 take's sound** is no longer cut off when the encoder lagged: what was still
  waiting goes in before the end (`#510`). (Corrected in 1.3.3: in 1.3.2 a lagging encoder made the
  microphone's reader wait, so the meter froze, and a block read at the very stop could still be lost.)
- An unreadable custom ratio falls back to 16:9 for both the clip and its frame lines (`#511`).

## 1.3.1 (2026-12-25)

**Hold the shutter for a burst** (`#496`). In Photo, keep your finger on the shutter: after the first
picture a burst runs until you let go, as fast as the camera delivers pictures up to the rate you
choose, with the count shown large on the picture and in the shutter. Settings > Photo chooses what
holding does (a burst, a focus and exposure lock, or nothing more), the burst's rate and length, and
its format (as the photo format, JPEG or HEIF). A burst is one tile in Media ("Burst of 12, JPEG"),
the Burst drive's pictures too. With RAW, the DNGs are kept and the burst slows down rather than
running out of memory.

**Custom aspect ratios** (`#494`). Settings > Recording > Video frame crops your clips to 2.39:1,
1.85:1, 4:3, 1:1 or any ratio you type (65:24, 2.76:1 ...), from 1:1 to 3:1; the preview takes that
shape and the frame lines can show it. In Photo, "Custom" among the shapes crops your pictures to
the ratio you type (4:5, 2:1 ...), standing up or lying down as you hold the phone (4:5 and 5:4 are
the same shape turned). Presets keep both.

**Quicker stills** (`#495`). The camera's preview is no longer stopped and restarted around every
picture, so it doesn't freeze when you press the shutter. The time from the press to the picture
is now measured and logged; the saving was, and stays, off the shutter's path.

## 1.3.0 (2026-12-25)

**Zoom works on every lens** (`#498`). On a phone whose lenses Reelmark lists one by one (the
physical lenses behind its main camera), zoom did nothing: the camera engine left those lenses
without zoom. Now such a lens zooms by its own crop where the camera allows it, and where it doesn't,
Reelmark zooms itself: it crops the picture in its own pipeline and when saving, up to 4x, for the
preview, takes (also while recording) and processed photos and stills; DNGs keep the sensor's whole
frame. Pinch the picture or use the zoom panel; the ratio shows while you pinch. (Corrected in 1.3.2:
in 1.3.0 the volume key didn't use Reelmark's crop and said the lens couldn't zoom, a fused HDR
picture wasn't zoomed, taps and face boxes ignored the zoom, and slow motion, which isn't cropped,
still let a pinch crop the preview.)

**The level meter keeps up during a take** (`#499`). A VP9 take's sound is now read on its own
thread in 10 ms blocks, so the meter follows the sound within a few tens of milliseconds (it was
read about 165 ms late). During an MP4 take the meter listens to the microphone itself alongside
the recorder where the phone allows it, instead of the recorder's own peak, which lagged about half
a second; where the phone doesn't allow it, the log says so. The whole chain, from the sound to
the meter on the screen, is measured and logged.

Also:

- With auto-rotate off, Media and Settings turn again the way Android does, and a clip or photo
  open in the viewer turns with the phone (`#503`).
- In the monitoring tools, a tap on a tool that is already on shows its settings; a second tap
  turns it off. Several tools on no longer hide each other's settings (`#497`).
- Held sideways, a message shown with a panel open uses the band beside the picture and reads in
  full (`#501`); in the strip layout it uses the empty room under the bottom strip, or fades the
  readouts under it (`#504`).
- The histogram is slimmer in the sideways column (`#500`).

## 1.2.2 (2026-12-24)

**One screen, however the screen is kept still** (`#488`, `#490`, `#491`). With the system's
auto-rotate off, or with Reelmark's rotate button keeping the screen upright or sideways, the camera
screen is now laid out for the way you hold the phone, as if the screen had turned with it: held
sideways with the screen upright you get the sideways screen (the readouts in a column, one control
column, a large picture), and held upright with the screen kept sideways you get the upright screen
with its readouts at full size. The clip follows how you hold the phone in every case, so a take is
never recorded with the scene on its side. The switch happens once, at the turn point, with no snap
part way through the turn.

- **Changed:** the rotate button no longer decides the clip's shape while the phone knows how it is
  held (0.5.1 let "landscape" by the button make a landscape clip with the phone upright, which
  recorded the scene on its side). It still decides while the phone lies flat.
- Android's own round "rotate" button no longer appears over the Photo tab: with auto-rotate off,
  Reelmark keeps the screen as the system does, and its own rotate button turns it (`#489`).

**The upright screen, cleared like the sideways one** (`#492`, `#493`). Held upright, nothing lies on
the picture any more in "Full screen" and "Between the bars": a top bar with the storage chip, the
timecode and the round buttons, the readouts in a row on their own backing, the tools and the record
row below the picture. In Photo the picture fills the room between them, with no empty band under the
shutter. "Filling the screen" keeps the picture full and puts the rows over it on a dark backing.

Also:

- An HLG take's proxy and stills keep their highlights: they roll off smoothly instead of clipping
  above reference white, and colours outside Rec.709 keep their luminance (`#475`).
- Reset all settings checks again for a picture being taken when you confirm it (`#476`).
- A WebM take's meter falls when its sound stops, and each take's meter starts from silence (`#477`).
- Messages held sideways stay in the strip above the picture (one line, cut short) and clear of an
  open panel in the left column (`#486`, `#487`).

## 1.2.1 (2026-12-24)

**The level's horizon line points the right way** (`#482`). Tilting the phone counter-clockwise now
turns the line clockwise on the screen, so it lies along the real horizon in the picture; in 1.2.0
it turned with the phone, against the bubble. Checked against a model of the turned phone worked
out from first principles, in every screen direction, mid-turn, with the screen kept upright, with
Flip and with the front lens mirrored. The bubble and the tilt bar now also stay right with Flip
and the mirror (`#483`).

**Sideways, panels stay off the picture** (`#481`). On a phone an open panel (frame rate, ISO and
the others) fits inside the left column; on a tablet it opens in the strip under the picture,
which keeps room for it. "Between the bars" keeps the left column on a phone.

Also:

- The left column fits a short window, such as split screen (`#484`).
- The frame-rate panel shows its size note ("16 MB/min") and "Lapse off" whole on a phone, and
  messages held sideways show in the left column or the top strip, not on the picture (`#485`).

## 1.2.0 (2026-12-24)

**The camera screen held sideways, redesigned** (`#479`). It is laid out like a monitor now:

- The picture is as large as it fits and centred in the room the controls leave. In "Full screen"
  and "Between the bars" nothing lies over the recorded frame but the guides (level, frame lines,
  focus assist).
- One control column at the right: the record button big and in the middle, under the right
  thumb, the tools above and below it, and the mode tabs as a slim strip of icons at the edge.
  During a take the pause button sits beside the record button.
- The timecode (smaller now), the readouts, the histogram, the meters and the storage (a small chip
  instead of a card) sit in a column at the left on a phone, the readouts as a grid, or in strips
  above and below the picture on a tablet, whichever leaves the bigger picture. The rotate and hide
  buttons are part of it.
- "Filling the screen" lets the picture take the whole area; the column or strips then lie over it
  on a dark translucent backing, so every word reads on any scene.
- A panel (frame rate, ISO and the others) opens over the left column on a phone, never over the
  picture.
- Both landscape directions, the left-handed layout and the screen kept upright (#413) work as
  before; the upright screen is unchanged.

**The level turns properly** (`#480`): its horizon line now stays on the real horizon through
every turn of the phone, with the screen following or kept by the rotate button, both ways round
and upside down, in every level style; it no longer jumps a quarter or points the wrong way while
the labels turn, and Flip or the front lens shown unmirrored no longer tilt it the wrong way.

Known limits: as for 1.1.0 below.

## 1.1.9 (2026-12-24)

Re-fixes of two 1.1.8 changes that a separate check found to hold only in part:

- **A long exposure cut short by the camera closing** (`#473`, completing `#469`): pressing Power or
  Home mid-exposure now saves the frames gathered so far as a shorter long exposure (or says that
  there were none) and turns the exposure lock the long exposure set back off.
- **The phone test's 1.1.x checks** (`#474`, completing `#465`) judge only their own step: an earlier
  slow take no longer fails the meter check, and the screen tour's turns no longer stand in for the
  hand-held turn.

Known limits: as for 1.1.0 below.

## 1.1.8 (2026-12-24)

Fixes from review cycle 19:

- **The photo shutter works again after the camera closes mid-capture** (`#469`): pressing Power or
  Home, or the screen going off, during a long exposure, burst or bracket no longer leaves the shutter
  dead until the app is restarted; Settings that reopen the camera wait until the picture is taken.
- **An HLG take's proxy and stills look right** (`#471`): they are turned into standard (Rec.709)
  colour instead of carrying HLG pixels marked as standard, which looked flat and pale.
- **The LUT in use can't be deleted during a take** (`#470`), so a take is never graded with two
  looks; delete it once the take has stopped.
- **The meter during a take** reads steadily: a VP9 take's meter no longer dips at polls that
  bring no new sound (`#472`), always averages (VU) when VU is chosen (`#463`), and uses one full
  scale (`#464`).
- **Less work behind Media and Settings** (`#468`): focus assist, false colour and the level pause
  there.
- On a very short or split screen held upright, an open panel stays clear of the tools (`#462`).
- The phone test covers 1.1.x: the viewer, a clap during an MP4 and a VP9 take, and the turned labels
  (`#465`); the desktop launcher no longer guesses among several emulators, and the docs say how to
  name the project's one (`#466`).

Known limits: as for 1.1.0 below.

## 1.1.7 (2026-12-24)

Re-fix of a 1.1.6 change that a separate check found not working:

- **'Upper half brighter' with Flip and an unmirrored front lens** (`#461`, completing `#454`): with
  Flip on, a tap near the top of the screen now brightens and one near the bottom darkens, as with
  Flip off (they were swapped); with the front lens shown unmirrored and the labels turned, the sides
  are right too.

Known limits: as for 1.1.0 below.

## 1.1.6 (2026-12-24)

Fixes from review cycle 18:

- **An open panel never covers the tools** on a short screen held upright with a 16:9 clip (`#448`):
  the room under the tools fits a panel whether one is open or not; with the phone turned and the
  screen locked, the storage card never shows through a panel (`#449`).
- **Peak shows every transient** (`#452`): the meter keeps the loudest sound since its last update,
  so a short clap no longer slips between two updates.
- **'Upper half brighter' means the half of the picture that is up** (`#454`), also with a clip whose
  shape differs from the screen's, with Flip and with the front lens shown unmirrored.
- **Less drawing behind Media and Settings** (`#445`): the camera stays ready behind them but no
  longer redraws the screen while you browse, so the return is just as quick and the battery lasts.
- In a very narrow window the screen lock and hide buttons take the storage card's place instead of
  disappearing (`#450`); a proxy that can't be made lets go of its sound reader (`#451`); the first-run
  screen asks again for photos after they were blocked, allowed and revoked (`#453`).
- The meter's peak marker and fall no longer depend on the phone's clock (`#456`); a VP9 take's level
  never loses a block (`#457`); after a pause, a camera that stamps its frames on a clock of its own
  keeps recording pictures (`#458`).
- Docs and tools: README no longer links a folder that isn't in the repository (`#459`); the desktop
  launcher takes the emulator from `$REELMARK_AVD`, else the first one listed, and the docs no longer
  carry the emulator's local name (`#460`).

Known limits: as for 1.1.0 below.

## 1.1.5 (2026-12-24)

Re-fixes of two 1.1.4 changes that a separate check found to hold only in part:

- **Deep-colour pictures open in the viewer** (`#446`, completing `#420`): a 16-bit PNG or a 10-bit
  HEIF / AVIF is decoded within a budget that allows for its 8 bytes a pixel, and its size is checked
  before it is drawn, so a large one is shown scaled instead of crashing the app.
- **Focus and metering with lens correction off** (`#447`, completing `#99`): the uncorrected frame is
  now really used, even when the phone's camera settings carry a crop region of their own; the log
  says which frame the regions are mapped in.

Known limits: as for 1.1.0 below.

## 1.1.4 (2026-12-24)

Fixes from review cycle 17:

- **Nothing moves when a panel opens upright** (`#432`): with a 16:9 clip the picture, the record
  button and the readouts stay put; an open panel lies over the storage card instead of pushing the
  screen up (it no longer jumps at the start of a take). On a tablet the gaps stay small and the
  controls sit centred (`#425`).
- **Labels turn only when the screen doesn't** (`#433`): with auto-rotate on, the labels no longer
  swing a quarter turn and back. With the screen locked, turned messages stay on the screen and the
  battery turns in its own corner (`#434`); the tool rail's 'A' badges turn too (`#429`), and the
  Slate, the first-run screen and the panel lock keep their icons level with their text (`#437`).
- **The level reads level sideways with the screen locked** (`#435`), and 'upper half brighter'
  means the half that is up for you (`#436`).
- **The meters**: the idle meter counts every sample it reads, so it rises at the right speed on
  phones that deliver sound in larger blocks (`#438`); during a VP9 take VU uses the real loudness of
  the sound (an MP4 take shows Peak, as Settings now says) (`#431`); the needle falls at the same speed
  in a take as before it (`#441`).
- **VP9 takes**: the picture after each resume starts clean on a key frame (`#440`); the first sound
  waits briefly for the microphone's clock instead of being squeezed (`#424`); a take whose file can't
  be finished cleanly is kept when it holds pictures (`#428`).
- **The viewer**: no more redraw loops piling up (`#419`); very large or HDR pictures open scaled
  instead of crashing (`#420`); it lets go of the player in the background and picks up the clip on
  return (`#421`); a clip opens promptly and never on another tab (`#439`); TalkBack hears about the
  JPEG / RAW controls (`#430`).
- **Deleting** a multi-part take keeps its track while any part remains (`#422`); the first-run
  screen recovers when only the photos permission is blocked (`#423`); sideways the round buttons
  hide on very narrow screens rather than covering the card or meters (`#426`).
- **Older items**: proxies are written with sound and picture interleaved (`#26`); with lens
  correction off, focus and metering regions use the uncorrected frame (`#99`); the camera screen no
  longer sends accessibility updates every second (`#275`).
- Tools and docs: sideways layout sheets turn the virtual phone (`#427`); BUILDING.md describes the
  desktop launcher as it is (`#443`); README points to the phone runs instead of counting them (`#444`).

Known limits: as for 1.1.0 below.

## 1.1.3 (2026-12-24)

Not published on its own: its release failed (`#455`). Its changes ship in 1.1.4, whose release notes include them.

Re-fixes of three 1.1.2 changes that a separate check found to hold only in part:

- **The viewer works with TalkBack** (`#415`): every control is read and can be used (close, Open in…,
  play, frame back and forward, sound, proxy, JPEG / RAW), the scrub bar moves with TalkBack's
  scroll gestures, and the grid behind is hidden while the viewer is open.
- **Each clip opens afresh** (`#416`): the next clip starts at its beginning with its own length and
  frame step, and a WebM (VP9) clip steps by its own frame, read from the file.
- **The level meter during a take** (`#417`) is read on its own thread every 40 ms, time-stamped, and
  moves with the same VU or Peak ballistics as before recording.
- **The rest of the camera screen turns with the phone** (`#418`): the storage card, the meters with
  their scale, the rotate button's caption, the resolution badge and the battery.

Known limits: as for 1.1.0 below.

## 1.1.2 (2026-12-24)

**Media plays and shows your takes itself** (`#408`). Tapping a tile opens Reelmark's own viewer,
offline, upright or sideways:

- a clip plays with sound, with a scrub bar, a frame back and forward, the timecode against the
  clip's length, sound on or off, and the take's slate data and colour note; a clip with a proxy
  can show the proxy; MP4 and WebM (VP9) both play;
- a photo shows its processed picture, with pinch and double-tap zoom; a RAW + JPEG shot switches
  between the JPEG and the RAW;
- "Open in…" hands the file to another app through Android's chooser.

From the phone (`#410`-`#414`):

- The level meter catches up after a stall instead of lagging behind (`#410`); the Peak scale is
  marked as the fast one.
- Upright, the timecode keeps clear of the round buttons (`#411`), and with a 16:9 clip the spare
  height is spread out instead of one empty band (`#412`).
- With the screen kept upright and the phone held sideways, the icons, readouts, tab labels and
  messages turn to face you (`#413`).
- Tablets: every screen checked at tablet sizes; Settings and the camera's panels stay a column
  instead of stretching across a wide screen (`#414`).

Fixes from the validation of 1.1.1 (`#397`-`#407`):

- A paused VP9 take no longer damages the picture after the resume (`#397`), its sound stays in
  place when the encoder is busy (`#398`) and when the microphone's clock arrives late (`#399`), a
  full storage keeps the take (`#400`), and a stop before the sound starts keeps the picture (`#401`).
- Track mode's lens file uses the turn of the press, not of the stop (`#402`).
- A RAW + JPEG burst or bracket stays one tile per shot (`#403`).
- A take's track stays when its clip couldn't be deleted (`#404`).
- An install updated from 1.1.0 is asked for the photos permission (`#405`).
- Focus assist and false colour can't show a stale mask after they are turned off (`#406`).
- Sideways between the bars, the round buttons never cover the storage card (`#407`).

Known limits: as for 1.1.0 below.

## 1.1.1 (2026-12-24)

Fixes from the validation of 1.1.0 (review cycle 17, `#375`-`#396`):

- **Focus assist and false colour line up in landscape** (`#382`). The marks were drawn turned and
  stretched when the screen was sideways; they now follow the picture as it shows, upright and both
  ways round. Their copy of the picture keeps the picture's own shape (`#383`), stops while the app
  is in the background (`#384`), never runs twice after a quick off and on (`#385`), and no longer
  makes a new frame-sized buffer for every copy (`#396`).
- **Track mode** (`#297`):
  - takes straight from the camera now record their poses (`#375`);
  - the lens file is right for 16:9 streams and for zoom, with fx equal to fy (`#376`);
  - the principal point and the distortion turn with the clip (`#378`);
  - the lens file adds the sensor orientation, the lens's facing and the clip's turn and mirror, and
    poses are numbered by the frames really recorded (`#381`);
  - a storage-full write ends the track without stopping the take (`#377`);
  - track files follow the take as saved and go with its last part (`#379`).
- **Every capture has its own name**, down to the millisecond (`#380`), so two photos taken in the
  same second can't merge into one tile.
- **VP9 takes** (`#299`):
  - a pause can't make the times go back, and the sound stays in step after it (`#388`);
  - stopping can't crash the app (`#389`);
  - a microphone that never starts costs the sound, not the take (`#390`);
  - the sound is timed by the microphone's own clock (`#391`);
  - a failed encoder set-up is cleaned up (`#392`);
  - a take stops, saved, before the storage is full (`#393`).
- **23.976 and 29.97**: after a stall the picture keeps within half a frame of real time (`#394`).
- **Between the bars** (`#300`) keeps everything off the picture in every orientation and clip shape,
  an open panel included; with a 16:9 clip upright, the preview layout now applies (`#387`).
- **Colour profiles** (`#301`): the RM Log styles record RM Log itself, Flat records no look, and with
  HLG the profile no longer says Log (`#386`).
- **Media** asks for photos as well as videos, so photos from before a reinstall are listed (`#395`).

Known limits: as for 1.1.0 below.

## 1.1.0 (2026-12-24)

New features (`#297`-`#302`):

- **Photos in Media, next to the clips** (`#302`). Every photo Reelmark took has a thumbnail and opens,
  shares and deletes like a clip. A RAW + JPEG pair (or a DNG with its picture) is one tile marked
  "RAW + JPEG", and its files are shared and deleted together. The sidebar filters the list: All,
  Clips, Photos or Good takes.
- **Focus assist that ignores noise** (`#298`). Reelmark's own focus peaking softens the picture a
  little, measures its sharpness and marks only edges well above the picture's own noise level, so a
  dim or noisy picture no longer sparkles. A new **Focus assist sensitivity** setting goes from
  "Only the sharpest edges" to "Finest detail". It runs on its own thread from a small copy of the
  preview, and false colour now reads its copy there too (`#65`), so the screen stays smooth.
- **Colour profiles** (`#301`): Standard, Flat, Log low, Log and Log strong in one Settings row. The log
  profiles are RM Log at three strengths (about 8, 10 and 12 stops), made in the camera's tone
  curve where the lens allows it. While recording log, the screen shows a view LUT (RM Log to
  Rec.709 unless you chose another look), so the picture looks normal while you monitor it.
  Picture styles and the LUT tool still work as before; the profile row shows what they add up to.
- **23.976, 29.97 and 59.94 fps** (`#299`): a new **Fractional frame rates** switch. The camera runs at
  24, 30 or 60 and Reelmark leaves out one frame in 1001, stamping the frames exactly
  1001/24000 s (and so on) apart, so the clip stays in step with its sound.
- **VP9 in WebM** (`#299`), where the phone has a VP9 encoder: written by Reelmark itself, with Opus
  sound. Settings greys it out with the reason where it can't be used: no encoder, or a take going
  straight from the camera. There is no proxy for a VP9 take.
- **Preview layouts and a retro style** (`#300`): the picture full screen with the controls over it
  (as before), between the bars (readouts above the picture, tools below it), or filling the screen
  with whatever lies outside the recorded frame dimmed. **Style: Retro** shows the same controls
  more compactly, in monospaced lettering.
- **Track mode for VFX** (`#297`): with each clip, a `<clip>_track.csv` holding the phone's orientation
  (rotation vector as a quaternion, plus the gyroscope) up to 200 times a second, each row tagged
  with its clip time and video frame, and a `<clip>_lens.json` holding the lens: focal length,
  sensor size, focal length and principal point in the clip's pixels, field of view, the camera's
  own calibration and its distortion where it gives them. Both files are saved in
  Documents/Reelmark and deleted with the clip. Track mode isn't used for slow motion or timelapse.

Also fixed: a cable pulled during phone-test's screen step now still prints the commands that give
the phone's rotation back (`#372`).

Known limits: as for 1.0.0 below. The proxy is still written video first, then sound (`#26`), and
the camera screen still sends accessibility updates about once a second (`#275`).

## 1.0.1 (2026-12-23)

Fixes from review cycle 16 (`#367`-`#370`):

- **RAW brackets at full size no longer risk running out of memory** (`#367`). The RAW frames copied
  out of the camera are held within what the free memory takes; a burst or bracket longer than
  that saves JPEG and says so. A copy that still can't be made is skipped and counted as failed,
  and the camera's frames are always given back.
- Straight from the camera (10-bit, HLG and slow motion where the GPU can't record them):
  - a press while the take is being prepared again says "press again" instead of failing (`#368`);
  - a take that couldn't be prepared is prepared again at the press, which says why it failed (`#370`);
  - the note that the clip follows how the phone is held, not Clip shape, now shows (`#369`).

Known limits: as for 1.0.0 below. The build's GitHub actions now run on current versions (`#366`).

## 1.0.0 (2026-12-23)

Reelmark is a cinema-style video and photo camera for Android 11 and newer, built on Open
Camera's camera engine (GPLv3) with its own interface, look and wording. It works offline: no
account, no network, no cloud.

**What it does**

- **Video and Photo modes**, each with its own settings: a running timecode, histogram and audio
  meters, and readouts for lens, frame rate, shutter, iris, ISO, white balance and tint that open
  a tick ruler; locks and AUTO keys; A / P / M exposure modes with two custom slots.
- **Every lens on its own**, including each physical lens of a multi-lens camera, with its 35 mm
  equivalent and its own limits.
- **LUTs and looks**: 18 built-in looks and picture styles generated by Reelmark, imported .cube
  files, applied on the GPU; **RM Log**, Reelmark's own log curve, in the camera's tone curve
  where the lens takes one; the look in the clip, on screen only, or in the proxy only.
- **Formats, only what the phone can write**: H.264, HEVC, AV1, and HEVC 10-bit and HLG where the
  phone allows (through the GPU, or straight from the camera where the GPU can't); stills in
  JPEG, HEIC, AVIF, PNG, WebP, JPEG XL and **RAW / DNG** (Reelmark's own writer, with the camera's
  levels, colour matrices and lens shading). The rest is greyed out with the reason.
- **Slow motion** at the lens's high-speed rates and **timelapse**, where the phone allows.
- **Photo**: single, burst, bracketing, HDR (exposures fused), interval, long exposure, a
  self-timer, five picture shapes.
- **Monitoring and comforts**: false colour, zebra, focus peaking, guides, grids, a level,
  pause and resume, a rotate button, hiding the controls, volume keys, tap and long-press actions.
- **Presets** for both modes, shipped and your own; a slate with notes on every clip; a Media tab.
- **TalkBack** reaches every control of the camera, Media, the slate and Settings.

**Changes since 0.5.3** (review cycle 15, `#354`-`#365`):

- A RAW frame is copied out of the camera as soon as it arrives, so leaving the app or a camera
  reopen no longer loses DNGs still to be written; a press waits while the RAW frames still to be
  written would overfill the RAW budget.
- An HDR or long exposure whose format can't be written is saved as JPEG instead of being lost.
- DNG lens-shading maps are given in the active area's coordinates.
- Straight from the camera: a press waits until the take's surface is in the camera's session;
  the picture box follows the take before the press too; a DNG still is still allowed.
- A HEIC/AVIF format greyed out for slowness is tried again every fifth time; lens taps are held
  only during a capture, not while earlier pictures are being saved; sideways the tabs keep out of
  a side inset.
- phone-test: SKIP only when the lens doesn't list what was asked (else FAIL); when the phone
  can't be reached at the end, it prints the commands that put its rotation and your settings back.
- Releases from 1.0.0 on are full releases, with these notes.

**Known limits**

- Feature requests not built yet: track mode for VFX (`#297`), noise-robust focus peaking with a
  sensitivity (`#298`), 23.976 / 29.97 fps and VP9 in WebM (`#299`), preview layouts and styles
  (`#300`), more tone-curve colour profiles (`#301`). Photos are not listed in Media yet (`#302`; they are
  in the phone's gallery). Also open: the proxy's sound isn't interleaved (`#26`), lens correction
  off may shift focus and metering regions (`#99`), lens correction's effect still to be seen on a
  phone (`#25`), the camera screen's accessibility events are too frequent for uiautomator (`#275`),
  device details in the published 0.4.0 history (`#303`, the person's decision), and the build's
  GitHub actions still to be moved off Node 20 (`#366`). See the issue list (ISSUES(N).md, linked from the README).
- Checked on the emulator, not yet on a real phone: HEVC 10-bit and HLG straight from the camera
  with the camera's 10-bit output, slow motion at 120/240 fps, the timelapse, HDR and HEIC speed
  on a phone, the 4K clip's BT.709 tags, RAW brackets and bursts at full size and the DNG's lens
  shading in a RAW editor, the direct route after a turn, the left-handed layout under a side
  inset, and TalkBack used by hand. Each is named on its row in the issue list, with the test that
  will show it.
- `reelmark-<version>-debug-with-test-hooks.apk` is for testing with `tools/phone-test.sh` only.

## 0.5.3 (2026-12-23)

Fix round after review cycle 14 (`#329`-`#353`): RAW bursts and brackets, RAW on lenses without RAW,
Photo after direct takes, the direct route's surfaces, orientation and stills, DNG lens-shading
maps, Settings' Photo formats, the pause button clear of panels, HEIC speed figures, phone-test
fixes.

## 0.5.2 (2026-12-23)

Fixes from real-phone run 3 (`#318`-`#328`): true 10-bit and HLG on the direct route, slow motion kept
at high-speed rates, timelapse one frame per interval, faster HDR fusion, fast HEIC/AVIF or greyed
out, start-up traced and trimmed, BT.709 tags on 8-bit clips, phone-test PASS/FAIL checks.

## 0.5.1 (2026-12-23)

The person's feedback and real-phone run 2 (`#304`-`#317`): locks don't survive a restart, sideways
clips use the full width, pause and resume, a rotate button, hiding the controls (auto-hide while
recording), Video / Photo / Camera settings panels, a level toggle, a double tap back to
autofocus, the screen tour's screenshots in phone-test.

## 0.5.0 (2026-12-23)

The Photo mode (full-size JPEG / RAW / RAW + JPEG, burst, bracketing, HDR fusion, timer, interval,
long exposure, shapes, photo presets); 10-bit and HLG takes straight from the camera; timelapse;
slow motion; A / P / M / C1 / C2, tap and hold actions, volume keys, the clip's size line, more
accents.

## 0.4.0 (2026-12-23)

The vertical view and full-frame clips with no upscaled crops; HEVC before H.264 as the fallback;
4K sizes; queued stills; frame rate, overlap, orientation lock and back-gesture fixes; tap and hold
focus with AE/AF lock; the level; screen customisation; 18 looks, picture styles and video presets.

## 0.3.1 (2026-12-23)

Fix round after review cycle 13 (`#250`-`#257`): TalkBack in Media, the slate and Settings; the lens
kept after Reset; the storage readout and guard count pending proxies.

## 0.3.0 (2026-12-23)

Fix round after review cycle 12 (`#240`-`#246`): the main lens by default, TalkBack reaches every
control, room kept for the proxy, the bars act on a real tap.

## 0.2.3 (2026-12-23)

Fix round after review cycle 11 (`#235`-`#239`): onboarding fits after a turn, Reset keeps the slate,
Media deletes a clip's proxy.

## 0.2.2 (2026-12-23)

Fix round after review cycle 10 (`#225`-`#231`): face boxes on the faces, the codec decided before any
prepare, a safe still copy-out on release.

## 0.2.1 (2026-12-23)

Fix round after review cycle 9 (`#213`-`#217`, `#222`), and two crashes found while testing (`#223`,
`#224`).

## 0.2.0 (2026-12-23)

The look in the proxy only (`#212`).

## 0.1.0 (2026-12-23)

The first release: a cinema-style video camera for Android on Open Camera's engine, with
Reelmark's own interface, LUTs and RM Log, the slate, Media and Settings.
