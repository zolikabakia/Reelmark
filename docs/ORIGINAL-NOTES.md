# How the original app behaves (clean-room notes)

Notes from using the original video-camera app (version 1.0.1) on the project's 4K AVD (local
name in $REELMARK_AVD), on 2026-12-22. Only what was visible on screen was used: nothing inside the app was
opened or read. Everything here is described in our own words; Reelmark copies none of the
original's text, icons, artwork or name.

Screenshots of the original are kept as private reference evidence in the workspace's
`reference/original/` folder (full 2160x3840 resolution, `adb exec-out screencap`). They are not
part of Reelmark and are not shipped.

## First start

1. A system hint about full-screen mode appears once (the app hides the navigation bar).
2. A permission checklist: four rows (camera, microphone, photo/video library, location; the last
   marked optional), each with an empty square box. Tapping a row's box opens Android's own
   permission prompt for that permission; once granted the box becomes a tick and is no longer
   tappable. A wide button at the bottom continues to the camera.
3. Cold start of the original on the emulator: 0.64 s the very first time, 0.77-0.98 s on later
   cold starts, about 0.2 s warm.

## Camera screen, portrait

Top to bottom:

- A large timecode (hours:minutes:seconds:frames). Idle it shows the length of the last clip; it
  turns red while recording.
- The live picture in a 16:9 box across the full width.
- A row with an RGB histogram (with a small clipping bar) on the left, the round record button in
  the middle and a two-channel audio meter (dBFS scale, -45 to +3) on the right.
- A strip of seven readouts, each a small label over a large value: lens (35 mm-equivalent focal
  length), frame rate, shutter, iris, ISO, white balance (Kelvin), tint. Shutter, ISO and white
  balance carry a small "A" badge while automatic. Iris is greyed out on fixed-aperture lenses.
- A row of six tool icons: slate, zoom, stabilisation, exposure compensation (with "A"), focus
  (with "A"), and a monitoring-tools icon.
- An empty area where pickers open, a storage card (remaining record time, a fill bar, percent
  used, free space) lower down, and four tabs at the bottom: Camera, Media, Chat, Settings.

Tapping a readout highlights it and opens its picker under the tool row; tapping it again closes
it.

| Control | What it opens / does |
|---|---|
| Lens | A row of lens buttons: each physical lens of the front multi-camera separately (three, with the tele first) and the back camera as a "1x" button with its equivalent focal length. Values seen: ultra-wide 14 mm, wide 27 mm, tele 67 mm, back 14 mm. Switching is instant-ish and every readout updates. |
| Frame rate | A horizontal tick ruler with the rates the camera offers (24, 25, 30 on this phone). Greyed while recording. |
| Shutter | A ruler of shutter speeds as fractions (1/30 ... 1/8000 on the back camera), values outside the lens's range dimmed, and a lock key at the right. Dragging it makes shutter and ISO both manual (both "A" badges go). The lock pins the value and shows a padlock in the readout label. |
| Iris | Does nothing on fixed-aperture lenses (greyed). |
| ISO | Preset chips (100 ... 1600) above a fine ruler in third stops, plus a lock key. |
| White balance | Five preset icons (cloudy, shade, fluorescent, tungsten, daylight), a Kelvin ruler in 100 K steps (labelled every 500 K), a lock key and an AUTO key. |
| Tint | The same presets, a ruler from -50 to +50, lock and AUTO. |
| Zoom tool | A "1x" chip and a zoom ruler. |
| Stabilisation tool | An "Off" chip (the only choice on the emulator). |
| Exposure tool | A ruler from -2.0 to +2.0 EV and an AUTO key. The AUTO key is how shutter and ISO go back to automatic. The ruler is dimmed while exposure is manual. |
| Focus tool | A focus ruler and an AUTO key. |
| Monitoring tools | A second icon row: false colour, safe area, guides (frame lines), grid, focus assist, zebra. Each toggles; a further row of options appears for the chosen tool (for example a percentage). |
| Slate tool | A full card over the screen: which clip the slate is for (next clip), lens information, reel / scene / take numbers with arrow steppers, interior/exterior and day/night pairs, a key to mark the last clip as a good take, and page dots (a second page exists). A close cross at the top right. |
| Record | Starts at once; the button turns red, the timecode turns red, the frame-rate readout greys out, and the storage bar turns red. On the emulator a warning mark appeared on the button (frames were being dropped, which the "if frames drop" setting reports). |

The Android Back key on the camera screen (and from the slate) leaves the app.

## Camera screen, landscape (both directions)

