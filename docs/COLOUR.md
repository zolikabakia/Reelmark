# Colour: LUTs and RM Log

Reelmark can record with a look, or record log and show the look on screen only. Everything here
is Reelmark's own: the log curve, its gamut handling, the built-in looks and the code. No camera
maker's or other company's curve or LUT is copied, imitated or named.

## The three choices (per clip)

Set in the **LUT** tool on the camera screen (live) or in Settings > Colour.

| Choice | The clip | The proxy | The screen | Monitoring tools measure |
|---|---|---|---|---|
| No LUT | the camera's picture (as before) | the same | the camera's picture | the camera's picture |
| Look in clip ("Look recorded") | RM Log through the LUT | the same | the same | the look (Settings: or the log) |
| Log in clip ("Log recorded, look on screen") | RM Log | through the LUT with **Look in proxy** (on by default), else RM Log | RM Log through the LUT | the look or the log (Settings) |

**Look in proxy (#212).** As cinema cameras do, the full clip keeps RM Log for grading while the
small proxy copy carries the look, so editors and clients see it at once. It is a switch in
Settings > Colour ("Look in proxy") and a chip in the LUT tool ("Look in proxy", shown with "Log
in clip" when the proxy is on). It only matters with "Log in clip" and the proxy on: with "Look in
clip" the proxy has the look anyway, with No LUT there is no look, and HLG clips (and so their
proxies) take no look at all (#164). Tapping the Settings switch while it has no effect says why.
A take with a proxy that carries the look waits for the LUT while it loads, like a "Look in clip"
take (#160); but a LUT that can't be read and only the proxy wants never blocks the take: the
clip and its proxy record without the look, and a message says so (#214). These rules go by
whether the take really has a proxy, not by the Proxy setting: the recorder drops a proxy it
can't prepare, and if the proxy fails to start the notes are rewritten without it (#215);
while a take with the other proxy choice is still being prepared, they go by the setting,
which that take is built from (#230);
the proxy's colour program is among those the warm-up compiles (#189). On a 10-bit pipeline the
proxy is HEVC 10-bit (#199), so the look is baked in from the 10-bit LUT texture (#177); where no
encoder takes a 10-bit proxy, the take records without one and says so.

The choice, the LUT's name and how it was used are stored in each clip's notes at the press and
shown in Media on a line of their own ("Look: RM Rich", "RM Log (on screen: RM Log to
Rec.709)", "Clip: RM Log; proxy: look RM Rich"; the notes also keep `proxy_lut`). While
recording, the LUT panel is locked: every file of a take keeps its press-time colour.

**A take only starts with its look (#160).** LUTs are read and packed on a background thread and
uploaded to the GPU after; only the result for the LUT chosen *now* is used (a slow load of an
earlier choice is dropped, `LutState`). With "Look in clip" the record button refuses a press until
the GPU has the table ("The look is still loading: press again in a moment"), or names the file
that can't be read; so a clip never starts plain and turns graded mid-take. The notes name a LUT
only when it was really on the GPU at the press. The shaders' one-time warm-up runs when the
pipeline starts, never during a take. It compiles every program a target can draw with, with the
LUT and without it ('Log in clip' records the conversion alone), one program per GL task, and the
log names any program compiled after it (#189). A table is packed on the loader thread once the
pipeline is up, in the form the GPU takes (3D or tiled, 8 or 10 bits), so the GL thread only
uploads, also for a LUT that arrives during a take. A deleted LUT's table is forgotten, so a new
file of the same name is read afresh, never the old table (#186).

**HDR (HLG) clips have no look or log (#164).** With the HLG codec the LUT modes are greyed out,
with the reason, in the LUT tool and in Settings, and the clip is the camera's HLG picture. The
encoder's GL surface is tagged BT.2020 HLG (`EGL_EXT_gl_colorspace_bt2020_hlg`), so the encoder
takes the pixels for what they are; where the GPU can't tag it, HLG isn't offered. A graded or log
picture can't correctly be tagged HLG, so that pairing is not offered at all. The camera is asked
for HLG10 only on the sessions Reelmark really uses (those carrying its pipeline), and the HLG
source is chosen from what the session was built with (#163). None of this can be seen on the
emulator (its cameras offer no HLG10, and its GPU has no HLG surface tag): a real HLG phone is
needed, with ffprobe showing `arib-std-b67`/`bt2020` for "No LUT" clips.

## RM Log

For the camera's linear light *x* (0 = black, 1 = the brightest the sensor holds at the current
exposure, 0.18 = mid grey when exposed normally):

```
y = 0.95 + 0.08 · log2(x)          for x ≥ CUT
y = 0.06 + SLOPE · x               below (a straight toe from black)
CUT   = 2^((0.06 + 0.08/ln 2 − 0.95) / 0.08) ≈ 0.001217
SLOPE = 0.08 / (CUT · ln 2)        ≈ 94.83     (the log part's slope at CUT)
```

- 0.08 of the code range per stop: about 20 codes a stop in 8 bits, 82 in 10 bits.
- x = 1 → 0.95, mid grey → 0.752, CUT → 0.175; the log part covers 9.7 stops below clip.
- The toe meets the log part with the same value and slope, so curve and inverse are smooth.
- Codes below 0.06 and above 0.95 are left as footroom and headroom for grading.
- Gamut: RM Log changes only tone. Colours stay in the camera's own Rec.709 primaries; Reelmark
  doesn't widen or remap them.

`RmLog.kt` holds the formula; unit tests check its documented points, the smooth join and the
inverse (`ColourTest`).

### Colour profiles and RM Log's strengths (1.1.0, #301)

Settings > Colour profile sets the tone curve a clip is recorded with in one choice:

| Profile | Curve | Colour mode it sets | On screen |
|---|---|---|---|
| Standard | the camera's own (Rec.709-like) | none (a look in the clip stays) | as recorded |
| Flat | the camera's own flat curve | none (a look in the clip stays) | as recorded |
| Log low | RM Log, 0.10 per stop (about 8 stops above the toe) | log | the view LUT |
| Log | RM Log itself, 0.08 per stop (about 9.7 stops) | log | the view LUT |
| Log strong | RM Log, 0.065 per stop (about 12 stops) | log | the view LUT |

- The three strengths are the same curve with another step per stop: white (0.95) and black
  (0.06) stay where they are, and the cut and the toe's slope follow from the step as above, so
  the join stays smooth (`LogStrength` in `RmLog.kt`).
- They are made where RM Log is made (below): in the camera's tone curve where the lens takes one,
  otherwise on the GPU.
- **View LUT.** While log is recorded the screen shows the chosen look, or RM Log to Rec.709 when
  none is chosen, so log looks normal while monitoring. The looks are made for RM Log itself, so a
  clip in Log low or Log strong is first read as RM Log's own code (decode at its strength,
  encode as RM Log), on the GPU and in the analysis copy alike. A look recorded into the clip
  works the same way.
- **How they relate to the rest.** The profile isn't a separate setting: it is the colour mode,
  the camera curve (rec709 or flat) and the log strength together, and the row shows the profile
  those settings add up to. Picture styles stay looks with a curve preset, and the LUT tool still
  chooses the look. Choosing a picture style or a colour mode can change the profile shown, but
  nothing is set twice. The clip's notes name the strength ("RM Log strong (on screen: RM Log to
  Rec.709)").

### Where RM Log is made

1. **In the camera** where the lens takes a tone curve (`TONEMAP_MODE_CONTRAST_CURVE` with at
   least 32 points). Reelmark sends RM Log as the curve (64 points spaced evenly in code value, so
   the shadows get as many as the highlights). The camera's own processing then records RM Log at
   its full internal precision. This is the best path.
2. **On the GPU** otherwise. The camera's standard picture is taken as sRGB (IEC 61966-2-1),
   decoded to linear and encoded as RM Log. The camera's own tone curve isn't exactly sRGB, so this
   is close but not exact, and highlights the camera already compressed stay compressed.
3. **From HLG** (kept in the code, not offered now: HLG clips have no look or log, see above). HLG
   (ITU-R BT.2100) is decoded and scaled so reference white (75 % HLG) lands on RM Log's clip.

Settings > Camera info says which path a lens takes ("Tone curve: takes a curve of N points" or
"RM Log made on the GPU"). On a multi-lens phone the curve (like every mode, HLG, the locks and the
torch) must be listed by the logical camera the requests go to, and the mode lists by both it and
the lens (#168). The start never waits for the capability list (#181): until a background thread
has read it, the GPU path is used; the camera-ready step then settles the path before any take. The emulator's cameras take no curve, so only paths 2 and 3's maths
were checked there; path 1 needs a real phone.

## The built-in looks

Generated by Reelmark (`Looks.kt`), each from RM Log in to Rec.709 out:

1. RM Log is decoded to linear light x.
2. A tone curve with a soft shoulder: t(x) = (1 + K)·x^p / (x^p + K). t(0) = 0 and t(1) = 1, so
   clip stays white. p sets the contrast; K is solved so mid grey lands on the look's grey.
3. Saturation around Rec.709 luminance; then (0.4.0, for the graded looks) warmth (red up, blue
   down) and a tint added to the shadows and another to the highlights, weighted by luminance so
   that black stays black and white stays white (strongest a third and two thirds of the way up).
4. **Reelmark's gamut handling**: a colour outside 0..1 is moved along the line to the grey of the
   same luminance until it fits. Hue and lightness are kept, rather than each channel being
   clipped (which shifts hue).
5. The ITU-R BT.709 transfer function; then, for a faded look, lifted blacks (black at the lift).

| Look | Contrast p | Mid grey | Saturation | Grading (0.4.0) |
|---|---|---|---|---|
| RM Log to Rec.709 | 1.20 | 0.20 | 1.00 | |
| RM Soft | 1.05 | 0.21 | 0.90 | |
| RM Rich | 1.35 | 0.19 | 1.15 | |
| RM Mono | 1.25 | 0.20 | 0 | |
| RM Film | 1.15 | 0.19 | 0.92 | warmth 0.03, cool shadows, warm highlights, lift 0.03 |
| RM Cine Warm | 1.25 | 0.19 | 1.05 | warmth 0.07 |
| RM Cine Cool | 1.25 | 0.19 | 1.00 | warmth -0.07 |
| RM Bleach | 1.50 | 0.17 | 0.45 | (low saturation, high contrast) |
| RM Teal and Orange | 1.30 | 0.19 | 1.10 | teal shadows, orange highlights |
| RM Mono Contrast | 1.60 | 0.18 | 0 | |
| RM Mono Warm | 1.20 | 0.20 | 0 | warm shadows and highlights (a toned print) |
| RM Pastel | 0.95 | 0.23 | 0.75 | lift 0.06 |
| RM High Contrast | 1.55 | 0.19 | 1.20 | |
| RM Faded | 1.05 | 0.21 | 0.80 | lift 0.08 |
| RM Day for Night | 1.30 | 0.10 | 0.40 | warmth -0.12 (dark and blue) |
| RM Vivid | 1.30 | 0.20 | 1.35 | |
| RM Portrait | 1.10 | 0.21 | 0.90 | warmth 0.03, warm highlights |
| RM Landscape | 1.30 | 0.19 | 1.25 | cool shadows |

All are Reelmark's own numbers; nothing is taken from a camera maker or another company. The LUT
tool shows them four at a time, with ‹ and › to turn the page.

**Picture styles** (Settings > Picture style, 0.4.0) set the colour mode, the look and the
camera's curve together: Standard (no look), Neutral (RM Soft), Vivid, Portrait, Landscape,
Monochrome (looks recorded), Flat (the camera's own flat curve), RM Log, RM Log with RM Film on
screen, and HLG where the phone records it (no look, #164). Each part can still be changed on its
own afterwards.

**Shipped presets** (0.4.0): Cinema 24p log, Film look 24p, Vlog 30p and Sports 60p are added to
the presets once; they load like the person's own, can be deleted (Settings > Delete a preset) and
come back with Settings > Restore the shipped presets.

## Imported LUTs

Settings > Colour > Manage LUTs > Import picks a `.cube` file through Android's file picker. It is
checked, then copied into Reelmark's own storage (`files/luts/`); nothing is linked or sent
anywhere.
- Formats: 3D tables (LUT_3D_SIZE, 2 to 65 points; 17, 33 and 65 are the usual), 1D tables
  (LUT_1D_SIZE, turned into a 65-point 3D table), DOMAIN_MIN / DOMAIN_MAX and
  LUT_*_INPUT_RANGE.
- The reader (`CubeParser.kt`) never throws on a bad file. It refuses it with the reason: wrong
  row count, a row without three numbers, NaN or huge values, both sizes given, a size out of
  range, a line over 1 KB, or larger than 24 MB. It reads line by line, never the whole text at
  once, so a hostile file (one endless line) costs a few KB (#167). A UTF-8 byte-order mark and
  Windows or old Mac line ends are fine (#173).
- The import copies the file to a hidden temp file, checks it from there and renames it only when
  it reads; storage running out part-way leaves nothing behind (#175). Running out of memory while
  loading or importing a LUT is caught: the app goes on without it.
- Imported LUTs are applied to RM Log, like the built-in ones; a LUT made for another log curve
  will look wrong.
- Each LUT is shown on a test chart in RM Log (a nine-stop grey ramp and twelve hues), made one
  at a time on one background thread. Imported LUTs are deleted with a tap.

## On the GPU

`FramePipeline` draws each camera frame into each target (clip, proxy, the LUT preview, a still).
With the colour pipeline off, a target gets the plain shader, as before. With it on, the shader
(`ColourShader.kt`) converts to RM Log if needed, then applies the LUT:

- **3D texture** (OpenGL ES 3 with external images in ESSL 3: the emulator, most phones). The
  table is a 3D texture on texture unit 1: RGBA8 for 8-bit clips, RGB10_A2 (10 bits a channel)
  on the 10-bit pipeline (#177).
- **Tiled 2D texture** (any GPU). The blue slices are tiles in one 2D texture, ceil(√N) across.
- **Tetrahedral** (default): four table nodes per pixel, weighted by the order of the fractions,
  so greys stay grey. **Trilinear**: the hardware's filtering (3D), or two bilinear samples in
  neighbouring slices (tiled).
- The LUT preview is a TextureView between the engine's picture and its overlay. It is drawn by
  the pipeline with the display's rotation and turns with the screen.
- The analysis copy (histogram, zebra, focus peaking) and the false-colour grab pass through the
  same conversion and LUT on the CPU (`Lut.apply`, the same arithmetic), so the tools measure
  what Settings says.

Table nodes are 8-bit for 8-bit clips and 10-bit for 10-bit clips (OpenGL ES 3; every node
within half a 10-bit code, unit-tested); the interpolation between them is in floating point, so
gradients stay smooth. Whether a phone's GPU filters the 10-bit texture as precisely needs a real
10-bit phone to see. The self-test's `colour` step checks both texture paths (`--ez lut_tiled true` forces the
tiled one), both interpolations and the 17, 33 and 65-point sizes. An inverting table must invert
the picture, and an identity table must leave it within a level.
