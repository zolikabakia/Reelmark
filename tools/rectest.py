#!/usr/bin/env python3
"""Record a short test clip with Reelmark on the emulator and fetch a still from it.

Usage: python tools/rectest.py <name> [lens-index] [out-dir] [extra am arguments...]
  e.g. python tools/rectest.py vert 0 shots --ez vertical true --ez proxy true
Starts Reelmark with "--es record_test <name>_<time>" (a new name on the phone for every run, so
an old result is never read and nothing there needs deleting) and "--ei lens N" when a lens index
is given. It records for hold_ms (default 2500 ms; "--el hold_ms N" sets it, and the script waits
that much longer), then pulls the still and the summary as <name>.png and <name>.json into out-dir
(default shots/). The extras are listed in BUILDING.md. Turn the phone first with tools/emu.py
turn if needed.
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
    """adb shell that tolerates a non-zero exit (e.g. ls of a file not written yet)."""
    return emu.adb("shell", cmd, check=False)


def main():
    name = sys.argv[1]
    lens = sys.argv[2] if len(sys.argv) > 2 else None
    out = sys.argv[3] if len(sys.argv) > 3 else "shots"
    extra = " ".join(sys.argv[4:])
    os.makedirs(out, exist_ok=True)
    # old results go first here, and each run has its own name on the phone, so an old run can
    # never be read as new (#49) and nothing on the phone needs deleting
    for ext in ("json", "png"):
        local = os.path.join(out, f"{name}.{ext}")
        if os.path.exists(local):
            os.remove(local)
    run = f"{name}_{int(time.time())}"
    sh(f"am force-stop {PKG}")
    cmd = f"am start -n {PKG}/.CineActivity --es record_test {run}" + (f" --ei lens {lens}" if lens else "") + " " + extra
    sh(cmd)
    wait = 40
    for i, a in enumerate(sys.argv):
        if a == "hold_ms" and i + 1 < len(sys.argv):
            wait += int(sys.argv[i + 1]) // 1000   # a longer take needs a longer wait
    for _ in range(wait):
        time.sleep(1)
        if sh(f"ls {FILES}{run}.json 2>/dev/null").strip():
            break
    time.sleep(0.5)
    pulled = subprocess.run([emu.ADB, "-s", emu.SERIAL, "pull", f"{FILES}{run}.json", os.path.join(out, f"{name}.json")],
                            capture_output=True)
    subprocess.run([emu.ADB, "-s", emu.SERIAL, "pull", f"{FILES}{run}.png", os.path.join(out, f"{name}.png")],
                   capture_output=True)
    try:
        if pulled.returncode != 0:
            raise OSError("pull failed")
        with open(os.path.join(out, name + ".json"), encoding="utf-8") as f:
            print(json.dumps(json.load(f)))
    except (OSError, ValueError):
        print("no result")
        sys.exit(1)


if __name__ == "__main__":
    main()
