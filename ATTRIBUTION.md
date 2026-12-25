# Attribution

Reelmark is free software under the GNU General Public License version 3 (see `LICENSE`), because
it contains Open Camera, which is under that licence.

## Open Camera

Reelmark is a fork of **Open Camera** by Mark Harman and the Open Camera contributors
(https://opencamera.org.uk/, source: https://sourceforge.net/p/opencamera/code/, git
`https://git.code.sf.net/p/opencamera/code`, commit `9f586f341547e26444860fbbc3bd223ffd9b4796`,
2026-12-01). Licence: GNU GPL v3 (`LICENSE`, identical to Open Camera's `gpl-3.0.txt`).

Taken from Open Camera (package `net.sourceforge.opencamera`, kept under its original package
name and copyright):

| Files | Use in Reelmark | Changes |
|---|---|---|
| `cameracontroller/*` (CameraController, CameraController1, CameraController2, Camera2Settings, CameraControllerManager*, CameraControllerException, RawImage) | The Camera2 engine: opening cameras and physical lenses, manual ISO / shutter / white balance / focus, sessions | `CameraController2`: added `white_balance_tint` (green-gain tint on manual white balance), `extra_video_surface` / `last_session_had_extra` / `last_session_extra` (Reelmark's recording pipeline is part of every normal session and of the repeating request, with no JPEG reader beside it; the previous session's pipeline target is removed from the request before a new session; the session's actual pipeline surface is remembered so the app can tell its own from an older screen's) and `distortion_correction_mode`; with the pipeline attached the repeating request is a `TEMPLATE_RECORD` / `CAPTURE_INTENT_VIDEO_RECORD` request (rebuilt when the session is built if its template doesn't match whether the session feeds the pipeline), and its intent and surface are logged when the session is configured; a debug-only `test_no_extra` hook builds sessions without the pipeline; removed two debug-only log blocks that need Android 16 APIs; (2026-12-22, LUTs and capabilities) `custom_tonemap_curve` (Reelmark's RM Log as the tone curve), `extra_request_keys` (request keys the app sets, applied last: optical stabilisation, noise reduction, sharpening, aberration and tone-map modes, preview stabilisation, torch, exposure lock), `dynamic_range_profile` (HLG10 output for HDR clips) and `reapplyReelmarkSettings()` (applies those to the running camera); (2026-12-23, review cycle 5) the dynamic-range profile is set on the preview and pipeline outputs of the sessions Reelmark uses (those carrying its pipeline), not only the engine's own recording sessions, and `last_session_dynamic_range` publishes what the session was built with (#163); `reelmark_applied_keys` remembers every app key ever applied, and `reapplyReelmarkSettings()` puts the camera's own value (from a fresh template, then the engine's `setupBuilder`) back for a key the app no longer sets, and logs which (#165); the no-argument `setRepeatingRequest()` applies the app's keys before every build, and the three engine calls that built the request themselves (exposure time twice, focus distance) go through it, and a focus tap's repeating request carries them too (#166; the engine's photo-flash paths, which Reelmark doesn't use, are unchanged); the "session configured" log also gives the dynamic range and the number of app keys; (2026-12-23, review cycle 6) a session that should carry the app's dynamic range is built from OutputConfigurations also on a plain (non-multi-camera) lens, the only path that can set the profile (`reelmarkWantsDynamicRange()`), `last_session_dynamic_range` is set from what `createOutputConfigurationList` really applied, and a log line says which path built the session (#185); (2026-12-23, review cycle 7) `reapplyReelmarkSettings()` works from one local look at the camera and returns, logging it, when there is no camera or no capture session (onError() can clear the camera at any moment, so a tap in that window crashed the app with a NullPointerException, #201); (2026-12-23, 0.4.0) `reelmark_tap_meters`: a tap's area meters exposure only when the app's tap action says so, so 'Focus there' leaves the exposure area as it was (#270); (0.5.0) a RAW frame is handed over as a `RawImage` holding the image, its capture result and the camera's characteristics, with no `DngCreator` made on the camera thread (Reelmark writes the DNG itself; the constructor refused the emulator's metadata, #273); exposure bracketing takes up to 7 frames and an even count (4, 6 for HDR) as one more darker frame than lighter ones (#273); `extra_surface_live` / `setExtraSurfaceLive()` (the repeating request feeds the extra surface only while a direct take records), `extra_is_direct` (the extra surface is a direct take's encoder surface, which may then also be the recording output of a constrained high-speed session) and `rebuildSessionForReelmark()` (a new session with the extra surface as it is now, without reopening the camera) (#261, #162). (1.1.4) `getViewableRect()`: with lens distortion correction off, focus, metering and face regions are mapped against the pre-correction active array, the frame Camera2 uses for them then (#99). (1.1.5) `getViewableRect()` ignores a crop region the request template carries when correction is off (only the engine's own zoom crop, before Android 11, still counts), so the pre-correction frame is really used, and logs which frame it takes, once per change (`viewableRectSource()`, #447). (1.3.0, #498) a physical lens of a logical camera zooms by its own crop region, sent as a physical-camera key where the logical camera lists `SCALER_CROP_REGION` among the keys a physical lens takes (upstream leaves physical lenses without zoom), its range the lens's own maximum digital zoom (`reelmarkPhysicalZoomRefusal()`, `reelmarkCropFor()`; `reelmarkRequest()` makes the requests for the physical lens too), and the zoom put in the request is logged. (1.3.1, #495) the preview is stopped before a still only when the flash may fire (`reelmarkStopPreviewForStill()`; upstream stopped it for every still, for a flash bug it notes may have been device specific), so with the flash off it keeps running. (1.3.2, #507) `getViewableRect()` returns a physical lens's zoom crop region when one is set (`VIEWABLE_PHYSICAL_CROP`, `viewableRectSource()` with five arguments), so taps and faces are mapped through it. (1.4.0, #526) `reelmarkWhiteBalanceGains()`: the last capture result's white balance gains as four floats, for Reelmark's own kelvin and tint estimate (the engine's `convertRggbVectorToTemperature` reads a camera's gains, green near 1, as 15000 K). `RawImage`: keeps the image, capture result, characteristics, EXIF orientation and location, and makes Android's `DngCreator` only if `writeImage()` is called. `Camera2Settings`: uses `android.media.ExifInterface` instead of AndroidX; clears the manual sensitivity / exposure / frame-duration keys on the switch from manual to auto exposure (some camera layers kept applying them), and only then; sets the distortion-correction mode; uses `custom_tonemap_curve` when set and applies `extra_request_keys` last (`applyExtraKeys`, which also records each key in `reelmark_applied_keys`, #165); (1.3.0, #498) `reelmark_physical_id` / `reelmark_physical_crop`: a physical lens's zoom, set as a physical-camera key in `setCropRegion` |
| `preview/*` (Preview, ApplicationInterface, BasicApplicationInterface, CanvasView, VideoProfile, VideoQualityHandler, camerasurface/*) | Preview lifecycle, video profiles, histogram, zebra and focus-peaking analysis (recording itself is Reelmark's own, `rec/`) | `Preview`: permission checks without AndroidX `ContextCompat` (each marked "Reelmark"); `preview_bitmap_filter`, which lets the app turn the analysis copy into the signal it measures (RM Log or the LUT's look); (2026-12-23, review cycle 8) `isCameraBusy()`, true while a camera is being opened or closed in the background, when `openCamera()` ignores a request, so the app doesn't change its lens then either (#211); (2026-12-23, fix round after review cycle 9) `onDestroy()` also catches the `CancellationException` from waiting on the preview-bitmap task that `onPause()` has just cancelled (uncaught, it crashed a screen rebuild made while the task ran, #223); (2026-12-23, fix round after review cycle 10) `getCameraToPreviewMatrix()` is public, so the app's debug face hook maps a test face with the engine's own matrix, as `getFacesDetected()` maps real ones (#225); (2026-12-23, 0.4.0) `reelmark_touch_consumed`: when the app has handled a touch itself (its own tap and long-press actions, or touch on the picture turned off), `touchEvent()` does nothing more with it (#270); (1.3.3, #516) `reelmark_tap_point`: while the app's own digital zoom crops the picture, the app sets it at a tap's end to where the tap lies on the whole frame; `touchEvent()` takes it (and clears it) each touch, makes its swipe check on the screen's coordinates as unzoomed, and moves only a tap's point there before `handleSingleTouch()` sets the focus and metering area (1.3.2 moved every point of the touch, so at 4x a swipe four times as long still counted as a tap) |
| `HDRProcessor`, `HDRProcessorException`, `JavaImageFunctionsHDR`, `JavaImageFunctionsPreview`, `JavaImageProcessing`, `ToastBoxer`, `MyDebug` | Needed by the engine (histogram types, preview analysis functions) | `JavaImageProcessing` (2026-12-23, fix round after review cycle 9): `applyFunction` waits for its worker threads also when it is interrupted, before it gives up, so a cancelled preview-bitmap task can't have its bitmaps recycled under the workers (that killed the app with "Can't call getPixels() on a recycled bitmap", #224). The others: none |
| `TakePhoto` | Only its static flag is read by the engine | Cut down to the flag (Open Camera's widget activity is not part of Reelmark) |
| `res/layout/toast_textview.xml` | The engine's on-screen messages | None |
| `res/values/engine_strings.xml` | The strings and lists the engine refers to | Generated from Open Camera's `strings.xml` / `arrays.xml` by `tools/engine_res.py`; the flash-icon list points at Reelmark's own `ic_flash` |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/*` | Gradle wrapper (Gradle 8.13) | None |

Not taken: Open Camera's main activity and interface (MainActivity, MainUI, PopupView,
DrawPreview, settings screens), photo saving, HDR/panorama capture modes, remote control,
widgets, translations and artwork. Reelmark's interface is its own.

## Libraries

| Library | Author | Licence | Use |
|---|---|---|---|
| `androidx.annotation:annotation` 1.9.1 | The Android Open Source Project | Apache-2.0 | Compile-time annotations used by the Open Camera code (no runtime code) |
| Kotlin Gradle plugin `org.jetbrains.kotlin.android` 2.0.21 (build only) | JetBrains s.r.o. and Kotlin contributors | Apache-2.0 | Compiles Reelmark's own code, which is written in Kotlin (`src/main/kotlin`) |
| `org.jetbrains.kotlin:kotlin-stdlib` 2.0.21 | JetBrains s.r.o. and Kotlin contributors | Apache-2.0 | The Kotlin standard library, shipped in the app (R8 keeps only the parts Reelmark uses: about 52 KB of the release APK) |
| `org.jetbrains:annotations` 13.0 (comes with kotlin-stdlib) | JetBrains s.r.o. | Apache-2.0 | Nullability annotations (no runtime code) |
| **libjxl** 0.11.1 (vendored in `third_party/libjxl/`) | The JPEG XL Project Authors | BSD-3-Clause, with the project's patent grant (`third_party/libjxl/LICENSE`, `PATENTS`) | JPEG XL stills: encoder (and decoder, for the self-test's check), built with the NDK into `librmjxl.so`, called through JNI (`src/main/cpp/rmjxl.cc`) |
| Highway (libjxl's submodule, `third_party/libjxl/third_party/highway/`) | Google LLC and contributors | Apache-2.0 (`LICENSE` there) | SIMD for libjxl (baseline target only) |
| Brotli (libjxl's submodule, `.../third_party/brotli/`, common, encoder and decoder) | The Brotli Authors | MIT (`LICENSE` there) | libjxl's metadata compression |
| skcms (libjxl's submodule, `.../third_party/skcms/`) | Google Inc. | BSD-3-Clause (`LICENSE` there) | libjxl's colour management |
| JUnit 4.13.2 (tests only) | JUnit team | EPL-1.0 | Unit tests |
| `org.json:json` 20240303 (tests only) | Sean Leary and contributors | Public domain ("JSON-java" licence) | The real `org.json` classes for unit tests on the computer (Android's own copy is used on the phone) |

`librmsurface.so` (0.5.2, `src/main/cpp/rmsurface.cc`) is Reelmark's own code under the app's licence, built with
the NDK and linked only against Android's own `libandroid` and `libnativewindow`: it sets an encoder surface's
colour data space (BT.709 for 8-bit clips), which Android's Java API can't. No third-party code is in it.

libjxl and its parts were fetched once from `https://github.com/libjxl/libjxl` (tag v0.11.1, with
its highway, brotli and skcms submodules). `tools/vendor_libjxl.py` copied only the library sources,
headers and licences into `third_party/libjxl/`, so the build needs no network. The headers
libjxl's CMake would generate (`version.h` and the export headers) are written by that script.

The Kotlin plugin and its compiler are fetched by Gradle on the first build, like the Android
Gradle Plugin; after that, builds work with `--offline`. No other library came with the move to
Kotlin (no coroutines, no AndroidX runtime). For JPEG XL, libjxl above is the one added library
(the person asked for it); HEIF, AVIF, AV1, PNG, WebP and DNG use Android's own encoders and
writers. Reelmark's own work also includes its log curve (RM Log) and the built-in LUTs, which are
generated by its code (`docs/COLOUR.md`). No camera maker's or other company's LUT or log curve is
included.

The licence texts of everything in the APK travel with it (#172): the `copyLicences` task in
`build.gradle` copies `LICENSE` (GPLv3), libjxl's `LICENSE` and `PATENTS`, highway's `LICENSE`
(the Apache-2.0 text, which also covers kotlin-stdlib and its annotations), brotli's and skcms's
`LICENSE` into the APK's `assets/licences/`, and Settings > About > Open-source licences shows
them offline (`Licences.kt`). JUnit and org.json are used by the tests only and are not shipped.

## Reelmark's own work

Everything in `src/main/kotlin/app/reelmark/camera/` and `src/test/kotlin/`, the desktop launcher
(`launcher/`), the icon (`res/drawable/ic_launcher_fg.xml`, an amber reel mark), the theme and
colours, the line icons in `ui/Icons.kt`, the tools in
`tools/`, and the documentation. The original camera app that Reelmark's feature set and layout
logic follow was only looked at on screen; none of its text, icons, artwork, code or name is used.
