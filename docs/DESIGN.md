# How Reelmark is put together

## Layers

```
CineActivity  ── the one activity: lays out the camera screen for portrait or landscape,
   │              runs the timecode / histogram / storage ticker, records, handles keys
   ├─ ControlPanel   the picker area: chips + RulerView + LOCK / AUTO, one mode per readout/tool
   ├─ SettingsScreen, MediaScreen, SlateScreen, OnboardingScreen   tabs and overlays
   ├─ ui/Hud, ui/RulerView, ui/Icons, ui/OverlayDrawer, ui/PreviewHost   canvas-drawn parts
   ├─ LensCatalog    every camera and physical lens, with its own limits
   ├─ AudioMeter     microphone levels while not recording
   ├─ Prefs          every saved choice and its default
   └─ CineAppInterface ──► Open Camera's Preview ──► CameraController2 (Camera2)
```

Open Camera's `Preview` owns the camera lifecycle (open on a background thread, preview session,
histogram / zebra / focus-peaking analysis). Recording is Reelmark's own (`rec/`, below); the
engine's MediaRecorder path is not used. Reelmark tells it what to do through
`CineAppInterface` (an `ApplicationInterface`), and changes values live through
`CameraController` calls (`setManualISO`, `setExposureTime`, `setWhiteBalance(Temperature)`,
`setFocusValue/Distance`, `setAperture`) so the camera is not reopened for every change.
Reopening is used only where the session must change: lens, frame rate, codec, resolution,
colour, stabilisation, audio source/channels, anti-flicker.

## Recording

```
camera ──► preview (TextureView, Open Camera)
   └─────► FramePipeline input (SurfaceTexture, always part of the session)
              │ per frame, on the GPU, for each active target:
              │ turn upright · crop to 16:9 (or 9:16) · mirror / flip as the preview shows
              ├─► main encoder surface (MediaRecorder, prepared in advance) ─► Movies/Reelmark
              └─► proxy encoder surface (half size, H.264, optional) ─► + clip's sound ─► Movies/Reelmark/Proxy
```

- `rec/FramePipeline`: an EGL context on its own thread with the camera's extra output as an
  external texture. Idle it only updates the texture; while recording it draws each frame into
  every active encoder surface with its own texture mapping (`FramePipeline.mapping`).
- `rec/ClipRecorder`: keeps the next clip prepared (MediaStore entry, MediaRecorder with surface
  input, encoder surface attached to the pipeline) from the moment the camera is set up and
  again right after each clip, so pressing record only calls `start()` on a ready recorder. At the
  end the clip gets its final name (date or reel/scene/take at the press) and the proxy is
  finished with the clip's sound (MediaExtractor + MediaMuxer).
- The screen keeps the recording state on the UI thread (idle, starting, recording, stopping):
  a press while starting stops the clip, presses while stopping are ignored, and the camera,
  lens, tabs and settings that would disturb a clip stay locked until it is finished. The
  recorder reports "stopped" before any proxy work, so the screen is free at once.
- Each clip's recorder stops itself below 4 GB and before the storage runs out, and stops on a
  recorder error; the person is told why and the clip is saved.
- Clip notes (slate details, good takes, the last clip) live in their own preferences file
  (`ClipNotes`), held in memory, so Media never re-reads them while drawing and resetting the
  settings never touches them.
- The engine (`CameraController2.extra_video_surface`) adds the pipeline's input to every normal
  session and to the repeating request, so starting a recording never rebuilds the session.
- The pipeline's camera stream uses the same shape as the preview stream (the camera crops the
  sensor per shape), remembered per lens, so the clip frames exactly what the preview shows.
- Orientation: the camera's own transform shows the picture upright in the phone's natural
  orientation (front cameras mirrored); the pipeline turns it by the display rotation, crops, and
  un-mirrors front clips when "Mirror the front camera" is off, matching the preview. Checked with
  `tools/rectest.py` upright and both landscape directions, back and front.

## Lenses and limits

`LensCatalog` lists `CameraManager` ids; a logical multi-camera is expanded into its physical
lenses (`getPhysicalCameraIds`) and each is opened through the engine's physical-camera support.
For each lens: focal length and its 35 mm equivalent (sensor active-area diagonal), apertures,
ISO range, exposure range, minimum focus distance. On the emulator the camera layer refuses ISO
outside 100-1600 and exposure outside 1 µs-0.3 s, whatever a lens claims, so the catalogue
intersects with those limits there (`LensCatalog.isEmulator`). The pickers further intersect with
what the open camera reports, and the longest shutter is one frame at the chosen frame rate.

## Layout

No XML layouts: `CineActivity.Root` measures and places every part in code for portrait or
landscape (sizes in dp, so 4K at 640 dpi and 1080p at 420 dpi get the same proportions).
Rotation is handled in place (`configChanges`), so the camera keeps running; a display listener
catches 180° turns, which send no configuration change.

Portrait: timecode · 16:9 picture · histogram / record / meters · seven readouts · six tools ·
picker area · storage card · tab bar. Landscape: the picture fills the height; readouts and
timecode over its top edge, histogram / storage / meters over its bottom edge, picker panel above
those, a tool column with record in the middle, and a tab rail.

## Speed

- Plain platform `Activity` and theme (no AppCompat, no AndroidX runtime); the window background is
  the app's colour, so the first frame is never white.
- The camera opens on Open Camera's background thread as soon as the preview surface exists.
- Every control is a single canvas-drawn View redrawn only when its data changes; the periodic
  ticker runs at 15 Hz idle (25 Hz recording) and touches only views whose text changed.
- The record button reacts on finger-down.

Measurements: [PERFORMANCE.md](PERFORMANCE.md).

## Look

Warm graphite surfaces, an amber accent for selection and auto badges, red only for recording,
condensed sans-serif type, line icons drawn on a 24-unit grid (`ui/Icons.kt`), and an amber
reel mark as the app icon. None of it is taken from the original app.
