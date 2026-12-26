# The camera screen's layout (1.4.0)

How Reelmark lays out its camera screen, after the person's verdict on the 1.3.5 phone test ("the UI layout
is the main issue"). The flow follows what makes modern camera apps easy: thin bars, the picture first,
few taps and nothing in the way. Reelmark keeps its own look, icons, wording and amber on graphite (or
another theme from Settings); no other app's look or layout is copied. The rules live in `LayoutRules`
and `ControlRules` and are unit-tested (`Release140Test`).

![Sideways](images/layout-sideways.png)

## Principles

1. **The picture first.** The picture's box depends only on the screen, the safe area and the frame's
   shape. Panels, popovers and the controls' turn never move or resize it.
2. **One even safe area.** The camera screen hides the phone's bars; a swipe from an edge brings them
   back for a moment. Reelmark shows the clock, battery and charging itself, in a slim pill that turns
   with the controls. One margin is kept on each side, clear of the display cutout and of the rounded
   corners: a box's corner sits 0.3 of the corner's radius in along both edges, so it stays inside the
   arc. The margins are then made even, the left the same as the right and the top the same as the
   bottom, in every orientation. Nothing is placed outside the safe area. (`LayoutRules.safeMargins`)
3. **Thin edges.** The controls sit in slim rails at the person's edges: the readouts and monitors in a
   column (or a strip on a tablet), the tools and the record button in a rail, the modes in a narrow
   strip. Where a rail fits beside the picture it sits there. Where it doesn't (Fill, or the controls
   turned by Reelmark), it lies over the picture's edge on a translucent backing, and its words get a
   shadow.
4. **Popovers beside their control.** A readout or tool opens a popover next to it: right of the
   readouts' column, left of the tools' rail, under the readouts upright, over the tools. Each popover
   is sized to what it holds (its ruler, as long as its steps need, its chips, AUTO and lock), kept
   inside the safe area and clear of the clock pill, and moves nothing else. It sits on a nearly opaque
   backing with an edge, so it shows over the black margin too. The readouts it belongs to stay in view.
   Its form (a column or a strip) is decided before the layout. Sideways (1.4.3), where the popover would
   cover the picture but fits in a free band beside it (left, right, above or below, between the strips),
   it opens there, nearest its control. Where no band holds it (a 16:9 or 2.39 frame on a phone leaves
   bands about 21 px wide), it opens over the left readout column instead (1.4.4), made narrower to fit
   the column where it must be, and centred on its control down the column. This was the slimmest of
   the choices: the picture keeps its size and place, and the record button and tools stay clear,
   which they would not over the control column. Over the column a popover is opaque, so the
   readouts don't show through, and it stops 6 dp above the rotate and hide buttons at the column's
   foot (1.4.5). With the controls turned by Reelmark, the bands and the column room are worked out
   against the picture where it really is (the screen's own box, seen in the person's frame; 1.4.5).
   Where the picture reaches under the column itself (turned some ways round, or left-handed), the room
   runs to the column's own edge, so a popover covers only what the column already covers (1.4.6).
   Only where even the column is too narrow (under 110 dp) does a popover lie over the picture. (`LayoutRules.popover`, `popoverSize`, `clearOf`,
   `popoverColumn`, `freeBands`, `popoverInBand`, `popoverOverColumn`)
5. **Only the controls turn.** With the system's auto-rotate off (or the screen kept still), Reelmark
   turns its controls to face the person. The picture keeps the box the screen's own layout gives a
   picture of its shape on the screen, so it neither shrinks nor moves through the turn. The clip's
   shape and the controls' turn change in one step. (`LayoutRules.screenPicture`)
6. **Live values.** On A, every readout shows what the camera is using now, five times a second:
   shutter, ISO and the auto white balance as kelvin and tint, read from each frame's white balance
   gains and the lens's colour matrices, smoothed so it doesn't flicker. (`WbEstimate`)
7. **Calm and even.** Margins match on opposite sides, the gaps between rows are equal, and the room left
   over goes to what uses it (the histogram grows with the column, up to 110 dp) rather than into one empty band.