The picture fills the screen height. Readouts are drawn over the top of the picture (lens, frame
rate, shutter, iris on the left; timecode in the middle; ISO, white balance, tint on the right; a
resolution badge at the far right). Histogram, storage card and audio meters sit along the bottom
edge of the picture. To the right is a column of tool icons (monitoring tools, focus, exposure,
then the record button in the middle, then stabilisation, zoom, slate) and, at the far right, the
tabs as a vertical rail. Both landscape directions use the same arrangement (controls on the
right). With the screen forced to landscape the camera picture appeared turned sideways (the
virtual phone itself had not turned).

### Pickers in landscape (checked 2026-12-22, phone physically turned)

The picker for a readout opens as a tall column along the right edge of the picture, beside the
control column: a vertical tick ruler with higher values at the top and the value in a bubble at
the middle, any presets stacked in a column next to it (ISO presets; white-balance presets as
icons), and the lock key at the top (white balance also has its AUTO key there). The zoom tool
shows a short marker with a single "1x" chip next to the record button.

### Slate, second page (checked 2026-12-22)

Swiping the slate card sideways shows a page of free-text production details: the production
title, the director, the camera letter (A by default) and the camera operator.

### How fast recording starts (measured 2026-12-22)

Measured from outside, the same way for both apps (`tools/startlag.py`): a finger-down and a
finger-up are injected on the record button, each followed by a system-log marker, and Android's
own MP4 writer logs when the first frame of the new clip arrives. With sound on (first
round) the writer timed the first *sound* sample: the original 432, 328 and 292 ms (median 328),
Reelmark 148, 138 and 132 ms. Measured again with sound off in both apps, so the first picture
frame is timed (2026-12-22, #109): the original 429, 588 and 258 ms (median 429 ms), Reelmark 65,
47, 70, 47 and 118 ms (median 65 ms).

## Media tab

A header with a sidebar toggle, the title of the current list, and four buttons (import, select,
sort, cloud). Empty, it says there are no clips. The sidebar shows the phone's name, an "all
clips" list with a count, and a cloud log-in. After recording, the clip appears in the list.

## Chat tab

Only a log-in to the maker's online service. Left out of Reelmark, together with every other
feature that needs a network or an account (cloud upload and sync, sign-in, upload status,
remote control over the internet): the person's decision, 2026-12-22. None of them appears in
Reelmark's interface.

## Settings tab

One long list in groups, each row either a switch or a value that opens a page of choices with a
back arrow:

- **Recording:** codec (HEVC or H.264), resolution (the emulator offers only 720p), colour space
  (Rec.709 only here), what to do when frames drop (warn or stop).
- **Camera:** vertical video, a record cue (none, beep, beep and flash), volume buttons as record
  trigger, white-balance lock while recording, shutter shown as speed or angle, anti-flicker
  (auto or off), lens correction, flip for upside-down adapters, orientation lock, front-camera
  mirroring.
- **Audio:** source (none or default), which built-in microphone, mono or stereo, sample rate
  (auto, 44.1 kHz, 48 kHz), meter type (VU or PPM, each with a -18 or -20 dBFS reference).
- **Monitor:** focus-assist style (peaking or coloured lines) and colour (white, black, red,
  green, blue), guide opacity (25-100 %) and colour, and switches to show the audio meters,
  histogram, storage, upload status and battery.
- **Media:** proxy recording, cloud upload options, location in clips, and a file-naming choice.
- **Presets**, **cloud log-in**, **reset**, and **about** (version, a web link).

## What these notes left open

Settled on 2026-12-22 (above): the landscape pickers, the slate's second page, and how fast
recording starts. Still open: how the original orients a clip recorded upright with vertical video
off. Reelmark records what its preview shows (an upright 16:9 crop), as the person asked.

## Offline features compared (2026-12-22)

Every offline feature in these notes is in Reelmark: permission checklist, timecode, histogram,
audio meters (VU and peak scales), the seven readouts and their pickers (with locks and AUTO
keys), lens picker, frame rate, shutter as speed or angle, iris, ISO presets, white-balance
presets, tint, zoom, stabilisation, exposure compensation, focus, all six monitoring tools with
focus-assist style and colour, slate (both pages, next or last clip, good take), record cue,
volume-key recording, white-balance hold while recording, anti-flicker, lens correction, flip for
adapters, orientation lock, front mirroring, vertical video, audio source / microphone / channels /
sample rate, proxy recording, location in clips, file naming, presets, reset, the Media library
(sidebar, import, select, sort, share, delete) and the storage and battery indicators.
