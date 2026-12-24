# The test phone

An Android emulator, the project's 4K AVD (local name in $REELMARK_AVD; its folder is
`F:\Android\avd\<that name>.avd`), Android 15, screen 2160x3840 at 640 dpi, device `emulator-5554`. (`emulator-5562` is another program's service,
not a phone.)

Set `REELMARK_AVD` once to that AVD's name (`emulator -list-avds` lists the names), so the
commands here, the scripts and the desktop launcher all find it (1.1.8, #466):

- Windows: `setx REELMARK_AVD <name>`; terminals opened afterwards have it.
- Git Bash or Linux: `export REELMARK_AVD=<name>` in `~/.bashrc`.

Without it the launcher starts the only AVD installed, and with several it refuses and says how to
set it, rather than starting whichever sorts first (perhaps without the 4K screen and the extra
front lenses).

## Cameras

| Id | Facing | Lenses | Limits Reelmark uses |
|---|---|---|---|
| `10` | back | one, the emulator's 3D room scene, 1 mm, f/1.4-f/16 (14 mm equivalent) | ISO 100-1600, 50 µs-0.3 s (the lens claims ISO 25 and 0.5 s, which the camera layer refuses) |
| `1` | front | logical multi-camera: `6` ultra-wide 2.2 mm f/2.2, `4` wide 4.38 mm f/1.8, `5` tele 9 mm f/2.8 (13 / 27 / 67 mm equivalent) | `6`: ISO 100-1600, 1 µs-0.3 s; `4`: ISO 100-1200, 10 µs-0.2 s; `5`: ISO 100-800, 50 µs-0.1 s |

The front lens set-up is `/vendor/etc/config/emu_camera_front.json`, kept in a system overlay:
always start the emulator with `-writable-system`, or the extra lenses are gone.

## Starting it

ANDROID_HOME must point at `F:\Android\Sdk` in the same process (the user-wide value points at an
old SDK):

```
cmd /c "set ANDROID_HOME=F:\Android\Sdk&& start "" F:\Android\Sdk\emulator\emulator.exe -avd %REELMARK_AVD% -writable-system"
```

Add `-no-snapshot-load` for a cold boot. The window is sized so the phone's height reaches the
screen's edges; it keeps its size across restarts.

## Known trouble and what fixed it (2026-12-22)

- **The display stopped updating** (screenshots garbled, then black, even the emulator's own
  console screenshot). A restart was needed. `adb emu kill` saves a snapshot, and the next start
  restored the broken state; a cold boot (`-no-snapshot-load`) fixed it.
- **A restart refused to start** after the stuck instance had to be closed by force: two stale
  lock files (`hardware-qemu.ini.lock`, `multiinstance.lock` in the AVD folder) made the emulator
  wait on an "another instance" prompt. Removing them (the person did) let it boot (53 s).
- **No cameras after a cold boot** (`dumpsys media.camera`: "Can't find service"): the camera
  server stalled while reading the front multi-camera. Restarting the camera services fixed it:

  ```
  adb root
  adb shell "setprop ctl.restart vendor.camera-provider-2-7-google; setprop ctl.restart vendor.camera-provider-ranchu; sleep 2; setprop ctl.restart cameraserver"
  ```

  Android's own system restarted a few seconds later; after that both cameras were listed.

## Known trouble (2026-12-23, fix round after review cycle 7)

- **HLG10 on the front camera crashes the emulator.** The front camera (`1`) and its lenses `6`,
  `5` and `4` list the HLG10 dynamic range profile (`availableDynamicRangeProfilesMap` [2 2] in
  `dumpsys media.camera`); the back camera (`10`) doesn't. With Reelmark's codec on "HEVC HDR,
  HLG" and a front lens, Reelmark rightly asks for HLG10: the session configures ('dynamic range
  2') and the emulator then freezes or quits within seconds, at every start while those two
  settings stay saved. Keep HLG tests on the back lens (it has no HLG10, so nothing is asked
  for), and after one put the codec back (or the lens on the back camera) before the next start.
  If it already loops, start the emulator by hand, wait for the package manager, then fix
  `shared_prefs/reelmark.xml` with `run-as app.reelmark.camera sed -i ...` before starting the app.
  **Since the fix round after review cycle 8 (#205) Reelmark no longer does this**: it asks for
  HLG10 only when an HLG clip can really be recorded, and this emulator's GPU has no HLG surface
  tag, so a front lens with the HLG codec gets 'dynamic range 0' and the emulator stays up
  (checked 2026-12-23: a record test and two cold starts with that saved). An older build still
  crashes it.
- **Many quick camera opens still freeze it** (qemu at 0 % CPU), e.g. after about 25 cold starts
  in a row. Stop it and start again.
- **After a stuck instance (2026-12-23, fix round after review cycle 13):** when `adb emu kill`
  doesn't end a frozen emulator, stopping qemu by force was needed; the next normal start then
  crashed (exit 139) or stayed `offline` loading its snapshot. A cold boot
  (`-no-snapshot-load`) started it every time. A cold-booted emulator stays busy for many minutes
  (load about 2), so cold-start figures from it are noisy: compare builds side by side
  (`build/r14_ab.py`) rather than with an earlier round's numbers.
- **A hidden crash-report prompt**: after a forced stop the next start may wait on an invisible
  "send crash report?" window (the log ends with "Showing crashdialog to get consent"). Start it
  with `-crash-report-mode never` (with `-qt-hide-window`) to skip that.
- **Reelmark missing after a forced stop**: the package was sometimes unregistered (`run-as:
  unknown package`) while its data stayed; `adb install -r -g` brings it back with its settings.

## Turning the phone

`tools/emu.py rot N` forces the screen rotation only: the virtual phone stays upright, so its
camera scene looks sideways on a landscape screen (in any camera app). `tools/emu.py turn` turns
the virtual phone itself (emulator console `rotate`), which is what a person turning a real phone
does; use it to check that the picture stays upright.
