# Numbers that shape how Reelmark behaves

Each value says where it came from: an observation of the original on the emulator (screenshot
name in the workspace's `reference/original/`), the test phone's camera set-up (the person's
description), or "estimated" (chosen for Reelmark where the evidence doesn't say). The same values
are in `mechanics.json`.

## Lenses (test phone)

| Value | Reelmark | Source |
|---|---|---|
| Back lens, 35 mm equivalent | 14 mm | original shows 14 mm (p08-lens4); Reelmark computes 14 mm |
| Front ultra-wide / wide / tele, equivalent | 13 / 27 / 67 mm | original shows 14 / 27 / 67 mm (c-lens crops p05-p07); Reelmark computes from the sensor diagonal, 13 mm for the ultra-wide |
| Lens order in the picker | back, then front from widest to longest | estimated (original: front tele, wide, ultra-wide, then back) |
| ISO limits used on the emulator | 100-1600 (lens limits intersected) | the person: camera layer accepts 100-1600 |
| Shutter limits used on the emulator | 1 µs-0.3 s (lens limits intersected) | the person |
| Longest shutter | one frame (1/fps) | estimated (video cannot expose longer than a frame) |

## Rulers and presets

| Value | Reelmark | Source |
|---|---|---|
| Frame rates offered | those of 24, 25, 30, 48, 50, 60 the camera supports | original showed 24, 25, 30 (p09-fps); estimated list |
| Shutter speeds | 1/2 ... 1/16000 (standard cine values) | original ruler 1/30 ... 1/8000 (p10, p15); list estimated |
| Shutter angles | 360, 270, 180, 172.8, 144, 90, 45, 22.5, 11.25° | estimated |
| ISO ruler | third stops 25 ... 12800, labels on whole stops | original ruler in third stops (p12-iso) |
| ISO presets | 100, 200, 400, 800, 1600 (3200, 6400 if the lens allows) | original p12-iso |
| White balance ruler | 2000-10000 K in 50 K steps, labels every 500 K | original 100 K steps (p13-wb); finer step estimated |
| White balance presets | tungsten 3200, fluorescent 4000, daylight 5600, cloudy 6500, shade 7500 K | presets seen as icons (p13-wb); Kelvin values estimated |
| Tint ruler | -50 ... +50, labels every 10 | original p14-tint |
| Tint effect | +50 lowers green gain by 25 %, -50 raises it by 25 % | estimated |
| Exposure compensation | the camera's own range and step (±3 EV on the emulator's back camera) | original showed ±2.0 (p20-expcomp); Reelmark follows what the camera reports |
| Zoom presets | 0.5x, 1x, 2x, 3x, 5x, 10x where available | estimated (original showed 1x) |
| Focus ruler | 41 ticks from infinity to the lens's closest focus | estimated |

## Behaviour

| Value | Reelmark | Source |
|---|---|---|
| Manual shutter makes ISO manual too | yes | original p15-shutter-drag |
| AUTO in exposure tool restores shutter and ISO auto | yes | original p25-exp-auto |
| Iris on fixed-aperture lens | greyed, does nothing | original p11-iris |
| Frame rate and lens while recording | locked (greyed) | original p33-recording |
| Timecode format / idle value | HH:MM:SS:FF; shows the last clip's length | original p33, p34 |
| Take number after a clip | +1 | estimated |
| Dropped-frame warning | under 70 % of the frame rate for 2 s | estimated |
| Audio meter range | -48 ... 0 dBFS, reference mark at -18 or -20 | original scale -45 ... +3 (p04); reference values from its settings |
| Zebra levels | 75-100 %, default 95 % | estimated |
| Safe area | 80-95 %, default 90 % | estimated |
| Guide ratios | 2.39, 1.85, 4:3, 1:1, 9:16 | estimated |
| Guide opacity | 25 / 50 / 75 / 100 %, default 50 % | original offers 25-100 % (settings); default estimated |
| Ticker rate | 15 Hz idle, 25 Hz recording | estimated |

## Recording

| Value | Reelmark | Source |
|---|---|---|
| Press to first recorded frame | 138 ms median (from outside); 59-112 ms inside the app | measured, docs/PERFORMANCE.md |
| The original, same measurement | 328 ms median (292-432) | measured, docs/ORIGINAL-NOTES.md |
| Clip shape | 16:9; 9:16 with vertical video; always as the preview shows | the person's request |
| Proxy | half the clip's width, H.264, 1/8 of the bitrate (at least 1 Mb/s), the clip's sound | estimated |
| "Auto" sample rate | the camera profile's, but at least 44.1 kHz (48 kHz on the emulator) | estimated |
| Landscape pickers | vertical ruler along the picture's right edge, higher values up, presets beside it, lock / AUTO on top | original, checked 2026-12-22 |
| Slate second page | project, director, camera letter, operator | original, checked 2026-12-22 |
