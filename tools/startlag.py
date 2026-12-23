#!/usr/bin/env python3
"""Measure from outside how long any camera app takes from a tap on its record button to the
first video frame reaching the clip file. Works the same for every app, so apps can be compared.

Usage: python tools/startlag.py <name> <tap-x> <tap-y> [runs]
  tap coordinates in device pixels; the app must be open on its camera screen.

How: the tap is injected as a finger-down and a finger-up (input motionevent), each followed by a
log marker; the Android media framework logs when the first
sample of the new clip reaches the MP4 writer ("Earliest track starting time"). The script
reports finger-down -> first sample and finger-up -> first sample. A second tap stops recording.

Turn sound OFF in the app first (#109): "Earliest track starting time" is whichever track starts
first, and with sound on that is usually the sound, not the picture. The script warns when the
clip had a sound track. For Reelmark it also prints the app's own "first recorded frame" figure
(press to first picture frame, timed inside the app) beside each run; with sound off the outside
figure is at least that.
"""
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import emu  # noqa: E402

def sh(cmd):
    return emu.adb("shell", cmd, check=False)


def tap_script(x, y, tag):
    # Each "input motionevent" spends its start-up time before sending the event, so a log line
    # written straight after it marks the moment the finger went down / up (within a few ms).
    # (Raw sendevent taps on /dev/input/event2 did not reach apps on this emulator.)
    return (f"input motionevent DOWN {x} {y}; log -t RMLAG {tag}-down; "
            f"input motionevent UP {x} {y}; log -t RMLAG {tag}-up")


TS = re.compile(r"^\d\d-\d\d (\d\d):(\d\d):(\d\d)\.(\d{3})")


def ms(line):
    m = TS.match(line)
    h, mi, s, f = map(int, m.groups())
    return ((h * 60 + mi) * 60 + s) * 1000 + f


def run_once(x, y):
    sh("logcat -c")
    sh(tap_script(x, y, "start"))
    time.sleep(3)
    sh(tap_script(x, y, "stop"))
    time.sleep(2)
    return parse_full(emu.adb("logcat", "-d", "-v", "time", check=False).splitlines())


INAPP = re.compile(r"first recorded frame (\d+) ms after press")


def parse(log):
    """(finger-down -> first sample, finger-up -> first sample or None if the up marker is
    missing), or None when the down marker or the first sample is missing (#105)."""
    r = parse_full(log)
    return None if r is None else (r["down"], r["up"])


def parse_full(log):
    """parse() plus whether the clip had sound (then the first sample is probably sound, #109) and
    Reelmark's own press-to-first-frame figure (None for other apps)."""
    t_down = t_up = t_first = None
    sound = False
    inapp = None
    for line in log:
        if "RMLAG" in line and "start-down" in line and t_down is None:
            t_down = ms(line)
        elif "RMLAG" in line and "start-up" in line and t_up is None:
            t_up = ms(line)
        elif "Earliest track starting time" in line and t_down is not None and t_first is None:
            # after finger-down, not finger-up: Reelmark starts on finger-down, so its first frame
            # can come before the up marker is logged (#72)
            t_first = ms(line)
        elif t_down is not None and "MPEG4Writer" in line and ("- Audio" in line or "Audio track" in line):
            sound = True
        elif t_down is not None and inapp is None:
            m = INAPP.search(line)
            if m:
                inapp = int(m.group(1))
    if None in (t_down, t_first):
        return None
    # a missing up marker stays missing: no made-up figure in the median (#105)
    return {"down": t_first - t_down, "up": (t_first - t_up) if t_up is not None else None,
            "sound": sound, "inapp": inapp}


def fmt(v):
    return "up marker missing" if v is None else f"{v} ms"


def check():
    """--check: parse a sample log without the up marker; it must be reported as missing."""
    sample = ["12-22 10:00:00.100 I/RMLAG ( 1): start-down",
              "12-22 10:00:00.230 I/MPEG4Writer( 2): Earliest track starting time: 0"]
    r = parse(sample)
    ok = r == (130, None) and fmt(r[1]) == "up marker missing"
    # a log without the first sample gives None, which must be reported, not crash (#119)
    none_ok = parse(sample[:1]) is None
    # a clip with a sound track is flagged, and Reelmark's in-app figure is read (#146)
    with_sound = sample + ["12-22 10:00:03.000 I/MPEG4Writer( 2): Received total/0-length (139/0) buffers and encoded 139 frames. - Audio",
                           "12-22 10:00:00.200 I/Reelmark( 3): first recorded frame 96 ms after press"]
    full = parse_full(with_sound)
    sound_ok = full is not None and full["sound"] is True and full["inapp"] == 96
    silent = parse_full(sample)
    silent_ok = silent is not None and silent["sound"] is False and silent["inapp"] is None
    ok = ok and none_ok and sound_ok and silent_ok
    shown = f"finger-down {fmt(r[0])}, finger-up {fmt(r[1])}" if r else "nothing parsed"
    print("startlag check:", "passed" if ok else f"FAILED {r}", "-", shown)
    sys.exit(0 if ok else 1)


def main():
    if sys.argv[1:2] == ["--check"]:
        check()
    name = sys.argv[1]
    x, y = int(sys.argv[2]), int(sys.argv[3])
    runs = int(sys.argv[4]) if len(sys.argv) > 4 else 3
    downs, ups = [], []
    for i in range(runs):
        r = run_once(x, y)
        if r is None:
            print(f"{name} run {i + 1}: not found")
        else:
            downs.append(r["down"])
            if r["up"] is not None:
                ups.append(r["up"])
            extra = f"; in-app first frame {r['inapp']} ms" if r["inapp"] is not None else ""
            warn = "  (sound on: this is probably the first SOUND sample; turn sound off, #109)" if r["sound"] else ""
            print(f"{name} run {i + 1}: finger-down to first sample {r['down']} ms, finger-up {fmt(r['up'])}{extra}{warn}")
        time.sleep(2)
    if downs:
        md = sorted(downs)[len(downs) // 2]
        mu = sorted(ups)[len(ups) // 2] if ups else None
        print(f"{name} median: finger-down {md} ms ({len(downs)} runs), finger-up {fmt(mu)} ({len(ups)} runs)")


if __name__ == "__main__":
    main()