8. **Readable over any picture.** The level line has a dark outline and a colour and strength chosen in
   Settings. The recording direction lock shows as an arrow at the picture's edge, pointing to the
   clip's up, with its words on a dark pill. The high-contrast theme is pure black and white with one
   bright accent and heavier strokes, and passes WCAG AA (its text AAA).

| Upright | Controls turned by Reelmark | A popover sideways |
|---|---|---|
| ![Upright](images/layout-upright.png) | ![Turned](images/layout-turned.png) | ![Popover](images/layout-popover.png) |

## Where things go

- **Sideways:** the timecode, the readouts' grid, the histogram, the meters and the storage chip in the
  left column, with the rotate and hide buttons at its foot. The tools and the record button are in the
  right rail, with the modes at the far edge. The clock and battery pill sits at the top of the mode
  strip, clear of the picture (1.4.3). The picture is centred between the left column's backing and the
  control column. In Photo the mode buttons sit as a tight group of 58 dp each around the shutter (1.4.4),
  two level with it, and the histogram fills the left column. The strip has one even backing down its
  whole length (1.4.4). (`LayoutRules.sidewaysStrip`)
- **Tools** (1.4.3): the torch has its own button beside focus in Video and Photo, upright and sideways.
  The focus button says AF or MF.
- **The zoom** (1.4.3): while it changes, its value shows above the middle of the picture on a dark pill,
  turned to face the person. Since 1.4.4 it is a HUD view at the screen's own scale, at least 40 dp tall.
  (`LayoutRules.zoomPillSize`, `zoomPillCentre`)
- **The readouts upright** (1.4.3): on a narrow screen the captions get smaller (to 55 %), SHUTTER
  becomes SHTR, and every auto mark turns into a dot, so nothing overlaps or is cut. The whole row shares
  one caption size (1.4.4).
- **The top bar upright** (1.4.4): under 300 dp wide the round buttons are 30 dp and the storage chip
  short ('3h44', its icon only where it fits), so the timecode keeps its room. The clock pill and the
  resolution badge are sized in dp, and the pill is fitted to the picture's width.
  (`ControlRules.topRow`, `chipFit`) The same top-bar rule applies with a landscape clip held upright
  (1.4.5). There, on a short screen, the panel's room under the tools gives way first, then the storage
  card (a short chip at the top bar's left instead), so the picture keeps its height (`ControlRules.uprightRows`).
- **A short sideways column** (1.4.5): a histogram that would be under 18 dp is left out, and the sound
  meter keeps its bars, dropping the channel labels and the dB scale where they don't fit
  (`ControlRules.landscapeInfoRows`, `meterAcross`). On a phone the meters' row is 44 dp (1.4.6), so the
  strip keeps both its labels and the -48..0 scale (from 36 dp, in a 14 dp band).
- **Upright:** the storage chip, the clock and battery, the timecode and the round buttons in the top
  bar, with the readouts under it. Then the picture, then the tools, the histogram, the record button
  and the meters, and the modes at the foot.
- **The shutter:** a white disc in Photo. While a still is taken or saved, a ring runs around the
  dimmed disc, however long its shutter speed. The stop square is only for what a press ends: a take,
  a held burst, interval pictures or the Long exposure drive's stack.
- **The clock and battery** (1.4.1): a pill at the top centre of the picture (upright; sideways see above), as
  wide as its words; where one line doesn't fit, the battery goes under the clock, and where even that
  doesn't fit, the words get smaller (to 70 %) before anything is cut (1.4.2).

## Checking it

`build/r42_look2.py` (every pose, system-turned and turned by Reelmark, in Video and Photo, at any screen
size), `build/r42_panels.py` (every popover upright and sideways) and `build/r42_look3.py` (themes, the
level line, the lock's mark, the busy shutter and rounded corners via the debug extra `test_corner_px`)
take full-resolution screenshots for checking clipping, uneven margins and overlap.
