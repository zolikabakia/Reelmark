#!/usr/bin/env python3
"""Take a test picture with Reelmark's Photo mode on the emulator and fetch its summary.

Usage: python tools/phototest.py <name> [out-dir] [extra am arguments...]
  e.g. python tools/phototest.py raw shots --es photo_format raw
       python tools/phototest.py hdr shots --es photo_drive hdr --ei hdr_n 4
Starts Reelmark in the Photo mode with "--es photo_test <name>_<time>" (a new name for every run),
presses the shutter once a moment after the camera is ready, waits until every picture is saved,
and pulls the summary (drive, format, pictures saved, press-to-capture and press-to-picture times,
the picture size) as <name>.json into out-dir (default shots/). The Photo extras are listed in
BUILDING.md (photo_format, photo_drive, photo_aspect, photo_timer, burst_n, bracket_n, hdr_n,
hdr_keep, interval_s, interval_n, long_kind, long_s, hold_ms).
"""
import json
import os
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import emu  # noqa: E402

PKG = "app.reelmark.camera"
FILES = "/sdcard/Android/data/" + PKG + "/files/"


def sh(cmd):
    return emu.adb("shell", cmd, check=False)


def main():
    name = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else "shots"
    extra = " ".join(sys.argv[3:])
    os.makedirs(out, exist_ok=True)
    local = os.path.join(out, f"{name}.json")
    if os.path.exists(local):
        os.remove(local)
    run = f"{name}_{int(time.time())}"
    sh(f"am force-stop {PKG}")
    sh(f"am start -n {PKG}/.CineActivity --es photo_test {run} {extra}")
    for _ in range(90):
        time.sleep(1)
        if sh(f"ls {FILES}{run} 2>/dev/null").strip():
            break
    time.sleep(0.5)
    subprocess.run([emu.ADB, "-s", emu.SERIAL, "pull", f"{FILES}{run}", local], capture_output=True)
    try:
        with open(local, encoding="utf-8") as f:
            d = json.load(f)
        print(name, json.dumps(d))
    except (OSError, ValueError):
        print(name, "no result")


if __name__ == "__main__":
    main()
